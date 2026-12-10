package com.aicit.controller;

import com.aicit.dto.request.*;
import com.aicit.dto.response.*;
import com.aicit.entity.AdminUser;
import com.aicit.entity.Job;
import com.aicit.repository.AdminUserRepository;
import com.aicit.service.CareerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Admin Career Connect endpoints.
 * Requires SUPER_ADMIN or MCA_ADMIN role.
 */
@RestController
@RequestMapping("/api/admin/careers")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN','MCA_ADMIN')")
@Tag(name = "Admin – Career Connect",
     description = "Job management, application review, analytics and resume download")
@SecurityRequirement(name = "bearerAuth")
public class AdminCareerController {

    private final CareerService       careerService;
    private final AdminUserRepository adminUserRepository;

    // ── Dashboard ─────────────────────────────────────────────

    @GetMapping("/dashboard")
    @Operation(summary = "Career module dashboard — job and application stats")
    public ResponseEntity<ApiResponse<CareerDashboardResponse>> dashboard() {
        return ResponseEntity.ok(ApiResponse.success("Dashboard retrieved",
                careerService.getAdminDashboard()));
    }

    // ── Job categories ────────────────────────────────────────

    @GetMapping("/categories")
    @Operation(summary = "List all categories (including inactive)")
    public ResponseEntity<ApiResponse<List<JobCategoryResponse>>> listCategories() {
        return ResponseEntity.ok(ApiResponse.success("Categories retrieved",
                careerService.adminListCategories()));
    }

    @PostMapping("/categories")
    @Operation(summary = "Create a new job category")
    public ResponseEntity<ApiResponse<JobCategoryResponse>> createCategory(
            @Valid @RequestBody JobCategoryRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Category created",
                        careerService.createCategory(req, admin(auth))));
    }

    @PutMapping("/categories/{id}")
    @Operation(summary = "Update a job category")
    public ResponseEntity<ApiResponse<JobCategoryResponse>> updateCategory(
            @PathVariable Long id,
            @Valid @RequestBody JobCategoryRequest req,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Category updated",
                careerService.updateCategory(id, req, admin(auth))));
    }

    @DeleteMapping("/categories/{id}")
    @Operation(summary = "Delete a category (only if unused)")
    public ResponseEntity<ApiResponse<Void>> deleteCategory(
            @PathVariable Long id, Authentication auth) {
        careerService.deleteCategory(id, admin(auth));
        return ResponseEntity.ok(ApiResponse.success("Category deleted"));
    }

    // ── Jobs CRUD ─────────────────────────────────────────────

    @GetMapping("/jobs")
    @Operation(summary = "List / search jobs (all statuses)")
    public ResponseEntity<ApiResponse<PagedResponse<JobResponse>>> listJobs(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long   categoryId,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success("Jobs retrieved",
                careerService.adminSearchJobs(status, search, categoryId, page, size)));
    }

    @GetMapping("/jobs/{id}")
    @Operation(summary = "Get full job details")
    public ResponseEntity<ApiResponse<JobResponse>> getJob(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Job retrieved",
                careerService.adminGetJob(id)));
    }

    @PostMapping("/jobs")
    @Operation(summary = "Create a new job listing")
    public ResponseEntity<ApiResponse<JobResponse>> createJob(
            @Valid @RequestBody JobRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Job created",
                        careerService.createJob(req, admin(auth))));
    }

    @PutMapping("/jobs/{id}")
    @Operation(summary = "Update a job listing")
    public ResponseEntity<ApiResponse<JobResponse>> updateJob(
            @PathVariable Long id,
            @Valid @RequestBody JobRequest req,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Job updated",
                careerService.updateJob(id, req, admin(auth))));
    }

    @PatchMapping("/jobs/{id}/status")
    @Operation(summary = "Change job status (DRAFT / PUBLISHED / CLOSED / ARCHIVED)")
    public ResponseEntity<ApiResponse<JobResponse>> setJobStatus(
            @PathVariable Long id,
            @RequestParam Job.Status status,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Job status updated",
                careerService.setJobStatus(id, status, admin(auth))));
    }

    @DeleteMapping("/jobs/{id}")
    @Operation(summary = "Delete a job (only if no applications exist; otherwise archive)")
    public ResponseEntity<ApiResponse<Void>> deleteJob(
            @PathVariable Long id, Authentication auth) {
        careerService.deleteJob(id, admin(auth));
        return ResponseEntity.ok(ApiResponse.success("Job deleted"));
    }

    // ── Applications ──────────────────────────────────────────

    @GetMapping("/applications")
    @Operation(summary = "Search / filter all job applications")
    public ResponseEntity<ApiResponse<PagedResponse<JobApplicationResponse>>> listApplications(
            @RequestParam(required = false) Long   jobId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long   instituteId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success("Applications retrieved",
                careerService.adminSearchApplications(jobId, status, instituteId, search, page, size)));
    }

    @GetMapping("/applications/{id}")
    @Operation(summary = "Get full application details")
    public ResponseEntity<ApiResponse<JobApplicationResponse>> getApplication(
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Application retrieved",
                careerService.adminGetApplication(id)));
    }

    @PatchMapping("/applications/{id}/status")
    @Operation(summary = "Update application status and optionally notify the applicant")
    public ResponseEntity<ApiResponse<JobApplicationResponse>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody ApplicationStatusUpdateRequest req,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Application status updated",
                careerService.updateApplicationStatus(id, req, admin(auth))));
    }

    @PostMapping("/applications/bulk-status")
    @Operation(summary = "Bulk-update application statuses")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> bulkUpdateStatus(
            @Valid @RequestBody BulkStatusUpdateRequest req,
            Authentication auth) {
        int count = careerService.bulkUpdateStatus(req, admin(auth));
        return ResponseEntity.ok(ApiResponse.success(
                count + " application(s) updated", Map.of("updatedCount", count)));
    }

    // ── Resume download ───────────────────────────────────────

    @GetMapping("/applications/{id}/resume")
    @Operation(summary = "Download applicant resume")
    public ResponseEntity<byte[]> downloadResume(@PathVariable Long id) {
        byte[] data     = careerService.getResumeBytes(id);
        String mime     = careerService.getResumeMimeType(id);
        String filename = careerService.getResumeFilename(id);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mime))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate")
                .header("X-Content-Type-Options", "nosniff")
                .body(data);
    }

    // ── Analytics ─────────────────────────────────────────────

    @GetMapping("/analytics/institute-wise")
    @Operation(summary = "Institute-wise application analytics (optionally filtered by job)")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> instituteWiseAnalytics(
            @RequestParam(required = false) Long jobId) {
        return ResponseEntity.ok(ApiResponse.success("Analytics retrieved",
                careerService.getInstituteWiseAnalytics(jobId)));
    }

    // ── Helpers ───────────────────────────────────────────────

    private AdminUser admin(Authentication auth) {
        return adminUserRepository.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException(
                        "Authenticated admin not found: " + auth.getName()));
    }
}
