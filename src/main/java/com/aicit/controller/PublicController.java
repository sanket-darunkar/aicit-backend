package com.aicit.controller;

import com.aicit.dto.request.ContactRequest;
import com.aicit.dto.request.InstituteRegistrationRequest;
import com.aicit.dto.response.ApiResponse;
import com.aicit.dto.response.CertificateResponse;
import com.aicit.dto.response.CourseResponse;
import com.aicit.dto.response.InstituteResponse;
import com.aicit.dto.response.PagedResponse;
import com.aicit.entity.Certificate;
import com.aicit.entity.InstituteUser;
import com.aicit.exception.ResourceNotFoundException;
import com.aicit.repository.CertificateRepository;
import com.aicit.repository.CertificateVerificationLogRepository;
import com.aicit.repository.CourseRepository;
import com.aicit.repository.InstituteRepository;
import com.aicit.repository.InstituteUserRepository;
import com.aicit.repository.StudentRepository;
import com.aicit.service.EmailService;
import com.aicit.service.InstituteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import com.aicit.entity.CertificateVerificationLog;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Public", description = "Publicly accessible endpoints — no authentication required")
public class PublicController {

    private final CertificateRepository            certificateRepository;
    private final CertificateVerificationLogRepository vlogRepository;
    private final CourseRepository                 courseRepository;
    private final InstituteRepository              instituteRepository;
    private final InstituteUserRepository          instituteUserRepository;
    private final StudentRepository                studentRepository;
    private final InstituteService                 instituteService;
    private final EmailService                     emailService;
    private final PasswordEncoder                  passwordEncoder;

    // Where public contact-form submissions are delivered.
    @org.springframework.beans.factory.annotation.Value("${app.contact.recipient:info@aicit.org.in}")
    private String contactRecipient;

    // ── Health ────────────────────────────────────────────────
    @GetMapping("/health")
    @Operation(summary = "Health check")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
                "status",  "UP",
                "service", "AICIT Platform",
                "time",    LocalDateTime.now().toString()));
    }

    // ── Certificate Verification ──────────────────────────────
    @GetMapping("/certificates/verify/{certificateNumber}")
    @Operation(summary = "Verify certificate",
               description = "Public certificate verification. Logs every attempt. Returns safe public fields only.")
    public ResponseEntity<ApiResponse<CertificateResponse>> verifyCertificate(
            @PathVariable String certificateNumber,
            HttpServletRequest request) {

        // JOIN FETCH eagerly loads all lazy associations in one query —
        // no open session / @Transactional needed.
        Certificate cert = certificateRepository.findByCertificateNumberFetched(certificateNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Certificate not found: " + certificateNumber));

        // Build the DTO first (while cert fields are in memory).
        CertificateResponse response = CertificateResponse.publicView(cert);

        // Log verification attempt — separate save, cert is already detached/loaded.
        try {
            var vlog = CertificateVerificationLog.builder()
                    .certificate(cert)
                    .certificateNumber(certificateNumber)
                    .verifiedAt(LocalDateTime.now())
                    .ipAddress(getClientIp(request))
                    .userAgent(request.getHeader("User-Agent"))
                    .result(cert.getStatus() == Certificate.Status.REVOKED
                            ? CertificateVerificationLog.Result.REVOKED
                            : CertificateVerificationLog.Result.FOUND)
                    .build();
            vlogRepository.save(vlog);
        } catch (Exception e) {
            // Never let a logging failure break the verification response.
            log.warn("Failed to save verification log for {}: {}", certificateNumber, e.getMessage());
        }

        return ResponseEntity.ok(ApiResponse.success("Certificate found", response));
    }

    // ── Courses ───────────────────────────────────────────────
    @GetMapping("/courses")
    @Operation(summary = "List all active courses")
    public ResponseEntity<ApiResponse<List<CourseResponse>>> getCourses() {
        List<CourseResponse> courses = courseRepository.findByIsActiveTrueOrderByNameAsc()
                .stream().map(CourseResponse::from).toList();
        // Course catalog changes rarely — let browsers/CDNs cache for 5 min.
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=300")
                .body(ApiResponse.success("Courses retrieved", courses));
    }

    @GetMapping("/courses/search")
    @Operation(summary = "Search active courses (paginated, filterable, sortable)")
    public ResponseEntity<ApiResponse<PagedResponse<CourseResponse>>> searchCourses(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "asc")  String direction,
            @RequestParam(defaultValue = "0")    int page,
            @RequestParam(defaultValue = "20")   int size) {
        // Fully-formed text LIKE pattern (or null) — avoids the lower(bytea)
        // null-parameter typing issue (see CourseRepository.search).
        String pattern = (search != null && !search.isBlank())
                ? "%" + search.trim().toLowerCase() + "%" : null;
        String cat = (category != null && !category.isBlank()) ? category.trim() : null;
        String sortField = switch (sort) {
            case "duration" -> "durationDays";
            case "code"     -> "code";
            case "category" -> "category";
            default         -> "name";
        };
        org.springframework.data.domain.Sort.Direction dir =
                "desc".equalsIgnoreCase(direction)
                        ? org.springframework.data.domain.Sort.Direction.DESC
                        : org.springframework.data.domain.Sort.Direction.ASC;
        int safeSize = Math.min(Math.max(size, 1), 100);
        var pageable = org.springframework.data.domain.PageRequest.of(
                Math.max(page, 0), safeSize,
                org.springframework.data.domain.Sort.by(dir, sortField));
        // Public search is restricted to ACTIVE courses only.
        var result = courseRepository.search(pattern, cat, Boolean.TRUE, pageable)
                .map(CourseResponse::from);
        return ResponseEntity.ok(ApiResponse.success(
                "Courses retrieved", PagedResponse.from(result)));
    }

    // ── Institute Registration ────────────────────────────────
    @PostMapping("/institutes/register")
    @Operation(summary = "Submit institute registration application")
    public ResponseEntity<ApiResponse<InstituteResponse>> registerInstitute(
            @Valid @RequestBody InstituteRegistrationRequest request) {
        InstituteResponse response = instituteService.register(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(
                        "Application submitted successfully. Our team will review and contact you within 3-5 working days.",
                        response));
    }

    // ── Platform Stats ────────────────────────────────────────
    @GetMapping("/stats")
    @Operation(summary = "Public platform statistics")
    public ResponseEntity<ApiResponse<Map<String, Long>>> getStats() {
        Map<String, Long> stats = Map.of(
            "totalInstitutes",   instituteRepository.countByStatus(com.aicit.entity.Institute.Status.APPROVED),
            "totalStudents",     studentRepository.count(),
            "totalCertificates", certificateRepository.countByStatus(Certificate.Status.ISSUED)
        );
        // Platform stats change slowly — cache for 2 minutes; avoids 3 COUNT queries per page load.
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=120")
                .body(ApiResponse.success("Stats retrieved", stats));
    }

    // ── Contact Form ──────────────────────────────────────────
    @PostMapping("/contact")
    @Operation(summary = "Submit contact form message")
    public ResponseEntity<ApiResponse<Void>> contact(
            @Valid @RequestBody ContactRequest req) {
        // Log the contact message — email admin notification
        String body = String.format("Contact Form Submission\n\nName: %s\nEmail: %s\nMobile: %s\nSubject: %s\n\nMessage:\n%s",
                req.getName(), req.getEmail(), req.getMobile(), req.getSubject(), req.getMessage());
        emailService.sendRawEmail(contactRecipient, "AICIT Contact Form: " + req.getSubject(), body);
        return ResponseEntity.ok(ApiResponse.success("Message received. We will get back to you shortly."));
    }

    // ── Forgot Password ───────────────────────────────────────
    @PostMapping("/forgot-password")
    @Transactional
    @Operation(summary = "Request password reset for institute portal",
               description = "Generates a new temporary password and emails it to the registered address. " +
                             "Always returns 200 to prevent email enumeration.")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(
            @RequestBody Map<String, String> body) {

        String email = body.getOrDefault("email", "").trim().toLowerCase();

        // Always return success — never reveal whether email exists (security)
        if (email.isBlank()) {
            return ResponseEntity.ok(ApiResponse.success(
                    "If that email is registered, a new password has been sent."));
        }

        // Legacy accounts may hold mixed-case emails — try both forms.
        InstituteUser user = instituteUserRepository.findByEmail(email)
                .or(() -> instituteUserRepository.findByEmail(
                        email.substring(0, 1).toUpperCase() + email.substring(1)))
                .orElse(null);

        if (user != null) {
            // Only reset for active users of approved institutes
            if (user.isActive()
                    && user.getInstitute().getStatus() == com.aicit.entity.Institute.Status.APPROVED) {

                String newPassword = UUID.randomUUID().toString().substring(0, 10);
                user.setPassword(passwordEncoder.encode(newPassword));
                instituteUserRepository.save(user);

                log.info("Password reset requested for institute user: {}", user.getEmail());

                emailService.sendPasswordResetEmail(
                        user.getEmail(),
                        user.getFullName(),
                        user.getInstitute().getName(),
                        newPassword);
            }
        }

        return ResponseEntity.ok(ApiResponse.success(
                "If that email is registered, a new password has been sent."));
    }

    // ── Institute search for Career Connect application form ──────────────
    // Returns a lightweight list of approved institutes for the dropdown.
    // Safe subset only: id, name, city, state — no contact details.
    @GetMapping("/institutes/search-for-careers")
    @Operation(summary = "Search approved institutes for the job application institute dropdown",
               description = "Returns id, name, city, state only — used to populate the application form dropdown.")
    public ResponseEntity<ApiResponse<java.util.List<java.util.Map<String, Object>>>> searchInstitutesForCareers(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "30") int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        var pg = instituteRepository.findByFilters(
                com.aicit.entity.Institute.Status.APPROVED.name(),
                (search != null && !search.isBlank()) ? search.trim() : null,
                org.springframework.data.domain.PageRequest.of(Math.max(page, 0), safeSize));
        java.util.List<java.util.Map<String, Object>> result = pg.getContent().stream()
                .map(i -> {
                    java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("id",    i.getId());
                    m.put("name",  i.getName());
                    m.put("city",  i.getCity());
                    m.put("state", i.getState());
                    m.put("code",  i.getInstituteCode());
                    return m;
                }).toList();
        return ResponseEntity.ok(ApiResponse.success("Institutes retrieved", result));
    }

    // ── Helpers ───────────────────────────────────────────────
    private String getClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
