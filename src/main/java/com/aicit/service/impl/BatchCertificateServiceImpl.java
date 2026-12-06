package com.aicit.service.impl;

import com.aicit.dto.request.BulkCertificateRow;
import com.aicit.dto.request.CertificateRequestDto;
import com.aicit.dto.request.PaymentActionRequest;
import com.aicit.dto.request.UtrSubmissionRequest;
import com.aicit.dto.response.BatchResponse;
import com.aicit.dto.response.BulkCreateResult;
import com.aicit.dto.response.CertificateResponse;
import com.aicit.dto.response.CsvValidationResponse;
import com.aicit.dto.response.PagedResponse;
import com.aicit.entity.*;
import com.aicit.exception.DataConflictException;
import com.aicit.exception.ResourceNotFoundException;
import com.aicit.repository.*;
import com.aicit.service.AuditLogService;
import com.aicit.service.BatchCertificateService;
import com.aicit.service.EmailService;
import com.aicit.service.OfferService;
import com.aicit.service.PdfGeneratorService;
import com.aicit.util.CertificateNumberGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class BatchCertificateServiceImpl implements BatchCertificateService {

    private static final BigDecimal UNIT_AMOUNT = new BigDecimal("250");
    private static final List<Certificate.Status> DUPLICATE_EXCLUDED =
            List.of(Certificate.Status.REJECTED, Certificate.Status.REVOKED);

    private static final int MAX_CSV_ROWS = 1000;

    private final CertificateBatchRepository batchRepository;
    private final CertificateRepository      certificateRepository;
    private final StudentRepository          studentRepository;
    private final CourseRepository           courseRepository;
    private final InstituteRepository        instituteRepository;
    private final AdminUserRepository        adminUserRepository;
    private final InstituteUserRepository    instituteUserRepository;
    private final PdfGeneratorService        pdfGenerator;
    private final CertificateNumberGenerator certNumGenerator;
    private final EmailService               emailService;
    private final AuditLogService            auditLogService;
    private final OfferService                offerService;
    private final SequenceRepository         sequenceRepository;

    // ══════════════════════════════════════════════════════════
    //  SINGLE
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional
    public BatchResponse createSingle(Long instituteId, Long instituteUserId,
                                      CertificateRequestDto req) {
        Institute institute = findInstitute(instituteId);

        Student student = studentRepository.findByIdAndInstituteId(req.getStudentId(), instituteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Student not found or does not belong to your institute."));

        Course course = courseRepository.findById(req.getCourseId())
                .orElseThrow(() -> new ResourceNotFoundException("Course", req.getCourseId()));

        assertNoActiveDuplicate(student.getId(), course.getId());

        // Per-cert amount: use institute-supplied value if positive, else UNIT_AMOUNT
        BigDecimal certAmount = (req.getAmount() != null && req.getAmount().compareTo(BigDecimal.ZERO) > 0)
                ? req.getAmount() : UNIT_AMOUNT;
        CertificateBatch batch = newBatchWithTotal(institute, CertificateBatch.Type.SINGLE, 1, certAmount);
        batch.setSubmittedBy(resolveInstituteUser(instituteUserId));
        batch = batchRepository.save(batch);

        Certificate cert = Certificate.builder()
                .institute(institute)
                .student(student)
                .course(course)
                .marks(req.getMarks())
                .grade(req.getGrade())
                .issueDate(req.getIssueDate())
                .status(Certificate.Status.REQUESTED)
                .batch(batch)
                .amount(certAmount)
                .paymentStatus(PaymentStatus.PENDING)
                .build();
        certificateRepository.save(cert);

        batch.setBatchStatus(CertificateBatch.BatchStatus.VALIDATED);
        batchRepository.save(batch);

        notifyApplicationCreated(batch);

        return loadDetail(batch.getId());
    }

    // ══════════════════════════════════════════════════════════
    //  BULK — shared row resolution (used by CSV upload AND table entry)
    // ══════════════════════════════════════════════════════════

    private record ResolvedRow(Student student, Course course, String marks, String grade, java.time.LocalDate issueDate, java.math.BigDecimal amount) {}

    private record Resolution(List<ResolvedRow> resolved,
                              List<CsvValidationResponse.ValidRow> valid,
                              List<CsvValidationResponse.InvalidRow> invalid) {}

    /** Course by exact code, or by exact active name (bulk entry rows may carry a name). */
    private Course findCourse(String codeOrName) {
        if (!StringUtils.hasText(codeOrName)) return null;
        String v = codeOrName.trim();
        return courseRepository.findByCode(v)
                .orElseGet(() -> courseRepository
                        .findFirstByNameIgnoreCaseAndIsActiveTrue(v).orElse(null));
    }

    /**
     * Validates every row against the SAME rules used by both entry paths:
     * student must exist in this institute, course must resolve, no duplicate
     * student+course within the submission, no existing active certificate.
     */
    private Resolution resolveRows(Long instituteId, List<ParsedRow> rows) {
        List<ResolvedRow>                       resolvedList = new ArrayList<>();
        List<CsvValidationResponse.ValidRow>     valid        = new ArrayList<>();
        List<CsvValidationResponse.InvalidRow>  invalid      = new ArrayList<>();
        Set<String> seenInFile = new HashSet<>();   // studentCode|courseCode within this submission

        for (ParsedRow row : rows) {
            List<String> errors = new ArrayList<>();

            String studentCode = safe(row.studentId);
            String courseRef   = safe(row.courseCode);

            if (!StringUtils.hasText(studentCode)) errors.add("Student ID is required");
            if (!StringUtils.hasText(courseRef))   errors.add("Course is required");

            Student student = null;
            Course  course  = null;

            if (StringUtils.hasText(studentCode)) {
                student = studentRepository
                        .findByInstituteIdAndStudentId(instituteId, studentCode)
                        .orElse(null);
                if (student == null) {
                    errors.add("Student '" + studentCode
                            + "' does not exist in your institute");
                }
            }

            if (StringUtils.hasText(courseRef)) {
                course = findCourse(courseRef);
                if (course == null) {
                    errors.add("Course '" + courseRef + "' not found");
                }
            }

            // Duplicate WITHIN the submission
            if (StringUtils.hasText(studentCode) && StringUtils.hasText(courseRef)) {
                String key = studentCode + "|" + courseRef;
                if (!seenInFile.add(key)) {
                    errors.add("Duplicate row for the same student and course in this submission");
                }
            }

            // Duplicate against EXISTING active certificates
            if (student != null && course != null && errors.isEmpty()) {
                boolean hasActive = !certificateRepository.findActiveByStudentAndCourse(
                        student.getId(), course.getId(), DUPLICATE_EXCLUDED).isEmpty();
                if (hasActive) {
                    errors.add("An active certificate request already exists for this student and course");
                }
            }

            if (errors.isEmpty()) {
                java.math.BigDecimal rowAmount = (row.amount != null && row.amount.compareTo(java.math.BigDecimal.ZERO) > 0)
                        ? row.amount : UNIT_AMOUNT;
                resolvedList.add(new ResolvedRow(student, course, safe(row.marks), safe(row.grade), row.issueDate, rowAmount));
                valid.add(CsvValidationResponse.ValidRow.builder()
                        .rowNumber(row.rowNumber)
                        .studentCode(studentCode)
                        .studentName(student.getFirstName() + " " + student.getSurname())
                        .courseCode(course.getCode())
                        .courseName(course.getName())
                        .marks(safe(row.marks))
                        .grade(safe(row.grade))
                        .issueDate(row.issueDate)
                        .amount(rowAmount)
                        .photoAvailable(student.getPhotoMimeType() != null)
                        .build());
            } else {
                invalid.add(CsvValidationResponse.InvalidRow.builder()
                        .rowNumber(row.rowNumber)
                        .studentCode(studentCode)
                        .courseCode(courseRef)
                        .errors(errors)
                        .build());
            }
        }
        return new Resolution(resolvedList, valid, invalid);
    }

    private CsvValidationResponse toValidationResponse(int totalRows, Resolution r) {
        BigDecimal total = r.valid().stream()
                .map(v -> v.getAmount() != null ? v.getAmount() : UNIT_AMOUNT)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int missingPhotos = (int) r.valid().stream()
                .filter(v -> !v.isPhotoAvailable())
                .count();
        return CsvValidationResponse.builder()
                .totalRows(totalRows)
                .validCount(r.valid().size())
                .invalidCount(r.invalid().size())
                .unitAmount(UNIT_AMOUNT)
                .totalAmount(total)
                .validRows(r.valid())
                .invalidRows(r.invalid())
                .missingPhotoCount(missingPhotos)
                .build();
    }

    /** Converts JSON rows (table entry) to the shared parsed-row shape. */
    private List<ParsedRow> toParsedRows(List<BulkCertificateRow> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new DataConflictException("No rows were submitted.");
        }
        if (rows.size() > MAX_CSV_ROWS) {
            throw new DataConflictException(
                "A submission may contain at most " + MAX_CSV_ROWS + " rows. "
                + "Split it into smaller submissions.");
        }
        List<ParsedRow> out = new ArrayList<>();
        int rowNumber = 0;
        for (BulkCertificateRow row : rows) {
            rowNumber++;
            String studentId = safe(row.getStudentId());
            String course     = StringUtils.hasText(row.getCourse())
                    ? row.getCourse().trim()
                    : safe(row.getCourseCode());
            String marks = safe(row.getMarks());
            String grade = safe(row.getGrade());
            // drop entirely blank rows silently
            if (!StringUtils.hasText(studentId) && !StringUtils.hasText(course)
                    && !StringUtils.hasText(marks) && !StringUtils.hasText(grade)) continue;
            ParsedRow p = new ParsedRow();
            p.rowNumber  = rowNumber;   // 1-based, matches the table row the client sent
            p.studentId  = studentId;
            p.courseCode = course;
            p.marks      = marks;
            p.grade      = grade;
            p.issueDate  = row.getIssueDate();
            p.amount     = row.getAmount();
            out.add(p);
        }
        if (out.isEmpty()) {
            throw new DataConflictException("All submitted rows are empty.");
        }
        return out;
    }

    // ══════════════════════════════════════════════════════════
    //  BULK — validate (creates nothing)
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public CsvValidationResponse validateCsv(Long instituteId, MultipartFile file) {
        findInstitute(instituteId);
        List<ParsedRow> rows = parseCsv(file);
        return toValidationResponse(rows.size(), resolveRows(instituteId, rows));
    }

    @Override
    @Transactional(readOnly = true)
    public CsvValidationResponse validateRows(Long instituteId, List<BulkCertificateRow> rows) {
        findInstitute(instituteId);
        List<ParsedRow> parsed = toParsedRows(rows);
        return toValidationResponse(parsed.size(), resolveRows(instituteId, parsed));
    }

    // ══════════════════════════════════════════════════════════
    //  BULK — create batch (re-validates, uses valid rows only)
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional
    public BatchResponse createBulk(Long instituteId, Long instituteUserId, MultipartFile file) {
        Institute institute = findInstitute(instituteId);
        List<ParsedRow> rows = parseCsv(file);
        Resolution r = resolveRows(instituteId, rows);
        if (r.resolved().isEmpty()) {
            throw new DataConflictException(
                "No valid rows to create a batch. Validate the CSV and fix the reported errors.");
        }
        return createBatchFromResolved(institute, instituteUserId, r.resolved());
    }

    @Override
    @Transactional
    public BulkCreateResult createBulkFromRows(Long instituteId, Long instituteUserId,
                                               List<BulkCertificateRow> rows) {
        Institute institute = findInstitute(instituteId);
        List<ParsedRow> parsed = toParsedRows(rows);
        Resolution r = resolveRows(instituteId, parsed);

        BatchResponse batch = r.resolved().isEmpty()
                ? null
                : createBatchFromResolved(institute, instituteUserId, r.resolved());

        return BulkCreateResult.builder()
                .totalRows(parsed.size())
                .createdCount(r.resolved().size())
                .skippedRows(r.invalid().isEmpty() ? null : r.invalid())
                .batch(batch)
                .build();
    }

    /** Shared batch+certificates creation for both bulk entry paths. */
    private BatchResponse createBatchFromResolved(Institute institute, Long instituteUserId,
                                                  List<ResolvedRow> resolved) {
        // Offers & Rewards hook: when a scheduled batch-volume offer applies
        // to this batch size, its price is server-authoritative and overrides
        // any client-supplied per-cert amounts. Null → standard ₹250 flow.
        BigDecimal offerPrice = offerService.activeBatchPrice(resolved.size());
        // Total = sum of per-cert amounts (may differ per row)
        BigDecimal total = resolved.stream()
                .map(r -> effectiveAmount(r, offerPrice))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        // Derive unit amount: use common rate when all rows share the same amount,
        // otherwise derive from total/count so the stored unitAmount is consistent.
        BigDecimal firstAmt = resolved.isEmpty() ? UNIT_AMOUNT
                : effectiveAmount(resolved.get(0), offerPrice);
        boolean allSameRate = resolved.stream()
                .allMatch(r -> effectiveAmount(r, offerPrice).compareTo(firstAmt) == 0);
        BigDecimal unitAmt = allSameRate ? firstAmt
                : total.divide(BigDecimal.valueOf(resolved.size()), 2, java.math.RoundingMode.HALF_UP);
        CertificateBatch batch = newBatchWithTotal(institute, CertificateBatch.Type.BULK, resolved.size(), unitAmt, total);
        batch.setSubmittedBy(resolveInstituteUser(instituteUserId));
        batch = batchRepository.save(batch);
        final CertificateBatch savedBatch = batch;
        List<Certificate> certs = resolved.stream()
                .map(r -> {
                    BigDecimal amt = effectiveAmount(r, offerPrice);
                    return Certificate.builder()
                        .institute(institute)
                        .student(r.student())
                        .course(r.course())
                        .marks(r.marks())
                        .grade(r.grade())
                        .issueDate(r.issueDate())
                        .status(Certificate.Status.REQUESTED)
                        .batch(savedBatch)
                        .amount(amt)
                        .paymentStatus(PaymentStatus.PENDING)
                        .build();
                })
                .toList();
        certificateRepository.saveAll(certs);
        batch.setBatchStatus(CertificateBatch.BatchStatus.VALIDATED);
        batchRepository.save(batch);
        log.info("Created BULK batch {} with {} certificates for institute {}",
                batch.getBatchCode(), resolved.size(), institute.getId());

        notifyApplicationCreated(savedBatch);

        return loadDetail(batch.getId());
    }

    /**
     * Sends the application-confirmation email to the institute and the
     * new-application notification to every admin — once per batch, guarded
     * by {@code applicationNotifiedAt}. Failures never break the transaction.
     */
    private void notifyApplicationCreated(CertificateBatch batch) {
        try {
            if (batch.getApplicationNotifiedAt() != null) return;   // already notified
            Institute inst = batch.getInstitute();
            String contactEmail = inst.getContactEmail();
            String contactName  = inst.getContactPersonName() != null
                    ? inst.getContactPersonName() : inst.getName();
            String type = batch.getType() == CertificateBatch.Type.BULK ? "BULK" : "SINGLE";

            if (contactEmail != null && !contactEmail.isBlank()) {
                emailService.sendBatchApplicationConfirmationEmail(
                        contactEmail, contactName, inst.getName(),
                        batch.getBatchCode(), batch.getCertificateCount(),
                        batch.getUnitAmount(), batch.getTotalAmount(), type);
            }
            // Admin notification — every admin user
            for (AdminUser admin : adminUserRepository.findAll()) {
                if (admin.getEmail() == null || admin.getEmail().isBlank()) continue;
                emailService.sendAdminBatchNotification(
                        admin.getEmail(), inst.getName(), batch.getBatchCode(),
                        batch.getCertificateCount(), batch.getUnitAmount(),
                        batch.getTotalAmount(), type);
            }
            batch.setApplicationNotifiedAt(LocalDateTime.now());
            batchRepository.save(batch);
        } catch (Exception e) {
            log.warn("Application notification failed for batch {}: {}",
                    batch.getBatchCode(), e.getMessage());
        }
    }

    /**
     * Sends the payment-confirmation email to the institute — once per batch,
     * guarded by {@code paymentNotifiedAt}. Only ever called AFTER the payment
     * status has been persisted as PAID, so a confirmation can never be sent
     * for an unverified or failed payment.
     */
    private void notifyPaymentConfirmed(CertificateBatch batch) {
        try {
            if (batch.getPaymentNotifiedAt() != null) return;   // already notified
            if (batch.getPaymentStatus() != PaymentStatus.PAID) return;  // safety re-check
            Institute inst = batch.getInstitute();
            String contactEmail = inst.getContactEmail();
            String contactName  = inst.getContactPersonName() != null
                    ? inst.getContactPersonName() : inst.getName();

            if (contactEmail != null && !contactEmail.isBlank()
                    && batch.getUtrNumber() != null && !batch.getUtrNumber().isBlank()) {
                emailService.sendPaymentConfirmationEmail(
                        contactEmail, contactName, inst.getName(),
                        batch.getBatchCode(), batch.getUtrNumber(),
                        batch.getTotalAmount());
            }
            batch.setPaymentNotifiedAt(LocalDateTime.now());
            batchRepository.save(batch);
        } catch (Exception e) {
            log.warn("Payment notification failed for batch {}: {}",
                    batch.getBatchCode(), e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════
    //  Institute — UTR submission
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional
    public BatchResponse submitUtr(Long instituteId, Long batchId, UtrSubmissionRequest req) {
        CertificateBatch batch = findBatchForInstitute(instituteId, batchId);

        if (batch.getPaymentStatus() == PaymentStatus.PAID) {
            throw new IllegalStateException("This batch is already paid.");
        }
        if (batch.getPaymentStatus() == PaymentStatus.REJECTED) {
            // allow re-submission after a rejection
            batch.setPaymentRejectionReason(null);
        }

        batch.setUtrNumber(req.getUtrNumber().trim());
        batch.setPaymentStatus(PaymentStatus.VERIFICATION_PENDING);
        batch.setBatchStatus(CertificateBatch.BatchStatus.SUBMITTED);
        applyPaymentStatusToCerts(batch, PaymentStatus.VERIFICATION_PENDING);
        batchRepository.save(batch);

        return loadDetail(batch.getId());
    }

    // ══════════════════════════════════════════════════════════
    //  Institute — read
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<BatchResponse> listByInstitute(Long instituteId, String paymentStatus,
                                                        int page, int size) {
        PaymentStatus ps = parsePaymentStatus(paymentStatus);
        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        // Pass null to JPQL enum params causes a PSQLException — use separate queries.
        Page<CertificateBatch> result = (ps == null)
                ? batchRepository.findByInstituteId(instituteId, pageable)
                : batchRepository.findByInstituteFiltered(instituteId, ps, pageable);
        return PagedResponse.from(result.map(BatchResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public BatchResponse getByInstitute(Long instituteId, Long batchId) {
        findBatchForInstitute(instituteId, batchId);
        return loadDetail(batchId);
    }

    // ══════════════════════════════════════════════════════════
    //  Admin — payment verify / reject
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<BatchResponse> listAll(String paymentStatus, int page, int size) {
        PaymentStatus ps = parsePaymentStatus(paymentStatus);
        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        // Pass null to JPQL enum params causes a PSQLException — use separate queries.
        Page<CertificateBatch> result = (ps == null)
                ? batchRepository.findAllBatches(pageable)
                : batchRepository.findAllFiltered(ps, pageable);
        return PagedResponse.from(result.map(BatchResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public BatchResponse adminGet(Long batchId) {
        findBatch(batchId);
        return loadDetail(batchId);
    }

    @Override
    @Transactional
    public BatchResponse verifyPayment(Long batchId, Long adminId, PaymentActionRequest req) {
        CertificateBatch batch = findBatch(batchId);
        AdminUser admin = findAdmin(adminId);

        if (batch.getPaymentStatus() != PaymentStatus.VERIFICATION_PENDING
                && batch.getPaymentStatus() != PaymentStatus.UTR_SUBMITTED) {
            throw new IllegalStateException(
                "Only batches awaiting verification can be marked PAID. Current: "
                        + batch.getPaymentStatus());
        }
        if (!StringUtils.hasText(batch.getUtrNumber())) {
            throw new IllegalStateException("Cannot verify a batch with no UTR submitted.");
        }

        batch.setPaymentStatus(PaymentStatus.PAID);
        batch.setPaidAt(LocalDateTime.now());
        batch.setVerifiedBy(admin);
        batch.setBatchStatus(CertificateBatch.BatchStatus.SUBMITTED);
        applyPaymentStatusToCerts(batch, PaymentStatus.PAID);
        batchRepository.save(batch);

        auditLogService.logAdminAction(adminId, admin.getEmail(),
                "BATCH_PAYMENT_VERIFIED", "CertificateBatch", batch.getId(),
                "Payment verified for batch " + batch.getBatchCode()
                        + " (UTR " + batch.getUtrNumber() + ", amount " + batch.getTotalAmount() + ")", null);

        notifyPaymentConfirmed(batch);

        return loadDetail(batch.getId());
    }

    @Override
    @Transactional
    public BatchResponse rejectPayment(Long batchId, Long adminId, PaymentActionRequest req) {
        CertificateBatch batch = findBatch(batchId);
        AdminUser admin = findAdmin(adminId);

        if (batch.getPaymentStatus() == PaymentStatus.PAID) {
            throw new IllegalStateException("Cannot reject a batch that is already PAID.");
        }

        batch.setPaymentStatus(PaymentStatus.REJECTED);
        batch.setPaymentRejectionReason(
                StringUtils.hasText(req.getReason()) ? req.getReason() : "Payment could not be verified");
        batch.setVerifiedBy(admin);
        batch.setBatchStatus(CertificateBatch.BatchStatus.REJECTED);
        applyPaymentStatusToCerts(batch, PaymentStatus.REJECTED);
        batchRepository.save(batch);

        auditLogService.logAdminAction(adminId, admin.getEmail(),
                "BATCH_PAYMENT_REJECTED", "CertificateBatch", batch.getId(),
                "Payment rejected for batch " + batch.getBatchCode()
                        + ". Reason: " + batch.getPaymentRejectionReason(), null);

        return loadDetail(batch.getId());
    }

    // ══════════════════════════════════════════════════════════
    //  Admin — process (generate certificates) for a PAID batch
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional
    public BatchResponse processBatch(Long batchId, Long adminId) {
        CertificateBatch batch = findBatch(batchId);
        AdminUser admin = findAdmin(adminId);

        if (batch.getPaymentStatus() != PaymentStatus.PAID) {
            throw new IllegalStateException(
                "Batch payment must be PAID before processing. Current: " + batch.getPaymentStatus());
        }

        // Idempotency / double-processing guard: only start from a non-terminal,
        // not-already-processing state. The @Version column + this status flip make
        // concurrent process() calls fail fast (one wins, the other sees PROCESSING
        // or an OptimisticLockException).
        CertificateBatch.BatchStatus current = batch.getBatchStatus();
        if (current == CertificateBatch.BatchStatus.PROCESSING) {
            throw new IllegalStateException("Batch is already being processed.");
        }
        if (current == CertificateBatch.BatchStatus.COMPLETED) {
            throw new IllegalStateException("Batch has already been fully processed.");
        }
        batch.setBatchStatus(CertificateBatch.BatchStatus.PROCESSING);
        batchRepository.saveAndFlush(batch); // flush now so @Version conflict surfaces early

        List<Certificate> certs = certificateRepository.findByBatchIdNoPdf(batchId); // blob-free — processing only needs metadata
        int issued = 0;
        for (Certificate cert : certs) {
            if (cert.getStatus() == Certificate.Status.ISSUED) { issued++; continue; }
            if (cert.getStatus() == Certificate.Status.REJECTED
                    || cert.getStatus() == Certificate.Status.REVOKED) continue;

            // OFFLINE DELIVERY MODEL — no PDF is generated during batch
            // processing. The certificate record is marked ISSUED immediately
            // (verifiable online by certificate number); AICIT prepares the
            // physical hard copy offline. The printable PDF is generated only
            // on demand by an admin (batch ZIP download / regenerate endpoint).
            String certNumber = generateUniqueCertNumber();
            cert.setCertificateNumber(certNumber);
            cert.setStatus(Certificate.Status.ISSUED);
            cert.setReviewedBy(admin);
            cert.setReviewedAt(LocalDateTime.now());
            // Preserve the issue date the institute entered (used for offline
            // physical preparation); default to today only when it was never set.
            if (cert.getIssueDate() == null) {
                cert.setIssueDate(LocalDate.now());
            }
            certificateRepository.save(cert);
            issued++;
        }

        batch.setBatchStatus(issued == certs.size()
                ? CertificateBatch.BatchStatus.COMPLETED
                : CertificateBatch.BatchStatus.GENERATED);
        batchRepository.save(batch);

        auditLogService.logAdminAction(adminId, admin.getEmail(),
                "BATCH_PROCESSED", "CertificateBatch", batch.getId(),
                "Processed batch " + batch.getBatchCode() + " — issued " + issued
                        + " of " + certs.size() + " certificates", null);

        // Notify institute once per batch
        try {
            Institute inst = batch.getInstitute();
            String contactName = inst.getContactPersonName() != null
                    ? inst.getContactPersonName() : inst.getName();
            emailService.sendBatchCertificatesReadyEmail(
                    inst.getContactEmail(), contactName, inst.getName(),
                    batch.getBatchCode(), issued);
        } catch (Exception e) {
            log.warn("Batch-ready email failed for {}: {}", batch.getBatchCode(), e.getMessage());
        }

        return loadDetail(batch.getId());
    }

    // ══════════════════════════════════════════════════════════
    //  Downloads
    // ══════════════════════════════════════════════════════════

    /**
     * Admin-only (offline printing support). ZIPs the PDFs of all ISSUED
     * certificates in the batch; missing PDFs are generated on demand.
     * The institute-scoped variant was removed with the offline delivery model.
     */
    @Override
    @Transactional
    public byte[] downloadBatchZip(Long batchId) {
        findBatch(batchId);
        return zipCertificates(batchId);
    }


    @Override
    public byte[] csvTemplate() {
        String csv = "studentId,courseCode,marks,grade\n"
                + "INST001-2026-001,DCA,88,A\n"
                + "INST001-2026-002,CCC,75,B\n";
        return csv.getBytes(StandardCharsets.UTF_8);
    }

    // ══════════════════════════════════════════════════════════
    //  Helpers
    // ══════════════════════════════════════════════════════════

    /**
     * Builds a ZIP of every ISSUED certificate in the batch. PDFs that were
     * never generated (offline delivery model) are generated on demand here —
     * this is an admin-triggered action used for offline printing, so the
     * processing cost is intentional and bounded, and results are persisted.
     */
    private byte[] zipCertificates(Long batchId) {
        List<Certificate> certs = certificateRepository.findByBatchId(batchId);
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(baos)) {
            int added = 0;
            for (Certificate cert : certs) {
                if (cert.getStatus() != Certificate.Status.ISSUED) continue;
                byte[] pdf = cert.getPdfData();
                if (pdf == null) {
                    pdf = pdfGenerator.generateCertificatePdf(cert);
                    cert.setPdfData(pdf);
                    cert.setPdfGeneratedAt(LocalDateTime.now());
                    certificateRepository.save(cert);
                }
                String name = (cert.getCertificateNumber() != null
                        ? cert.getCertificateNumber() : ("cert-" + cert.getId())) + ".pdf";
                zip.putNextEntry(new ZipEntry(name));
                zip.write(pdf);
                zip.closeEntry();
                added++;
            }
            zip.finish();
            if (added == 0) return null;
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Failed to build certificate ZIP: " + e.getMessage(), e);
        }
    }

    /** Legacy: all certs share UNIT_AMOUNT. */
    private CertificateBatch newBatch(Institute institute, CertificateBatch.Type type, int count) {
        return newBatchWithTotal(institute, type, count, UNIT_AMOUNT, UNIT_AMOUNT.multiply(BigDecimal.valueOf(count)));
    }
    /** Creates a batch with an explicitly provided total (sum of per-cert amounts). */
    private CertificateBatch newBatchWithTotal(Institute institute, CertificateBatch.Type type,
                                               int count, BigDecimal total) {
        // Derive per-cert unit from total/count when count > 0; fallback to UNIT_AMOUNT
        BigDecimal unit = (count > 0)
                ? total.divide(BigDecimal.valueOf(count), 2, java.math.RoundingMode.HALF_UP)
                : UNIT_AMOUNT;
        return newBatchWithTotal(institute, type, count, unit, total);
    }
    /** Creates a batch with an explicit unit amount and total. */
    private CertificateBatch newBatchWithTotal(Institute institute, CertificateBatch.Type type,
                                               int count, BigDecimal unitAmt, BigDecimal total) {
        return CertificateBatch.builder()
                .batchCode(generateUniqueBatchCode())
                .institute(institute)
                .type(type)
                .certificateCount(count)
                .unitAmount(unitAmt != null ? unitAmt : UNIT_AMOUNT)
                .totalAmount(total)
                .paymentStatus(PaymentStatus.PENDING)
                .batchStatus(CertificateBatch.BatchStatus.DRAFT)
                .build();
    }

    /** Effective per-cert price: a scheduled batch offer wins; else the row's own amount. */
    private BigDecimal effectiveAmount(ResolvedRow r, BigDecimal offerPrice) {
        if (offerPrice != null) return offerPrice;
        return (r.amount() != null && r.amount().compareTo(BigDecimal.ZERO) > 0)
                ? r.amount() : UNIT_AMOUNT;
    }
    /** Single-statement payment-status propagation to all certs in a batch (no N+1). */
    private void applyPaymentStatusToCerts(CertificateBatch batch, PaymentStatus status) {
        certificateRepository.updatePaymentStatusByBatchId(batch.getId(), status);
    }

    private void assertNoActiveDuplicate(Long studentId, Long courseId) {
        boolean hasActive = !certificateRepository.findActiveByStudentAndCourse(
                studentId, courseId, DUPLICATE_EXCLUDED).isEmpty();
        if (hasActive) {
            throw new DataConflictException(
                "A certificate request already exists for this student and course.");
        }
    }

    private BatchResponse loadDetail(Long batchId) {
        CertificateBatch batch = findBatch(batchId);
        // Fetch-joined query: student fields (code, mobile, photo availability)
        // are mapped without an N+1 of lazy proxy loads on 200-row batches.
        List<CertificateResponse> certs = certificateRepository.findByBatchIdFetched(batchId).stream()
                .map(CertificateResponse::from).toList();
        return BatchResponse.withCertificates(batch, certs);
    }

    /** Atomic, race-safe batch code via DB sequence. */
    private String generateUniqueBatchCode() {
        long seq = sequenceRepository.nextVal("batch_code_seq");
        return String.format("BATCH-%d-%06d", LocalDate.now().getYear(), seq);
    }

    /** Atomic, race-safe certificate number via DB sequence. */
    private String generateUniqueCertNumber() {
        long seq = sequenceRepository.nextVal("cert_number_seq");
        return certNumGenerator.generate(seq);
    }

    private List<ParsedRow> parseCsv(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new DataConflictException("CSV file is empty.");
        }
        List<ParsedRow> out = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            int lineNo = 0;
            int[] idx = {0, 1, 2, 3}; // default column order
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) continue;
                String[] cols = splitCsv(line);

                // Header detection on the first non-blank line
                if (lineNo == 1 && looksLikeHeader(cols)) {
                    idx = mapHeader(cols);
                    continue;
                }
                if (out.size() >= MAX_CSV_ROWS) {
                    throw new DataConflictException(
                        "CSV exceeds the maximum of " + MAX_CSV_ROWS + " data rows. "
                        + "Split it into smaller files.");
                }
                ParsedRow row = new ParsedRow();
                row.rowNumber = lineNo;
                row.studentId  = col(cols, idx[0]);
                row.courseCode = col(cols, idx[1]);
                row.marks      = col(cols, idx[2]);
                row.grade      = col(cols, idx[3]);
                out.add(row);
            }
        } catch (DataConflictException e) {
            throw e; // propagate validation errors (empty, too many rows) unchanged
        } catch (Exception e) {
            throw new DataConflictException("Failed to read CSV: " + e.getMessage());
        }
        if (out.isEmpty()) {
            throw new DataConflictException("CSV contains no data rows.");
        }
        return out;
    }

    private boolean looksLikeHeader(String[] cols) {
        for (String c : cols) {
            String s = c == null ? "" : c.trim().toLowerCase();
            if (s.equals("studentid") || s.equals("student_id")
                    || s.equals("coursecode") || s.equals("course_code")) {
                return true;
            }
        }
        return false;
    }

    private int[] mapHeader(String[] cols) {
        int[] idx = {-1, -1, -1, -1};
        for (int i = 0; i < cols.length; i++) {
            String s = cols[i] == null ? "" : cols[i].trim().toLowerCase();
            switch (s) {
                case "studentid", "student_id" -> idx[0] = i;
                case "coursecode", "course_code" -> idx[1] = i;
                case "marks" -> idx[2] = i;
                case "grade" -> idx[3] = i;
                default -> { }
            }
        }
        // Fallback to positional for any unmapped column
        if (idx[0] < 0) idx[0] = 0;
        if (idx[1] < 0) idx[1] = 1;
        if (idx[2] < 0) idx[2] = 2;
        if (idx[3] < 0) idx[3] = 3;
        return idx;
    }

    private String[] splitCsv(String line) {
        // Simple CSV split (no embedded commas expected in these fields)
        return line.split(",", -1);
    }

    private String col(String[] cols, int i) {
        if (i < 0 || i >= cols.length) return null;
        String v = cols[i];
        return v == null ? null : v.trim();
    }

    private String safe(String s) {
        return s == null ? null : s.trim();
    }

    private Institute findInstitute(Long id) {
        return instituteRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Institute", id));
    }

    private CertificateBatch findBatch(Long id) {
        return batchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("CertificateBatch", id));
    }

    private CertificateBatch findBatchForInstitute(Long instituteId, Long batchId) {
        return batchRepository.findByIdAndInstituteId(batchId, instituteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Batch not found or does not belong to your institute."));
    }

    private AdminUser findAdmin(Long adminId) {
        return adminUserRepository.findById(adminId)
                .orElseThrow(() -> new ResourceNotFoundException("AdminUser", adminId));
    }

    private InstituteUser resolveInstituteUser(Long instituteUserId) {
        if (instituteUserId == null) return null;
        return instituteUserRepository.findById(instituteUserId).orElse(null);
    }

    private PaymentStatus parsePaymentStatus(String s) {
        if (!StringUtils.hasText(s)) return null;
        try { return PaymentStatus.valueOf(s.trim().toUpperCase()); }
        catch (IllegalArgumentException e) { return null; }
    }

    /** Mutable intermediate holder for a parsed CSV row. */
    private static class ParsedRow {
        int rowNumber;
        String studentId;
        String courseCode;
        String marks;
        String grade;
        java.time.LocalDate   issueDate;
        java.math.BigDecimal  amount;
    }
}
