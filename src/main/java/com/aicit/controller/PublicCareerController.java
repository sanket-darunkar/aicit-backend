package com.aicit.controller;

import com.aicit.dto.request.JobApplicationRequest;
import com.aicit.dto.response.*;
import com.aicit.service.CareerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * Public Career Connect endpoints — no authentication required.
 * Handles the public job portal, job search, and student application flow.
 */
@RestController
@RequestMapping("/api/public/careers")
@RequiredArgsConstructor
@Tag(name = "Public – Career Connect",
     description = "Public job portal, job search, job details, student applications")
public class PublicCareerController {

    private final CareerService careerService;

    // ── Job categories ────────────────────────────────────────

    @GetMapping("/categories")
    @Operation(summary = "List all active job categories")
    public ResponseEntity<ApiResponse<List<JobCategoryResponse>>> listCategories() {
        return ResponseEntity.ok(ApiResponse.success("Categories retrieved",
                careerService.listActiveCategories()));
    }

    // ── Job search ────────────────────────────────────────────

    @GetMapping("/jobs")
    @Operation(summary = "Search published jobs (paginated, filterable)")
    public ResponseEntity<ApiResponse<PagedResponse<JobResponse>>> searchJobs(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) Long   categoryId,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Boolean wfh,
            @RequestParam(required = false) String expLevel,
            @RequestParam(required = false) String qualification,
            @RequestParam(required = false) String skills,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "12") int size) {
        return ResponseEntity.ok(ApiResponse.success("Jobs retrieved",
                careerService.publicSearchJobs(search, jobType, categoryId,
                        state, city, wfh, expLevel, qualification, skills, page, size)));
    }

    @GetMapping("/jobs/featured")
    @Operation(summary = "Get featured job listings (up to 6)")
    public ResponseEntity<ApiResponse<List<JobResponse>>> featuredJobs() {
        return ResponseEntity.ok(ApiResponse.success("Featured jobs retrieved",
                careerService.publicFeaturedJobs()));
    }

    @GetMapping("/jobs/latest")
    @Operation(summary = "Get latest job listings")
    public ResponseEntity<ApiResponse<List<JobResponse>>> latestJobs(
            @RequestParam(defaultValue = "8") int limit) {
        return ResponseEntity.ok(ApiResponse.success("Latest jobs retrieved",
                careerService.publicLatestJobs(limit)));
    }

    @GetMapping("/jobs/{id}")
    @Operation(summary = "Get full job details (also increments view count)")
    public ResponseEntity<ApiResponse<JobResponse>> getJob(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Job retrieved",
                careerService.publicGetJob(id)));
    }

    // ── Career stats ──────────────────────────────────────────

    @GetMapping("/stats")
    @Operation(summary = "Public career portal statistics")
    public ResponseEntity<ApiResponse<Map<String, Object>>> careerStats() {
        return ResponseEntity.ok(ApiResponse.success("Career stats retrieved",
                careerService.publicCareerStats()));
    }

    // ── Student application flow ──────────────────────────────

    @PostMapping(value = "/jobs/{jobId}/apply", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Submit a job application",
               description = "Accepts multipart form data with application fields and an optional resume file (PDF/DOC/DOCX, max 2 MB). " +
                             "Sends a confirmation email and returns a reference number. Prevents duplicates.")
    public ResponseEntity<ApiResponse<JobApplicationResponse>> applyForJob(
            @PathVariable Long jobId,
            @Valid @RequestPart("application") JobApplicationRequest req,
            @RequestPart(value = "resume", required = false) MultipartFile resume) {
        JobApplicationResponse result = careerService.submitApplication(jobId, req, resume);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(
                        "Application submitted successfully! Your reference number is " + result.getReferenceNumber(),
                        result));
    }

    @GetMapping("/applications/{referenceNumber}")
    @Operation(summary = "Track application status by reference number")
    public ResponseEntity<ApiResponse<JobApplicationResponse>> trackApplication(
            @PathVariable String referenceNumber) {
        return ResponseEntity.ok(ApiResponse.success("Application found",
                careerService.getApplicationByReference(referenceNumber)));
    }

    // ── Institute list for application form dropdown ──────────
    // Reuses the existing public institute listing

}
