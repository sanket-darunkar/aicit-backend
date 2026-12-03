package com.aicit.controller;

import com.aicit.entity.*;
import com.aicit.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end integration tests for the single + bulk certificate request
 * and manual-UPI payment flow. Runs on H2 (test profile).
 *
 * Covers: single creation + ₹250, bulk CSV validation (valid/invalid/duplicate/
 * wrong-institute/missing-student), ₹250 × count, UTR submission, payment
 * verify/reject, batch processing (certificate generation), payment gate,
 * authorization/data-isolation, and duplicate-submission handling.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BatchCertificateFlowTest {

    @Autowired MockMvc         mvc;
    @Autowired ObjectMapper    mapper;
    @Autowired PasswordEncoder passwordEncoder;

    @Autowired AdminUserRepository       adminUserRepository;
    @Autowired InstituteRepository       instituteRepository;
    @Autowired InstituteUserRepository   instituteUserRepository;
    @Autowired StudentRepository         studentRepository;
    @Autowired CourseRepository          courseRepository;
    @Autowired CertificateRepository     certificateRepository;
    @Autowired CertificateBatchRepository batchRepository;

    private String adminToken;
    private String instituteToken;

    private Institute institute;
    private Institute otherInstitute;
    private Student   student1;
    private Student   student2;
    private Student   otherStudent;
    private Course    course;

    @BeforeEach
    void setUp() throws Exception {
        AdminUser admin = AdminUser.builder()
                .email("admin2@aicit.test").password(passwordEncoder.encode("Admin123!"))
                .fullName("Admin").role(AdminUser.Role.SUPER_ADMIN).isActive(true).build();
        adminUserRepository.save(admin);

        institute = instituteRepository.save(Institute.builder()
                .instituteCode("INST-A").name("Institute A")
                .contactPersonName("A").contactEmail("a@test.local").contactMobile("9000000001")
                .city("Pune").district("Pune").state("MH")
                .status(Institute.Status.APPROVED).build());

        otherInstitute = instituteRepository.save(Institute.builder()
                .instituteCode("INST-B").name("Institute B")
                .contactPersonName("B").contactEmail("b@test.local").contactMobile("9000000009")
                .city("Mumbai").district("Mumbai").state("MH")
                .status(Institute.Status.APPROVED).build());

        InstituteUser iu = instituteUserRepository.save(InstituteUser.builder()
                .institute(institute).email("a@test.local")
                .password(passwordEncoder.encode("Inst123!"))
                .fullName("Inst A Admin").role(InstituteUser.Role.INSTITUTE_ADMIN)
                .isActive(true).build());

        student1 = studentRepository.save(Student.builder()
                .studentId("S-001").firstName("Ravi").surname("Kumar")
                .ownMobile("9111111111").institute(institute).status(Student.Status.ACTIVE).build());
        student2 = studentRepository.save(Student.builder()
                .studentId("S-002").firstName("Sita").surname("Devi")
                .ownMobile("9222222222").institute(institute).status(Student.Status.ACTIVE).build());
        otherStudent = studentRepository.save(Student.builder()
                .studentId("S-999").firstName("Other").surname("Student")
                .ownMobile("9333333333").institute(otherInstitute).status(Student.Status.ACTIVE).build());

        course = courseRepository.save(Course.builder()
                .name("Diploma in Computer Application").code("DCA-T")
                .durationMonths(6).isActive(true).build());

        adminToken     = adminLogin("admin2@aicit.test", "Admin123!");
        instituteToken = instituteLogin("a@test.local", "Inst123!");
    }

    // ── SINGLE ────────────────────────────────────────────────

    @Test @DisplayName("Single: creates a 1-cert batch at ₹250, payment PENDING")
    void single_creates_batch_250() throws Exception {
        mvc.perform(post("/api/institute/batches/single")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "studentId", student1.getId(), "courseId", course.getId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("SINGLE"))
                .andExpect(jsonPath("$.data.certificateCount").value(1))
                .andExpect(jsonPath("$.data.totalAmount").value(250))
                .andExpect(jsonPath("$.data.paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.certificates.length()").value(1));
    }

    @Test @DisplayName("Single: duplicate active request → 409")
    void single_duplicate_conflict() throws Exception {
        createSingle(student1.getId());
        mvc.perform(post("/api/institute/batches/single")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "studentId", student1.getId(), "courseId", course.getId()))))
                .andExpect(status().isConflict());
    }

    @Test @DisplayName("Single: student from another institute → 404 (data isolation)")
    void single_otherInstituteStudent_notFound() throws Exception {
        mvc.perform(post("/api/institute/batches/single")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "studentId", otherStudent.getId(), "courseId", course.getId()))))
                .andExpect(status().isNotFound());
    }

    @Test @DisplayName("Single: unauthenticated → 401")
    void single_unauthenticated() throws Exception {
        mvc.perform(post("/api/institute/batches/single")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "studentId", student1.getId(), "courseId", course.getId()))))
                .andExpect(status().isUnauthorized());
    }

    // ── BULK CSV VALIDATION ───────────────────────────────────

    @Test @DisplayName("Bulk validate: valid + invalid rows, ₹250 × valid count")
    void bulk_validate_mixed() throws Exception {
        String csv = "studentId,courseCode,marks,grade\n"
                + "S-001,DCA-T,80,A\n"          // valid
                + "S-002,DCA-T,70,B\n"          // valid
                + "S-404,DCA-T,60,C\n"          // missing student
                + "S-999,DCA-T,90,A\n"          // belongs to other institute
                + "S-001,BAD-CODE,50,D\n"       // bad course
                + "S-001,DCA-T,80,A\n";         // duplicate of row 1 within file
        MockMultipartFile file = new MockMultipartFile("file", "b.csv", "text/csv", csv.getBytes());

        mvc.perform(multipart("/api/institute/batches/bulk/validate").file(file)
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.validCount").value(2))
                .andExpect(jsonPath("$.data.invalidCount").value(4))
                .andExpect(jsonPath("$.data.totalAmount").value(500))
                .andExpect(jsonPath("$.data.unitAmount").value(250));
    }

    @Test @DisplayName("Bulk validate: creates no records")
    void bulk_validate_creates_nothing() throws Exception {
        String csv = "studentId,courseCode\nS-001,DCA-T\n";
        MockMultipartFile file = new MockMultipartFile("file", "b.csv", "text/csv", csv.getBytes());
        mvc.perform(multipart("/api/institute/batches/bulk/validate").file(file)
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(batchRepository.count()).isZero();
        org.assertj.core.api.Assertions.assertThat(certificateRepository.count()).isZero();
    }

    // ── BULK CREATE ───────────────────────────────────────────

    @Test @DisplayName("Bulk create: only valid rows become certs, amount = valid × ₹250")
    void bulk_create_valid_only() throws Exception {
        String csv = "studentId,courseCode,marks,grade\n"
                + "S-001,DCA-T,80,A\n"
                + "S-002,DCA-T,70,B\n"
                + "S-404,DCA-T,60,C\n";   // invalid, excluded
        MockMultipartFile file = new MockMultipartFile("file", "b.csv", "text/csv", csv.getBytes());

        mvc.perform(multipart("/api/institute/batches/bulk").file(file)
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("BULK"))
                .andExpect(jsonPath("$.data.certificateCount").value(2))
                .andExpect(jsonPath("$.data.totalAmount").value(500))
                .andExpect(jsonPath("$.data.certificates.length()").value(2));
    }

    // ── BULK ENTRY (JSON ROWS) ─────────────────────────────────

    @Test @DisplayName("Bulk entry validate: JSON rows, course by NAME, mixed valid/invalid")
    void bulkRows_validate_mixed() throws Exception {
        Map<String, Object> body = Map.of("rows", List.of(
                Map.of("studentId", "S-001", "course", "Diploma in Computer Application", "marks", "80", "grade", "A"),
                Map.of("studentId", "S-002", "course", "DCA-T", "marks", "70", "grade", "B"), // by code
                Map.of("studentId", "S-404", "course", "DCA-T", "marks", "60", "grade", "C"), // unknown student
                Map.of("studentId", "S-001", "course", "Diploma in Computer Application"),    // duplicate row
                Map.of("studentId", "S-001", "course", "NoSuchCourse")));                     // unknown course

        mvc.perform(post("/api/institute/batches/bulk/rows/validate")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.validCount").value(2))
                .andExpect(jsonPath("$.data.invalidCount").value(3))
                .andExpect(jsonPath("$.data.totalAmount").value(500));
    }

    @Test @DisplayName("Bulk entry create: valid rows become a batch, invalid rows reported as skipped")
    void bulkRows_create_mixed() throws Exception {
        Map<String, Object> body = Map.of("rows", List.of(
                Map.of("studentId", "S-001", "course", "Diploma in Computer Application", "marks", "80", "grade", "A"),
                Map.of("studentId", "S-002", "course", "DCA-T", "marks", "70", "grade", "B"),
                Map.of("studentId", "S-404", "course", "DCA-T", "marks", "60", "grade", "C")));

        mvc.perform(post("/api/institute/batches/bulk/rows")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.createdCount").value(2))
                .andExpect(jsonPath("$.data.skippedRows.length()").value(1))
                .andExpect(jsonPath("$.data.batch.type").value("BULK"))
                .andExpect(jsonPath("$.data.batch.certificateCount").value(2))
                .andExpect(jsonPath("$.data.batch.totalAmount").value(500))
                .andExpect(jsonPath("$.data.batch.certificates.length()").value(2));
    }

    @Test @DisplayName("Bulk entry create: all rows invalid → no batch, all skipped")
    void bulkRows_create_all_invalid() throws Exception {
        Map<String, Object> body = Map.of("rows", List.of(
                Map.of("studentId", "S-404", "course", "DCA-T")));

        mvc.perform(post("/api/institute/batches/bulk/rows")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.createdCount").value(0))
                .andExpect(jsonPath("$.data.skippedRows.length()").value(1))
                .andExpect(jsonPath("$.data.batch").doesNotExist());
    }

    @Test @DisplayName("Bulk entry: duplicate of an existing active certificate is skipped")
    void bulkRows_duplicate_active_cert_skipped() throws Exception {
        createSingle(student1.getId()); // S-001 already has an active DCA request

        Map<String, Object> body = Map.of("rows", List.of(
                Map.of("studentId", "S-001", "course", "DCA-T", "marks", "80"),
                Map.of("studentId", "S-002", "course", "DCA-T", "marks", "70")));

        mvc.perform(post("/api/institute/batches/bulk/rows")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.createdCount").value(1))
                .andExpect(jsonPath("$.data.batch.certificateCount").value(1))
                .andExpect(jsonPath("$.data.skippedRows.length()").value(1));
    }

    @Test @DisplayName("Bulk entry: unauthenticated → 401")
    void bulkRows_unauthenticated() throws Exception {
        mvc.perform(post("/api/institute/batches/bulk/rows/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("rows", List.of()))))
                .andExpect(status().isUnauthorized());
    }

    // ── PAYMENT FLOW + GATE ───────────────────────────────────

    @Test @DisplayName("Full flow: UTR → verify → process generates certificates")
    void full_payment_and_process_flow() throws Exception {
        Long batchId = createSingle(student1.getId());

        // Submit UTR
        mvc.perform(post("/api/institute/batches/{id}/utr", batchId)
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("utrNumber", "UTR1234567890"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("VERIFICATION_PENDING"));

        // Admin verifies payment
        mvc.perform(post("/api/admin/batches/{id}/verify-payment", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));

        // Admin processes → certificates generated + ISSUED
        mvc.perform(post("/api/admin/batches/{id}/process", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batchStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.certificates[0].status").value("ISSUED"))
                .andExpect(jsonPath("$.data.certificates[0].certificateNumber").isNotEmpty());
    }

    @Test @DisplayName("Issue date: institute-supplied date survives batch processing")
    void issue_date_preserved_through_processing() throws Exception {
        // Create a bulk batch with an explicit issue date
        Map<String, Object> body = Map.of("rows", List.of(
                Map.of("studentId", "S-001", "course", "DCA-T",
                       "marks", "80", "grade", "A", "amount", 100,
                       "issueDate", "2026-03-12"),
                Map.of("studentId", "S-002", "course", "DCA-T",
                       "marks", "70", "grade", "B", "amount", 100,
                       "issueDate", "2026-03-12")));

        String resp = mvc.perform(post("/api/institute/batches/bulk/rows")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long batchId = mapper.readTree(resp).at("/data/batch/id").asLong();

        submitUtr(batchId, "UTRISSUE12345");
        verifyPayment(batchId);
        mvc.perform(post("/api/admin/batches/{id}/process", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                // The user-entered issue date must NOT be replaced by "today"
                .andExpect(jsonPath("$.data.certificates[0].issueDate").value("2026-03-12"))
                .andExpect(jsonPath("$.data.certificates[1].issueDate").value("2026-03-12"));
    }

    @Test @DisplayName("Payment gate: cannot process before payment is verified")
    void process_before_payment_rejected() throws Exception {
        Long batchId = createSingle(student1.getId());
        mvc.perform(post("/api/admin/batches/{id}/process", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test @DisplayName("Payment reject: sets REJECTED, re-submission allowed")
    void payment_reject_then_resubmit() throws Exception {
        Long batchId = createSingle(student1.getId());
        submitUtr(batchId, "UTRBAD123456");

        mvc.perform(post("/api/admin/batches/{id}/reject-payment", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("reason", "UTR not found"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("REJECTED"));

        // Re-submit after rejection
        mvc.perform(post("/api/institute/batches/{id}/utr", batchId)
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("utrNumber", "UTRGOOD98765"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("VERIFICATION_PENDING"));
    }

    @Test @DisplayName("Double-process: second process after COMPLETED → 400")
    void double_process_blocked() throws Exception {
        Long batchId = createSingle(student1.getId());
        submitUtr(batchId, "UTR555555");
        verifyPayment(batchId);
        mvc.perform(post("/api/admin/batches/{id}/process", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        // second attempt
        mvc.perform(post("/api/admin/batches/{id}/process", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ── AUTHORIZATION / ISOLATION ─────────────────────────────

    @Test @DisplayName("Institute cannot hit admin verify-payment → 403")
    void institute_cannot_verify_payment() throws Exception {
        Long batchId = createSingle(student1.getId());
        mvc.perform(post("/api/admin/batches/{id}/verify-payment", batchId)
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    // ── EMAIL NOTIFICATION FLAGS (idempotency) ────────────────

    @Test @DisplayName("Notifications: application flag set after bulk create, rate stored on batch")
    void bulk_create_sets_notification_flag_and_rate() throws Exception {
        Map<String, Object> body = Map.of("rows", List.of(
                Map.of("studentId", "S-001", "course", "DCA-T",
                       "marks", "80", "grade", "A", "amount", 100),
                Map.of("studentId", "S-002", "course", "DCA-T",
                       "marks", "70", "grade", "B", "amount", 100)));

        String resp = mvc.perform(post("/api/institute/batches/bulk/rows")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.batch.totalAmount").value(200))
                .andExpect(jsonPath("$.data.batch.unitAmount").value(100))
                .andReturn().getResponse().getContentAsString();

        Long batchId = mapper.readTree(resp).at("/data/batch/id").asLong();
        CertificateBatch batch = batchRepository.findById(batchId).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(batch.getApplicationNotifiedAt()).isNotNull();
        org.assertj.core.api.Assertions.assertThat(batch.getPaymentNotifiedAt()).isNull();
    }

    @Test @DisplayName("Notifications: payment flag set only after admin verifies payment")
    void payment_verification_sets_payment_flag() throws Exception {
        Long batchId = createSingle(student1.getId());

        // Before verification: no payment notification flag
        CertificateBatch before = batchRepository.findById(batchId).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(before.getApplicationNotifiedAt()).isNotNull();
        org.assertj.core.api.Assertions.assertThat(before.getPaymentNotifiedAt()).isNull();

        submitUtr(batchId, "UTRNOTIF12345");

        // UTR submitted (VERIFICATION_PENDING) is NOT a successful payment yet
        CertificateBatch pending = batchRepository.findById(batchId).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(pending.getPaymentNotifiedAt()).isNull();

        // Admin verifies → PAID → confirmation flagged
        verifyPayment(batchId);
        CertificateBatch paid = batchRepository.findById(batchId).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(paid.getPaymentNotifiedAt()).isNotNull();

        // A second verify attempt fails (already PAID) → no duplicate confirmation path
        mvc.perform(post("/api/admin/batches/{id}/verify-payment", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test @DisplayName("Notifications: rejected payment never sets the payment flag")
    void rejected_payment_never_notified() throws Exception {
        Long batchId = createSingle(student1.getId());
        submitUtr(batchId, "UTRREJ12345");

        mvc.perform(post("/api/admin/batches/{id}/reject-payment", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("reason", "not found"))))
                .andExpect(status().isOk());

        CertificateBatch rejected = batchRepository.findById(batchId).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(rejected.getPaymentNotifiedAt()).isNull();
    }

    // ── Helpers ───────────────────────────────────────────────

    private Long createSingle(Long studentId) throws Exception {
        String resp = mvc.perform(post("/api/institute/batches/single")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "studentId", studentId, "courseId", course.getId()))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(resp).at("/data/id").asLong();
    }

    private void submitUtr(Long batchId, String utr) throws Exception {
        mvc.perform(post("/api/institute/batches/{id}/utr", batchId)
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("utrNumber", utr))))
                .andExpect(status().isOk());
    }

    private void verifyPayment(Long batchId) throws Exception {
        mvc.perform(post("/api/admin/batches/{id}/verify-payment", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    private String adminLogin(String email, String password) throws Exception {
        return login("/api/auth/admin/login", email, password);
    }

    private String instituteLogin(String email, String password) throws Exception {
        return login("/api/auth/institute/login", email, password);
    }

    private String login(String url, String email, String password) throws Exception {
        String resp = mvc.perform(post(url)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(resp).at("/data/token").asText();
    }
}
