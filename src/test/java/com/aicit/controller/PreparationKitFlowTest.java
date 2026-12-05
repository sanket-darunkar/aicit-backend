package com.aicit.controller;

import com.aicit.entity.*;
import com.aicit.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for the offline Certificate Preparation Kit and the admin
 * student-photo endpoints. Runs on H2 (test profile).
 *
 * Covers: single (1 student) and bulk (3 and 200 students) kits, photo
 * reusability from the student registration record, exact photo-filename
 * mapping inside Student_Details.xlsx, missing-photo manifest, certificate
 * numbers used once issued, payment gating, and authorization.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PreparationKitFlowTest {

    /** 1×1 transparent PNG. */
    private static final byte[] TINY_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    @Autowired MockMvc          mvc;
    @Autowired ObjectMapper     mapper;
    @Autowired PasswordEncoder  passwordEncoder;

    @Autowired AdminUserRepository        adminUserRepository;
    @Autowired InstituteRepository        instituteRepository;
    @Autowired InstituteUserRepository    instituteUserRepository;
    @Autowired StudentRepository          studentRepository;
    @Autowired CourseRepository           courseRepository;
    @Autowired CertificateRepository      certificateRepository;
    @Autowired CertificateBatchRepository batchRepository;

    private String adminToken;
    private String instituteToken;

    private Institute institute;
    private Course    course;

    @BeforeEach
    void setUp() throws Exception {
        adminUserRepository.save(AdminUser.builder()
                .email("kitadmin@aicit.test").password(passwordEncoder.encode("Admin123!"))
                .fullName("Kit Admin").role(AdminUser.Role.SUPER_ADMIN).isActive(true).build());

        institute = instituteRepository.save(Institute.builder()
                .instituteCode("INST-K").name("Kit Institute")
                .contactPersonName("K").contactEmail("kit@test.local").contactMobile("9000000010")
                .city("Pune").district("Pune").state("MH")
                .status(Institute.Status.APPROVED).build());

        instituteUserRepository.save(InstituteUser.builder()
                .institute(institute).email("kit@test.local")
                .password(passwordEncoder.encode("Inst123!"))
                .fullName("Kit Inst Admin").role(InstituteUser.Role.INSTITUTE_ADMIN)
                .isActive(true).build());

        course = courseRepository.save(Course.builder()
                .name("Diploma in Computer Application").code("DCA-K")
                .durationMonths(6).isActive(true).build());

        adminToken     = adminLogin();
        instituteToken = instituteLogin();
    }

    // ── 1 student (SINGLE application) ────────────────────────

    @Test @DisplayName("Kit(single): xlsx + photo, APP ref before issuing, cert number after")
    void single_kit() throws Exception {
        Student s = student("KS-001", "Rahul", "Sharma", true);
        Long batchId = createSingle(s.getId());

        // Before payment → 400
        mvc.perform(get("/api/admin/batches/{id}/preparation-kit", batchId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        payBatch(batchId);

        MockHttpServletResponse res = mvc.perform(get("/api/admin/batches/{id}/preparation-kit", batchId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/zip"))
                .andReturn().getResponse();

        Map<String, byte[]> entries = unzip(res.getContentAsByteArray());
        assertThat(entries).containsKey("Student_Details.xlsx");
        assertThat(entries).doesNotContainKey("Missing_Photos.txt");

        // Before processing there is no certificate number → stable APP ref
        List<Map<String, String>> rows = readXlsx(entries.get("Student_Details.xlsx"));
        assertThat(rows).hasSize(1);
        Map<String, String> row = rows.get(0);
        assertThat(row.get("Student ID")).isEqualTo("KS-001");
        assertThat(row.get("Student Name")).isEqualTo("Rahul_Sharma".replace('_', ' '));
        assertThat(row.get("Photo Available")).isEqualTo("YES");
        assertThat(row.get("Photo Filename")).startsWith("Student_Photos/APP-");
        assertThat(row.get("Photo Filename")).endsWith("_Rahul_Sharma.png");
        assertThat(row.get("Centre Code")).isEqualTo("INST-K");
        assertThat(row.get("Institute Name")).isEqualTo("Kit Institute");
        assertThat(row.get("Course")).isEqualTo("Diploma in Computer Application");

        String photoEntry = row.get("Photo Filename");
        assertThat(entries).containsKey(photoEntry);
        assertThat(entries.get(photoEntry)).isEqualTo(TINY_PNG);

        // Process → certificate number assigned → kit now uses it in the filename
        mvc.perform(post("/api/admin/batches/{id}/process", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        res = mvc.perform(get("/api/admin/batches/{id}/preparation-kit", batchId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn().getResponse();
        entries = unzip(res.getContentAsByteArray());
        rows = readXlsx(entries.get("Student_Details.xlsx"));

        String certNumber = rows.get(0).get("Certificate Number");
        assertThat(certNumber).isNotBlank();
        assertThat(rows.get(0).get("Photo Filename"))
                .startsWith("Student_Photos/" + certNumber + "_Rahul_Sharma.png");
        assertThat(entries).containsKey(rows.get(0).get("Photo Filename"));
    }

    // ── 3 students (BULK, one photo missing) ─────────────────

    @Test @DisplayName("Kit(bulk 3): 2 photos, 1 missing, manifest + NO in xlsx")
    void bulk3_kit_with_missing_photo() throws Exception {
        Student s1 = student("KB-001", "Priya", "Patil", true);
        student("KB-002", "Amit", "Verma", false);   // no photo
        Student s3 = student("KB-003", "Sneha", "Joshi", true);

        Long batchId = createBulk(List.of("KB-001", "KB-002", "KB-003"));
        payBatch(batchId);

        MockHttpServletResponse res = mvc.perform(get("/api/admin/batches/{id}/preparation-kit", batchId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn().getResponse();

        Map<String, byte[]> entries = unzip(res.getContentAsByteArray());
        List<Map<String, String>> rows = readXlsx(entries.get("Student_Details.xlsx"));
        assertThat(rows).hasSize(3);

        long withPhoto = rows.stream().filter(r -> "YES".equals(r.get("Photo Available"))).count();
        assertThat(withPhoto).isEqualTo(2);
        assertThat(entries).containsKey("Missing_Photos.txt");
        assertThat(new String(entries.get("Missing_Photos.txt")))
                .contains("Amit Verma".replace(' ', '_').replace('_', ' '));   // name listed
        assertThat(new String(entries.get("Missing_Photos.txt")))
                .contains("KB-002");

        long photoFiles = entries.keySet().stream()
                .filter(k -> k.startsWith("Student_Photos/")).count();
        assertThat(photoFiles).isEqualTo(2);
        assertThat(entries.keySet().stream()
                .anyMatch(k -> k.endsWith("_Amit_Verma.png"))).isFalse();

        // Missing-photo row says so instead of pointing at a file
        Map<String, String> amitRow = rows.stream()
                .filter(r -> "KB-002".equals(r.get("Student ID"))).findFirst().orElseThrow();
        assertThat(amitRow.get("Photo Available")).isEqualTo("NO");
        assertThat(amitRow.get("Photo Filename")).isEqualTo("PHOTO MISSING");

        // Thumbnails endpoint — one call, 2 thumbs
        mvc.perform(get("/api/admin/batches/{id}/photo-thumbnails", batchId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].base64Jpeg").isNotEmpty());
    }

    // ── 200 students (BULK) ──────────────────────────────────

    @Test @DisplayName("Kit(bulk 200): 200 xlsx rows, 200 unique photo files")
    void bulk200_kit() throws Exception {
        List<String> codes = new ArrayList<>();
        for (int i = 1; i <= 200; i++) {
            String code = String.format("KL-%03d", i);
            student(code, "Stu" + i, "Last" + i, true);
            codes.add(code);
        }

        Long batchId = createBulk(codes);
        payBatch(batchId);

        long start = System.currentTimeMillis();
        MockHttpServletResponse res = mvc.perform(get("/api/admin/batches/{id}/preparation-kit", batchId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn().getResponse();
        long took = System.currentTimeMillis() - start;

        Map<String, byte[]> entries = unzip(res.getContentAsByteArray());
        List<Map<String, String>> rows = readXlsx(entries.get("Student_Details.xlsx"));
        assertThat(rows).hasSize(200);

        long photoFiles = entries.keySet().stream()
                .filter(k -> k.startsWith("Student_Photos/")).count();
        assertThat(photoFiles).isEqualTo(200);

        // Every row's Photo Filename exists in the ZIP and is unique
        Set<String> names = new HashSet<>();
        for (Map<String, String> row : rows) {
            String f = row.get("Photo Filename");
            assertThat(entries).containsKey(f);
            assertThat(names.add(f)).isTrue();
        }

        // Should stream comfortably (no 200-student bulk should hang the request)
        assertThat(took).isLessThan(60_000);
    }

    // ── Admin photo endpoints on a certificate ────────────────

    @Test @DisplayName("Certificate student-photo endpoints: full + thumbnail + 404 when missing")
    void certificate_photo_endpoints() throws Exception {
        Student withPhoto    = student("KP-001", "Vikas", "Rane", true);
        Student withoutPhoto = student("KP-002", "Nilesh", "Kadam", false);

        Long batchId = createBulk(List.of("KP-001", "KP-002"));
        payBatch(batchId);

        List<Certificate> certs = certificateRepository.findByBatchIdFetched(batchId);
        Certificate cWith = certs.stream()
                .filter(c -> c.getStudent().getStudentId().equals("KP-001")).findFirst().orElseThrow();
        Certificate cWithout = certs.stream()
                .filter(c -> c.getStudent().getStudentId().equals("KP-002")).findFirst().orElseThrow();

        // Full photo, stored format
        mvc.perform(get("/api/admin/certificates/{id}/student-photo", cWith.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"));

        mvc.perform(get("/api/admin/certificates/{id}/student-photo", cWithout.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());

        // Thumbnail
        mvc.perform(get("/api/admin/certificates/{id}/student-photo/thumbnail", cWith.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG));

        // Admin student photo (by student id)
        mvc.perform(get("/api/admin/students/{id}/photo", withPhoto.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"));

        mvc.perform(get("/api/admin/students/{id}/photo", withoutPhoto.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    // ── Authorization ─────────────────────────────────────────

    @Test @DisplayName("Kit + photos: institute token → 403, anonymous → 401")
    void kit_and_photos_authorization() throws Exception {
        Student s = student("KA-001", "Ashish", "Bhat", true);
        Long batchId = createSingle(s.getId());
        payBatch(batchId);

        mvc.perform(get("/api/admin/batches/{id}/preparation-kit", batchId)
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/admin/batches/{id}/preparation-kit", batchId))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/admin/certificates/1/student-photo")
                        .header("Authorization", "Bearer " + instituteToken))
                .andExpect(status().isForbidden());
    }

    // ── Helpers ───────────────────────────────────────────────

    private Student student(String code, String first, String last, boolean withPhoto) {
        return studentRepository.save(Student.builder()
                .studentId(code).firstName(first).surname(last)
                .ownMobile("9" + code.replaceAll("[^0-9]", ""))
                .institute(institute)
                .status(Student.Status.ACTIVE)
                .photoData(withPhoto ? TINY_PNG : null)
                .photoMimeType(withPhoto ? "image/png" : null)
                .build());
    }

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

    private Long createBulk(List<String> studentCodes) throws Exception {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String code : studentCodes) {
            rows.add(Map.of("studentId", code, "course", "DCA-K",
                    "marks", "80", "grade", "A", "amount", 100));
        }
        String resp = mvc.perform(post("/api/institute/batches/bulk/rows")
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("rows", rows))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.createdCount").value(studentCodes.size()))
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(resp).at("/data/batch/id").asLong();
    }

    private void payBatch(Long batchId) throws Exception {
        mvc.perform(post("/api/institute/batches/{id}/utr", batchId)
                        .header("Authorization", "Bearer " + instituteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("utrNumber", "UTRKIT000001"))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/batches/{id}/verify-payment", batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    private Map<String, byte[]> unzip(byte[] zip) throws Exception {
        Map<String, byte[]> out = new HashMap<>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                zin.transferTo(bos);
                out.put(e.getName(), bos.toByteArray());
            }
        }
        return out;
    }

    /** Reads Student_Details.xlsx into a list of header→value maps (one per data row). */
    private List<Map<String, String>> readXlsx(byte[] xlsx) throws Exception {
        List<Map<String, String>> rows = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            var sheet = wb.getSheetAt(0);
            var header = sheet.getRow(0);
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Map<String, String> map = new LinkedHashMap<>();
                boolean any = false;
                for (int c = 0; c < header.getLastCellNum(); c++) {
                    String key = header.getCell(c).getStringCellValue();
                    String val = row.getCell(c) == null ? ""
                            : row.getCell(c).toString().replaceAll("\\.0$", "");
                    if (!val.isBlank()) any = true;
                    map.put(key, val.trim());
                }
                if (any) rows.add(map);
            }
        }
        return rows;
    }

    private String adminLogin() throws Exception {
        return login("/api/auth/admin/login", "kitadmin@aicit.test", "Admin123!");
    }

    private String instituteLogin() throws Exception {
        return login("/api/auth/institute/login", "kit@test.local", "Inst123!");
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
