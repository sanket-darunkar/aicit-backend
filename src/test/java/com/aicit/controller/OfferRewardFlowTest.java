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
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
/**
 * Integration tests for the Offers & Rewards module.
 *
 * Covers: admin offer creation (rules as data), institute visibility and
 * server-side eligibility (monthly + batch-size metrics), claim flow with
 * duplicate prevention, tier validation, admin approval + fulfilment,
 * data isolation between institutes, banner upload/serving, and the
 * batch-volume discount pricing hook.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OfferRewardFlowTest {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    @Autowired MockMvc         mvc;
    @Autowired ObjectMapper    mapper;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired AdminUserRepository       adminUserRepository;
    @Autowired InstituteRepository      instituteRepository;
    @Autowired InstituteUserRepository   instituteUserRepository;
    @Autowired StudentRepository         studentRepository;
    @Autowired CourseRepository          courseRepository;
    @Autowired CertificateRepository     certificateRepository;
    @Autowired CertificateBatchRepository batchRepository;
    private String adminToken, instituteToken, otherToken;
    private Institute institute, otherInstitute;
    private Course course;
    private Student s1, s2, s3;
    @BeforeEach
    void setUp() throws Exception {
        AdminUser admin = AdminUser.builder()
                .email("admin2@aicit.test").password(passwordEncoder.encode("Admin123!"))
                .fullName("Admin").role(AdminUser.Role.SUPER_ADMIN).isActive(true).build();
        adminUserRepository.save(admin);
        institute = instituteRepository.save(Institute.builder()
                .instituteCode("INST-A").name("Institute A")
                .contactPersonName("A").contactEmail("a@test.local").contactMobile("9000000001")
                .status(Institute.Status.APPROVED).build());
        otherInstitute = instituteRepository.save(Institute.builder()
                .instituteCode("INST-B").name("Institute B")
                .contactPersonName("B").contactEmail("b@test.local").contactMobile("9000000009")
                .status(Institute.Status.APPROVED).build());
        instituteUserRepository.save(InstituteUser.builder()
                .institute(institute).email("a@test.local")
                .password(passwordEncoder.encode("Inst123!"))
                .fullName("Inst A Admin").role(InstituteUser.Role.INSTITUTE_ADMIN)
                .isActive(true).build());
        instituteUserRepository.save(InstituteUser.builder()
                .institute(otherInstitute).email("b@test.local")
                .password(passwordEncoder.encode("Inst123!"))
                .fullName("Inst B Admin").role(InstituteUser.Role.INSTITUTE_ADMIN)
                .isActive(true).build());
        course = courseRepository.save(Course.builder()
                .name("Typing").code("TYP-T").durationMonths(3).isActive(true).build());
        s1 = studentRepository.save(Student.builder().studentId("S-001")
                .firstName("Ravi").surname("Kumar").ownMobile("9111111111")
                .institute(institute).status(Student.Status.ACTIVE).build());
        s2 = studentRepository.save(Student.builder().studentId("S-002")
                .firstName("Sita").surname("Devi").ownMobile("9222222222")
                .institute(institute).status(Student.Status.ACTIVE).build());
        s3 = studentRepository.save(Student.builder().studentId("S-003")
                .firstName("Om").surname("Patil").ownMobile("9444444444")
                .institute(institute).status(Student.Status.ACTIVE).build());
        adminToken     = login("/api/auth/admin/login", "admin2@aicit.test", "Admin123!");
        instituteToken = login("/api/auth/institute/login", "a@test.local", "Inst123!");
        otherToken     = login("/api/auth/institute/login", "b@test.local", "Inst123!");
    }
    // ── Monthly metric ───────────────────────────────────────
    @Test @DisplayName("Monthly offer: eligibility from paid certs, claim, approve, fulfil")
    void monthly_full_flow() throws Exception {
        long offerId = createOffer(Map.of(
                "code", "MONTHLY_TEST",
                "title", "Monthly Excellence",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 2,
                "rewardType", "MEMENTO",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        // No eligible certs yet → not eligible
        assertThat(viewFor(offerId).at("/eligible").asBoolean()).isFalse();
        // 2 paid, APPROVED certificates this month → eligible
        paidApprovedCert(s1, course);
        paidApprovedCert(s2, course);
        com.fasterxml.jackson.databind.JsonNode view = viewFor(offerId);
        assertThat(view.at("/eligible").asBoolean()).isTrue();
        assertThat(view.at("/progress").asInt()).isEqualTo(2);
        // Claim (first succeeds)
        String claimResp = mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        // Duplicate claim for the same window → 409
        mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());
        // Admin reviews
        String claims = mvc.perform(get("/api/admin/offers/claims?status=PENDING")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        long id = mapper.readTree(claims).at("/data/content/0/id").asLong();
        mvc.perform(post("/api/admin/offers/claims/" + id + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Verified\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        mvc.perform(post("/api/admin/offers/claims/" + id + "/fulfil")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Memento dispatched\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FULFILLED"));
    }
    @Test @DisplayName("Monthly offer: PENDING cert does not count toward eligibility")
    void pending_certs_do_not_count() throws Exception {
        long offerId = createOffer(Map.of(
                "code", "MONTHLY_PENDING",
                "title", "Monthly",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 1,
                "rewardType", "MEMENTO",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        // PENDING payment, APPROVED — not eligible
        certificateRepository.save(Certificate.builder()
                .institute(institute).student(s1).course(course)
                .status(Certificate.Status.APPROVED)
                .paymentStatus(PaymentStatus.PENDING)
                .amount(new BigDecimal("250")).build());
        assertThat(viewFor(offerId).at("/eligible").asBoolean()).isFalse();
    }
    // ── Batch-size metric ───────────────────────────────────
    @Test @DisplayName("Batch offer: paid 200-equivalent batch unlocks tiered claim; wrong tier 409")
    void batch_offer_tiers() throws Exception {
        long offerId = createOffer(Map.of(
                "code", "DIGITAL_TEST",
                "title", "Digital Growth",
                "metric", "BATCH_SIZE",
                "threshold", 3,
                "discountUnitPrice", 100,
                "rewardType", "FREE_WEBSITE",
                "tiersJson", "[{\"label\":\"STANDARD\",\"value\":\"₹20,000\"},"
                           + "{\"label\":\"PREMIUM\",\"value\":\"₹22,500\"}]",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        // No batch yet → progress 0
        com.fasterxml.jackson.databind.JsonNode v0 = viewFor(offerId);
        assertThat(v0.at("/eligible").asBoolean()).isFalse();
        assertThat(v0.at("/progress").asInt()).isZero();
        // Paid batch of 3 certs (threshold) → eligible
        CertificateBatch batch = batchRepository.save(CertificateBatch.builder()
                .batchCode("BATCH-TEST-0001").institute(institute)
                .certificateCount(3).unitAmount(new BigDecimal("100"))
                .totalAmount(new BigDecimal("300"))
                .type(CertificateBatch.Type.BULK)
                .paymentStatus(PaymentStatus.PAID)
                .batchStatus(CertificateBatch.BatchStatus.COMPLETED).build());
        com.fasterxml.jackson.databind.JsonNode view = viewFor(offerId);
        assertThat(view.at("/eligible").asBoolean()).isTrue();
        assertThat(view.at("/progress").asInt()).isEqualTo(3);
        assertThat(view.at("/qualifyingBatchCode").asText()).isEqualTo("BATCH-TEST-0001");
        // Invalid tier → 409
        mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tierLabel\":\"GOLD\"}"))
                .andExpect(status().isConflict());
        // Valid tier → claim
        mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tierLabel\":\"PREMIUM\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.tierLabel").value("PREMIUM"))
                .andExpect(jsonPath("$.data.batchCode").value("BATCH-TEST-0001"));
        // Batch offers are one-time per institute → duplicate 409
        mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tierLabel\":\"PREMIUM\"}"))
                .andExpect(status().isConflict());
        // Other institute sees the offer but is NOT eligible (isolation)
        String otherResp = mvc.perform(get("/api/institute/offers")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        com.fasterxml.jackson.databind.JsonNode otherView = null;
        for (com.fasterxml.jackson.databind.JsonNode v : mapper.readTree(otherResp).at("/data")) {
            if (v.at("/offer/id").asLong() == offerId) otherView = v;
        }
        assertThat(otherView).isNotNull();
        assertThat(otherView.at("/eligible").asBoolean()).isFalse();
        assertThat(otherView.at("/claim").isMissingNode()).isTrue();
    }
    // ── Single-batch rule (Digital Growth program semantics) ──
    @Test @DisplayName("Single-batch rule: no accumulation across batches, rate enforced")
    void single_batch_no_accumulation() throws Exception {
        long offerId = createOffer(Map.of(
                "code", "SINGLE_BATCH_TEST",
                "title", "Digital Growth 2027",
                "metric", "BATCH_SIZE",
                "threshold", 3,
                "discountUnitPrice", 100,
                "rewardType", "FREE_WEBSITE",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        // Three separate paid ₹100 batches of 1 cert each — must NOT accumulate
        for (int i = 0; i < 3; i++) {
            batchRepository.save(CertificateBatch.builder()
                    .batchCode("BATCH-SB-" + i).institute(institute)
                    .certificateCount(1).unitAmount(new BigDecimal("100"))
                    .totalAmount(new BigDecimal("100"))
                    .type(CertificateBatch.Type.BULK)
                    .paymentStatus(PaymentStatus.PAID)
                    .batchStatus(CertificateBatch.BatchStatus.COMPLETED).build());
        }
        // A 3-cert batch paid at the standard ₹250 rate does not unlock a
        // ₹100-rate offer either
        batchRepository.save(CertificateBatch.builder()
                .batchCode("BATCH-SB-250").institute(institute)
                .certificateCount(3).unitAmount(new BigDecimal("250"))
                .totalAmount(new BigDecimal("750"))
                .type(CertificateBatch.Type.BULK)
                .paymentStatus(PaymentStatus.PAID)
                .batchStatus(CertificateBatch.BatchStatus.COMPLETED).build());
        com.fasterxml.jackson.databind.JsonNode v = viewFor(offerId);
        assertThat(v.at("/eligible").asBoolean()).isFalse();
        assertThat(v.at("/progress").asInt()).isEqualTo(1);   // largest single ₹100 batch
        // One single ₹100 batch of 3 certs → unlocked
        CertificateBatch qualifying = batchRepository.save(CertificateBatch.builder()
                .batchCode("BATCH-SB-OK").institute(institute)
                .certificateCount(3).unitAmount(new BigDecimal("100"))
                .totalAmount(new BigDecimal("300"))
                .type(CertificateBatch.Type.BULK)
                .paymentStatus(PaymentStatus.PAID)
                .batchStatus(CertificateBatch.BatchStatus.COMPLETED).build());
        v = viewFor(offerId);
        assertThat(v.at("/eligible").asBoolean()).isTrue();
        assertThat(v.at("/progress").asInt()).isEqualTo(3);
        assertThat(v.at("/qualifyingBatchCode").asText()).isEqualTo("BATCH-SB-OK");
        // Claim + duplicate prevention on the single-batch offer
        mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tierLabel\":\"STANDARD\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tierLabel\":\"STANDARD\"}"))
                .andExpect(status().isConflict());
    }

    // ── Monthly metric unchanged (cumulative within the month) ─
    @Test @DisplayName("Monthly offer keeps cumulative counting across the month")
    void monthly_remains_cumulative() throws Exception {
        long offerId = createOffer(Map.of(
                "code", "MONTHLY_CUM_TEST",
                "title", "Monthly",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 3,
                "rewardType", "MEMENTO",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        // Certificates from separate contexts accumulate within the month
        paidApprovedCert(s1, course);
        paidApprovedCert(s2, course);
        paidApprovedCert(s3, course);
        com.fasterxml.jackson.databind.JsonNode v = viewFor(offerId);
        assertThat(v.at("/progress").asInt()).isEqualTo(3);
        assertThat(v.at("/eligible").asBoolean()).isTrue();
    }

    // ── Pricing hook ────────────────────────────────────────
    @Test @DisplayName("Batch-volume offer re-prices a qualifying bulk batch at ₹100/cert")
    void offer_price_applies_to_bulk() throws Exception {
        createOffer(Map.of(
                "code", "PRICE_TEST",
                "title", "Growth",
                "metric", "BATCH_SIZE",
                "threshold", 3,
                "discountUnitPrice", 100,
                "rewardType", "FREE_WEBSITE",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        List<Map<String, Object>> rows = List.of(
                Map.of("studentId", s1.getStudentId(), "course", "Typing", "marks", "80", "grade", "A"),
                Map.of("studentId", s2.getStudentId(), "course", "Typing", "marks", "85", "grade", "A"),
                Map.of("studentId", s3.getStudentId(), "course", "Typing", "marks", "90", "grade", "A"));
        mvc.perform(post("/api/institute/batches/bulk/rows")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("rows", rows))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.batch.certificateCount").value(3))
                .andExpect(jsonPath("$.data.batch.totalAmount").value(300))
                .andExpect(jsonPath("$.data.batch.unitAmount").value(100));
    }
    @Test @DisplayName("Below-threshold bulk batch keeps the standard ₹250 rate")
    void below_threshold_keeps_250() throws Exception {
        createOffer(Map.of(
                "code", "PRICE_TEST_2",
                "title", "Growth",
                "metric", "BATCH_SIZE",
                "threshold", 5,
                "discountUnitPrice", 100,
                "rewardType", "FREE_WEBSITE",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        List<Map<String, Object>> rows = List.of(
                Map.of("studentId", s1.getStudentId(), "course", "Typing", "marks", "80", "grade", "A"),
                Map.of("studentId", s2.getStudentId(), "course", "Typing", "marks", "85", "grade", "A"));
        mvc.perform(post("/api/institute/batches/bulk/rows")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("rows", rows))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.batch.totalAmount").value(500));
    }
    // ── Claim before eligible / validation ───────────────────
    @Test @DisplayName("Future offer: visible as upcoming (not eligible), claim 409; paused/archived hidden")
    void upcoming_visible_claim_blocked_and_hidden_states() throws Exception {
        // Paused and archived ACTIVE-window offers stay hidden
        long pausedId = createOffer(Map.of(
                "code", "PAUSED_TEST",
                "title", "Paused",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 5,
                "rewardType", "MEMENTO",
                "status", "PAUSED",
                "startsOn", LocalDate.now(IST).toString()));
        long archivedId = createOffer(Map.of(
                "code", "ARCHIVED_TEST",
                "title", "Archived",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 5,
                "rewardType", "MEMENTO",
                "status", "ARCHIVED",
                "startsOn", LocalDate.now(IST).toString()));
        // Not yet launched (starts tomorrow) → visible as upcoming
        long offerId = createOffer(Map.of(
                "code", "SCHED_TEST",
                "title", "Coming Soon",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 5,
                "rewardType", "MEMENTO",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).plusDays(1).toString()));
        com.fasterxml.jackson.databind.JsonNode upcoming = viewFor(offerId);
        assertThat(upcoming).isNotNull();
        assertThat(upcoming.at("/upcoming").asBoolean()).isTrue();
        assertThat(upcoming.at("/eligible").asBoolean()).isFalse();
        assertThat(upcoming.at("/offer/startsOn").asText())
                .isEqualTo(LocalDate.now(IST).plusDays(1).toString());
        // Claim before launch → 409 with launch date in message
        mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DATA_CONFLICT"));
        // Started offer, but eligibility not met → 409 too
        long startedId = createOffer(Map.of(
                "code", "STARTED_TEST",
                "title", "Running",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 5,
                "rewardType", "MEMENTO",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        com.fasterxml.jackson.databind.JsonNode started = viewFor(startedId);
        assertThat(started.at("/upcoming").asBoolean()).isFalse();
        assertThat(started.at("/eligible").asBoolean()).isFalse();
        mvc.perform(post("/api/institute/offers/" + startedId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());
        // Paused / archived are NOT in the visible list
        com.fasterxml.jackson.databind.JsonNode all = instituteOffers();
        java.util.Set<Long> ids = new java.util.HashSet<>();
        for (com.fasterxml.jackson.databind.JsonNode v : all) ids.add(v.at("/offer/id").asLong());
        assertThat(ids).doesNotContain(pausedId, archivedId);
    }
    // ── Banner ──────────────────────────────────────────────
    @Test @DisplayName("Banner upload (admin) and public serving")
    void banner_upload_and_serve() throws Exception {
        long offerId = createOffer(Map.of(
                "code", "BANNER_TEST",
                "title", "Banner",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 1,
                "rewardType", "MEMENTO",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        MockMultipartFile banner = new MockMultipartFile(
                "banner", "banner.png", "image/png", new byte[]{1, 2, 3, 4});
        mvc.perform(multipart("/api/admin/offers/" + offerId + "/banner")
                        .file(banner)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasBanner").value(true));
        mvc.perform(get("/api/public/offers/" + offerId + "/banner"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
        mvc.perform(get("/api/public/offers/999999/banner"))
                .andExpect(status().isNotFound());
    }
    // ── Admin management ────────────────────────────────────
    @Test @DisplayName("Offer CRUD: duplicate code 409, status change, claims list")
    void admin_crud() throws Exception {
        createOffer(Map.of(
                "code", "CRUD_TEST",
                "title", "T",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 1,
                "rewardType", "MEMENTO",
                "status", "DRAFT",
                "startsOn", LocalDate.now(IST).toString()));
        // Duplicate code
        mvc.perform(post("/api/admin/offers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "code", "CRUD_TEST", "title", "T2",
                                "metric", "MONTHLY_CERTIFICATES", "threshold", 1,
                                "rewardType", "MEMENTO", "status", "DRAFT"))))
                .andExpect(status().isConflict());
        // Draft offers are not visible to institutes
        mvc.perform(get("/api/institute/offers")
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(jsonPath("$.data.length()").value(0));
        // End before start → 409
        mvc.perform(post("/api/admin/offers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "code", "CRUD_BAD", "title", "T2",
                                "metric", "MONTHLY_CERTIFICATES", "threshold", 1,
                                "rewardType", "MEMENTO", "status", "ACTIVE",
                                "startsOn", "2027-06-01", "endsOn", "2027-05-01"))))
                .andExpect(status().isConflict());
        // List (admin) contains the draft
        String all = mvc.perform(get("/api/admin/offers")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long id = mapper.readTree(all).at("/data/content/0/id").asLong();
        mvc.perform(patch("/api/admin/offers/" + id + "/status?status=ACTIVE")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
    }
    // ── Institute claim history isolation ───────────────────
    @Test @DisplayName("Institute claims history is institute-scoped")
    void claims_isolated() throws Exception {
        long offerId = createOffer(Map.of(
                "code", "ISO_TEST",
                "title", "Monthly",
                "metric", "MONTHLY_CERTIFICATES",
                "threshold", 1,
                "rewardType", "MEMENTO",
                "status", "ACTIVE",
                "startsOn", LocalDate.now(IST).toString()));
        paidApprovedCert(s1, course);
        mvc.perform(post("/api/institute/offers/" + offerId + "/claim")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/institute/offers/claims")
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].instituteName").value("Institute A"));
        mvc.perform(get("/api/institute/offers/claims")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(jsonPath("$.data.length()").value(0));
    }
    // ── Helpers ─────────────────────────────────────────────
    private long createOffer(Map<String, Object> body) throws Exception {
        String resp = mvc.perform(post("/api/admin/offers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(resp).at("/data/id").asLong();
    }
    /** GET /api/institute/offers and return the parsed data array. */
    private com.fasterxml.jackson.databind.JsonNode instituteOffers() throws Exception {
        String resp = mvc.perform(get("/api/institute/offers")
                .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(resp).at("/data");
    }
    /** The view for the given offer id, or null. */
    private com.fasterxml.jackson.databind.JsonNode viewFor(long offerId) throws Exception {
        for (com.fasterxml.jackson.databind.JsonNode v : instituteOffers()) {
            if (v.at("/offer/id").asLong() == offerId) return v;
        }
        return null;
    }
    private void paidApprovedCert(Student s, Course c) {
        certificateRepository.save(Certificate.builder()
                .institute(institute).student(s).course(c)
                .status(Certificate.Status.APPROVED)
                .paymentStatus(PaymentStatus.PAID)
                .amount(new BigDecimal("250")).build());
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
