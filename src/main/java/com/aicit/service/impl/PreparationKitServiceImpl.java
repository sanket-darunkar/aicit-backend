package com.aicit.service.impl;

import com.aicit.entity.Certificate;
import com.aicit.entity.CertificateBatch;
import com.aicit.entity.PaymentStatus;
import com.aicit.entity.Student;
import com.aicit.exception.ResourceNotFoundException;
import com.aicit.repository.CertificateBatchRepository;
import com.aicit.repository.CertificateRepository;
import com.aicit.service.PreparationKitService;
import com.aicit.util.ImageScaler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Offline certificate preparation kit (see the interface). Generated strictly
 * on demand and streamed straight to the client — nothing is persisted or
 * cached on the server.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PreparationKitServiceImpl implements PreparationKitService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final String PHOTO_DIR = "Student_Photos/";

    private final CertificateBatchRepository batchRepository;
    private final CertificateRepository certificateRepository;

    // ── Row model ─────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public String kitFilename(Long batchId) {
        CertificateBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("CertificateBatch", batchId));
        // Gate here (before any byte is written) so a not-yet-paid batch gets a
        // clean 400 JSON error instead of a broken 200 stream.
        if (batch.getPaymentStatus() != PaymentStatus.PAID) {
            throw new IllegalStateException(
                "The preparation kit can only be downloaded after the batch payment is verified. "
                + "Current payment status: " + batch.getPaymentStatus());
        }
        return batch.getBatchCode() + "_Preparation_Kit.zip";
    }

    @Override
    @Transactional(readOnly = true)
    public List<KitRow> kitRows(Long batchId) {
        return toKitRows(certificatesOf(batchId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Thumb> thumbnails(Long batchId) {
        List<Thumb> out = new ArrayList<>();
        for (Certificate cert : certificatesOf(batchId)) {
            Student s = cert.getStudent();
            if (s.getPhotoMimeType() == null) continue;
            byte[] photo = s.getPhotoData();               // lazy blob
            byte[] thumb = ImageScaler.thumbnail(photo, 128);
            if (thumb == null) continue;                   // undecodable — UI falls back to "missing"
            out.add(new Thumb(cert.getId(), s.getStudentId(),
                    s.getFirstName() + " " + s.getSurname(),
                    java.util.Base64.getEncoder().encodeToString(thumb)));
        }
        return out;
    }

    // ── ZIP streaming ─────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public void writeKit(Long batchId, OutputStream out) {
        CertificateBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("CertificateBatch", batchId));

        if (batch.getPaymentStatus() != PaymentStatus.PAID) {
            throw new IllegalStateException(
                "The preparation kit can only be downloaded after the batch payment is verified. "
                + "Current payment status: " + batch.getPaymentStatus());
        }

        List<Certificate> certs = certificatesOf(batchId);
        if (certs.isEmpty()) {
            throw new ResourceNotFoundException(
                "Batch " + batch.getBatchCode() + " has no certificates to prepare.");
        }
        List<KitRow> rows = toKitRows(certs);

        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            // 1. Excel — written to memory first (small, text only), then zipped.
            zip.putNextEntry(new ZipEntry("Student_Details.xlsx"));
            zip.write(buildWorkbook(batch, certs, rows));
            zip.closeEntry();

            // 2. Photos — streamed one by one, never all in memory.
            List<String> missing = new ArrayList<>();
            for (int i = 0; i < certs.size(); i++) {
                Certificate cert = certs.get(i);
                KitRow row = rows.get(i);
                if (!row.photoAvailable()) {
                    missing.add(row.applicationRef() + " — " + row.studentName()
                            + " (" + row.studentCode() + ")");
                    continue;
                }
                Student student = cert.getStudent();       // already fetch-joined
                byte[] photo = student.getPhotoData();      // lazy blob, one per student
                if (photo == null || photo.length == 0) {
                    missing.add(row.applicationRef() + " — " + row.studentName()
                            + " (" + row.studentCode() + ")");
                    continue;
                }
                zip.putNextEntry(new ZipEntry(PHOTO_DIR + row.photoFilename()));
                zip.write(photo);
                zip.closeEntry();
            }

            // 3. Missing-photo manifest so the operator knows what to chase.
            if (!missing.isEmpty()) {
                zip.putNextEntry(new ZipEntry("Missing_Photos.txt"));
                String body = "Students without a registration photo on file "
                        + "(no file was included in Student_Photos/):\n\n"
                        + String.join("\n", missing) + "\n";
                zip.write(body.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            zip.finish();
        } catch (IOException e) {
            log.error("Failed to stream preparation kit for batch {}: {}",
                    batch.getBatchCode(), e.getMessage(), e);
            throw new RuntimeException(
                "The preparation kit could not be generated. Please try again.", e);
        }
        log.info("Preparation kit for batch {} streamed: {} certificates, {} photos",
                batch.getBatchCode(), certs.size(),
                certs.size() - countMissing(rows));
    }

    // ── Internals ─────────────────────────────────────────────

    private List<Certificate> certificatesOf(Long batchId) {
        // REJECTED / REVOKED records are never prepared offline.
        return certificateRepository.findByBatchIdFetched(batchId).stream()
                .filter(c -> c.getStatus() != Certificate.Status.REJECTED
                          && c.getStatus() != Certificate.Status.REVOKED)
                .toList();
    }

    private List<KitRow> toKitRows(List<Certificate> certs) {
        // Unique photo filenames even when two rows share a certificate
        // reference (shouldn't happen — cert numbers / ids are unique).
        Set<String> usedNames = new HashSet<>();
        List<KitRow> rows = new ArrayList<>(certs.size());
        for (Certificate cert : certs) {
            Student s = cert.getStudent();
            boolean hasPhoto = s.getPhotoMimeType() != null;
            String ref = reference(cert);
            String ext = extension(s.getPhotoMimeType());
            String base = sanitize(ref + "_" + fullName(s)) + (hasPhoto ? "." + ext : "");
            String filename = base;
            int n = 2;
            while (!usedNames.add(filename)) filename = base + "_" + n++;
            rows.add(new KitRow(
                    cert.getId(),
                    cert.getCertificateNumber(),
                    ref,
                    s.getStudentId(),
                    displayName(s),
                    cert.getCourse().getName(),
                    hasPhoto ? filename : null,
                    hasPhoto));
        }
        return rows;
    }

    /** Certificate number once assigned; otherwise the stable application record id. */
    private String reference(Certificate cert) {
        return cert.getCertificateNumber() != null
                ? cert.getCertificateNumber()
                : "APP-" + String.format("%06d", cert.getId());
    }

    /** Human-readable name (spaces) — shown in Excel and the manifest. */
    private String displayName(Student s) {
        StringBuilder sb = new StringBuilder(s.getFirstName());
        if (s.getMiddleName() != null && !s.getMiddleName().isBlank()) sb.append(' ').append(s.getMiddleName());
        sb.append(' ').append(s.getSurname());
        return sb.toString();
    }

    /** File-system-safe name (underscores) — used only inside the file name. */
    private String fullName(Student s) {
        StringBuilder sb = new StringBuilder(s.getFirstName());
        if (s.getMiddleName() != null && !s.getMiddleName().isBlank()) sb.append('_').append(s.getMiddleName());
        sb.append('_').append(s.getSurname());
        return sb.toString();
    }

    /** Keeps the real image format (jpg for JPEG, png for PNG). */
    private String extension(String mimeType) {
        if (mimeType == null) return "jpg";
        return mimeType.equalsIgnoreCase("image/png") ? "png" : "jpg";
    }

    /** Letters/digits only — safe for Windows/macOS/Linux ZIP extraction. */
    private String sanitize(String s) {
        return s.replaceAll("[^A-Za-z0-9._-]", "_")
                .replaceAll("_{2,}", "_");
    }

    private long countMissing(List<KitRow> rows) {
        return rows.stream().filter(r -> !r.photoAvailable()).count();
    }

    private byte[] buildWorkbook(CertificateBatch batch, List<Certificate> certs, List<KitRow> rows)
            throws IOException {
        String[] headers = {
                "Sr No", "Certificate Number", "Application Ref", "Student ID",
                "Student Name", "Mobile", "Date of Birth", "Course", "Marks", "Grade",
                "Issue Date", "Institute Name", "Centre Code", "Batch Code",
                "Payment Status", "Certificate Status",
                "Photo Available", "Photo Filename"
        };
        try (SXSSFWorkbook wb = new SXSSFWorkbook(50)) {
            SXSSFSheet sheet = wb.createSheet("Student Details");
            sheet.trackAllColumnsForAutoSizing();

            CellStyle headStyle = wb.createCellStyle();
            Font headFont = wb.createFont();
            headFont.setBold(true);
            headStyle.setFont(headFont);

            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = header.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(headStyle);
            }

            for (int i = 0; i < certs.size(); i++) {
                Certificate cert = certs.get(i);
                KitRow row = rows.get(i);
                Student s = cert.getStudent();
                Row r = sheet.createRow(i + 1);
                int col = 0;
                r.createCell(col++).setCellValue(i + 1);
                r.createCell(col++).setCellValue(nz(cert.getCertificateNumber()));
                r.createCell(col++).setCellValue(row.applicationRef());
                r.createCell(col++).setCellValue(nz(s.getStudentId()));
                r.createCell(col++).setCellValue(nz(row.studentName()));
                r.createCell(col++).setCellValue(nz(s.getOwnMobile()));
                r.createCell(col++).setCellValue(s.getDateOfBirth() != null
                        ? s.getDateOfBirth().format(DATE_FMT) : "");
                r.createCell(col++).setCellValue(nz(cert.getCourse().getName()));
                r.createCell(col++).setCellValue(nz(cert.getMarks()));
                r.createCell(col++).setCellValue(nz(cert.getGrade()));
                r.createCell(col++).setCellValue(cert.getIssueDate() != null
                        ? cert.getIssueDate().format(DATE_FMT) : "");
                r.createCell(col++).setCellValue(nz(cert.getInstitute().getName()));
                r.createCell(col++).setCellValue(nz(cert.getInstitute().getInstituteCode()));
                r.createCell(col++).setCellValue(nz(batch.getBatchCode()));
                r.createCell(col++).setCellValue(nz(batch.getPaymentStatus() != null
                        ? batch.getPaymentStatus().name() : ""));
                r.createCell(col++).setCellValue(nz(cert.getStatus() != null
                        ? cert.getStatus().name() : ""));
                r.createCell(col++).setCellValue(row.photoAvailable() ? "YES" : "NO");
                r.createCell(col++).setCellValue(row.photoAvailable()
                        ? PHOTO_DIR + row.photoFilename() : "PHOTO MISSING");
            }
            for (int i = 0; i < headers.length; i++) sheet.autoSizeColumn(i);
            sheet.setColumnWidth(headers.length - 1, 42 * 256); // photo path column

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            wb.dispose();
            return bos.toByteArray();
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
