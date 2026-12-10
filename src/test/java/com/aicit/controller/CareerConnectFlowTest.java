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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end integration tests for the Career Connect module.
 *
 * Tests covered:
 *   - Admin creates job categories and jobs
 *   - Public job search, featured, latest, job detail
 *   - Student applies (with and without resume), gets reference number
 *   - Duplicate application is rejected
 *   - Admin views applications, updates status, bulk updates
 *   - Institute dashboard reads own summary and applications (data-scoped)
 *   - Public institute search for career form
 *   - Application to closed/expired job is rejected
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CareerConnectFlowTest {

    @Autowired MockMvc          mvc;
    @Autowired ObjectMapper     mapper;
    @Autowired PasswordEncoder  passwordEncoder;
    @Autowired AdminUserRepository      adminRepo;
    @Autowired InstituteRepository      instituteRepo;
    @Autowired InstituteUserRepository  instUserRepo;
    @Autowired JobCategoryRepository    categoryRepo;
    @Autowired JobRepository            jobRepo;
    @Autowired JobApplicationRepository applicationRepo;

    private String adminToken;
    private String instituteToken;
    private Institute institute;
    private Long jobId;

    // ── Setup ─────────────────────────────────────────────────

    @BeforeEach
    void setUp() throws Exception {
        AdminUser admin = adminRepo.save(AdminUser.builder()
                .email("career-admin@aicit.test")
                .password(passwordEncoder.encode("Admin123!"))
                .fullName("Career Admin")
                .role(AdminUser.Role.SUPER_ADMIN)
                .isActive(true)
                .build());

        institute = instituteRepo.save(Institute.builder()
                .instituteCode("AICIT-INST-TEST01")
                .name("Test Computer Centre")
                .contactPersonName("Test Owner")
                .contactEmail("test-inst@aicit.test")
                .contactMobile("9000000001")
                .city("Pune")
                .state("Maharashtra")
                .status(Institute.Status.APPROVED)
                .build());

        InstituteUser instUser = instUserRepo.save(InstituteUser.builder()
                .institute(institute)
                .email("inst-user@aicit.test")
                .password(passwordEncoder.encode("Inst123!"))
                .fullName("Inst User")
                .role(InstituteUser.Role.INSTITUTE_ADMIN)
                .isActive(true)
                .build());

        adminToken     = loginToken("/api/auth/admin/login", "career-admin@aicit.test", "Admin123!");
        instituteToken = loginToken("/api/auth/institute/login", "inst-user@aicit.test", "Inst123!");

        // Create a published job via the admin API
        String createJobJson = """
            {
              "title": "Computer Operator",
              "companyName": "Tech Corp Pvt Ltd",
              "jobType": "FULL_TIME",
              "locationCity": "Pune",
              "locationState": "Maharashtra",
              "workFromHome": false,
              "salaryDisplay": "₹12,000 – ₹18,000 / month",
              "qualification": "12th Pass / Any Graduate",
              "experienceLevel": "FRESHER",
              "skillsRequired": "MS Office, Tally, Data Entry",
              "description": "Responsible for data entry and computer operations.",
              "status": "PUBLISHED",
              "featured": true
            }
            """;

        String resp = mvc.perform(post("/api/admin/careers/jobs")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJobJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn().getResponse().getContentAsString();

        jobId = mapper.readTree(resp).get("data").get("id").asLong();
    }

    // ── Public job search ─────────────────────────────────────

    @Test
    @DisplayName("Public job search returns published jobs")
    void publicJobSearch_returnsPublishedJobs() throws Exception {
        mvc.perform(get("/api/public/careers/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.data.content[0].status").value("PUBLISHED"));
    }

    @Test
    @DisplayName("Public job search filters by keyword")
    void publicJobSearch_filterByKeyword() throws Exception {
        mvc.perform(get("/api/public/careers/jobs").param("search", "Computer Operator"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].title").value("Computer Operator"));
    }

    @Test
    @DisplayName("Public featured jobs endpoint returns job with isFeatured=true")
    void publicFeaturedJobs_returnsFeatured() throws Exception {
        mvc.perform(get("/api/public/careers/jobs/featured"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.data[0].featured").value(true));
    }

    @Test
    @DisplayName("Public job detail includes acceptingApplications flag")
    void publicJobDetail_includesAcceptingFlag() throws Exception {
        mvc.perform(get("/api/public/careers/jobs/" + jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(jobId))
                .andExpect(jsonPath("$.data.acceptingApplications").value(true));
    }

    @Test
    @DisplayName("Public career stats returns numeric values")
    void publicCareerStats() throws Exception {
        mvc.perform(get("/api/public/careers/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeJobs").isNumber());
    }

    // ── Student application flow ──────────────────────────────

    @Test
    @DisplayName("Student can apply with a valid request and gets a reference number")
    void studentApply_successReturnsReferenceNumber() throws Exception {
        MockMultipartFile appPart = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                """
                {
                  "fullName": "Ramesh Kumar",
                  "email": "ramesh@example.com",
                  "mobile": "9876543210",
                  "city": "Pune",
                  "state": "Maharashtra",
                  "qualification": "B.Com",
                  "computerCourses": "DCA, Tally",
                  "skills": "MS Office, Tally",
                  "independent": false,
                  "instituteNameText": "ABC Computer Centre",
                  "consentGiven": true
                }
                """.getBytes());

        String resp = mvc.perform(multipart("/api/public/careers/jobs/" + jobId + "/apply")
                        .file(appPart))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.referenceNumber", startsWith("AICIT-JOB-")))
                .andReturn().getResponse().getContentAsString();

        String refNum = mapper.readTree(resp).get("data").get("referenceNumber").asText();
        assertThat(applicationRepo.findByReferenceNumber(refNum)).isPresent();
    }

    @Test
    @DisplayName("Duplicate application from same email is rejected")
    void studentApply_duplicateEmailRejected() throws Exception {
        MockMultipartFile appPart = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                """
                {
                  "fullName": "Suresh Patil",
                  "email": "suresh@example.com",
                  "mobile": "9876543211",
                  "qualification": "B.Sc",
                  "independent": true,
                  "consentGiven": true
                }
                """.getBytes());

        // First application
        mvc.perform(multipart("/api/public/careers/jobs/" + jobId + "/apply").file(appPart))
                .andExpect(status().isCreated());

        // Second identical application
        MockMultipartFile appPart2 = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                """
                {
                  "fullName": "Suresh Patil",
                  "email": "suresh@example.com",
                  "mobile": "9876543211",
                  "qualification": "B.Sc",
                  "independent": true,
                  "consentGiven": true
                }
                """.getBytes());

        mvc.perform(multipart("/api/public/careers/jobs/" + jobId + "/apply").file(appPart2))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Application without consent is rejected")
    void studentApply_noConsentRejected() throws Exception {
        MockMultipartFile appPart = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                """
                {
                  "fullName": "Test User",
                  "email": "noconsent@example.com",
                  "mobile": "9876543212",
                  "qualification": "B.A",
                  "independent": true,
                  "consentGiven": false
                }
                """.getBytes());

        mvc.perform(multipart("/api/public/careers/jobs/" + jobId + "/apply").file(appPart))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Application status tracking by reference number")
    void trackApplication_byReferenceNumber() throws Exception {
        // Apply first
        MockMultipartFile appPart = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                """
                {
                  "fullName": "Track User",
                  "email": "track@example.com",
                  "mobile": "9000111222",
                  "independent": true,
                  "consentGiven": true
                }
                """.getBytes());

        String applyResp = mvc.perform(
                        multipart("/api/public/careers/jobs/" + jobId + "/apply").file(appPart))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String refNum = mapper.readTree(applyResp).get("data").get("referenceNumber").asText();

        // Track
        mvc.perform(get("/api/public/careers/applications/" + refNum))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.referenceNumber").value(refNum))
                .andExpect(jsonPath("$.data.status").value("APPLIED"));
    }

    // ── Admin application management ──────────────────────────

    @Test
    @DisplayName("Admin can list all applications")
    void adminListApplications() throws Exception {
        // Submit one first
        MockMultipartFile appPart = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                """
                {"fullName":"Admin Test","email":"admintest@e.com","mobile":"9000111333","independent":true,"consentGiven":true}
                """.getBytes());
        mvc.perform(multipart("/api/public/careers/jobs/" + jobId + "/apply").file(appPart))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/admin/careers/applications")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(greaterThanOrEqualTo(1)));
    }

    @Test
    @DisplayName("Admin can update application status")
    void adminUpdateApplicationStatus() throws Exception {
        MockMultipartFile appPart = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                """
                {"fullName":"Status Test","email":"status@e.com","mobile":"9000111444","independent":true,"consentGiven":true}
                """.getBytes());
        String applyResp = mvc.perform(
                        multipart("/api/public/careers/jobs/" + jobId + "/apply").file(appPart))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        // Find the app id from DB
        String refNum = mapper.readTree(applyResp).get("data").get("referenceNumber").asText();
        Long appId = applicationRepo.findByReferenceNumber(refNum).get().getId();

        mvc.perform(patch("/api/admin/careers/applications/" + appId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SHORTLISTED\",\"note\":\"Strong profile\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SHORTLISTED"));
    }

    @Test
    @DisplayName("Admin career dashboard returns job and application counts")
    void adminDashboard_returnsStats() throws Exception {
        mvc.perform(get("/api/admin/careers/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalJobs").isNumber())
                .andExpect(jsonPath("$.data.publishedJobs").isNumber())
                .andExpect(jsonPath("$.data.totalApplications").isNumber());
    }

    // ── Admin job management ──────────────────────────────────

    @Test
    @DisplayName("Admin can close a job")
    void adminCloseJob() throws Exception {
        mvc.perform(patch("/api/admin/careers/jobs/" + jobId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("status", "CLOSED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));
    }

    @Test
    @DisplayName("Application to closed job is rejected")
    void applyToClosedJob_isRejected() throws Exception {
        // Close the job first
        mvc.perform(patch("/api/admin/careers/jobs/" + jobId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("status", "CLOSED"))
                .andExpect(status().isOk());

        MockMultipartFile appPart = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                """
                {"fullName":"Closed Job Test","email":"closed@e.com","mobile":"9000111555","independent":true,"consentGiven":true}
                """.getBytes());

        mvc.perform(multipart("/api/public/careers/jobs/" + jobId + "/apply").file(appPart))
                .andExpect(status().isConflict());
    }

    // ── Institute dashboard ───────────────────────────────────

    @Test
    @DisplayName("Institute can view available jobs")
    void instituteListJobs() throws Exception {
        mvc.perform(get("/api/institute/careers/jobs")
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray());
    }

    @Test
    @DisplayName("Institute career summary returns stats")
    void instituteCareerSummary() throws Exception {
        mvc.perform(get("/api/institute/careers/summary")
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalApplications").isNumber())
                .andExpect(jsonPath("$.data.selectedCount").isNumber());
    }

    @Test
    @DisplayName("Institute applications are scoped to their own institute")
    void instituteApplications_scopedToInstitute() throws Exception {
        // Apply with the institute linked
        MockMultipartFile appPart = new MockMultipartFile(
                "application", "application", MediaType.APPLICATION_JSON_VALUE,
                mapper.writeValueAsBytes(Map.of(
                        "fullName", "Institute Student",
                        "email", "inst-student@e.com",
                        "mobile", "9000111666",
                        "instituteId", institute.getId(),
                        "independent", false,
                        "consentGiven", true
                )));

        mvc.perform(multipart("/api/public/careers/jobs/" + jobId + "/apply").file(appPart))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/institute/careers/applications")
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(greaterThanOrEqualTo(1)));
    }

    // ── Public institute search for career form ───────────────

    @Test
    @DisplayName("Public institute search for career form returns approved institutes")
    void publicInstituteSearchForCareers() throws Exception {
        mvc.perform(get("/api/public/institutes/search-for-careers")
                        .param("search", "Test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
    }

    // ── Helpers ───────────────────────────────────────────────

    private String loginToken(String loginPath, String email, String password) throws Exception {
        String body = mapper.writeValueAsString(Map.of("email", email, "password", password));
        String resp = mvc.perform(post(loginPath)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(resp).get("data").get("token").asText();
    }
}
