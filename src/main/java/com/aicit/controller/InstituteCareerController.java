package com.aicit.controller;

import com.aicit.dto.response.*;
import com.aicit.entity.Institute;
import com.aicit.entity.InstituteUser;
import com.aicit.repository.InstituteUserRepository;
import com.aicit.service.CareerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Institute-facing Career Connect endpoints.
 * Requires INSTITUTE_ADMIN or INSTITUTE_STAFF role.
 * Data is scoped strictly to the authenticated institute — no cross-institute access.
 */
@RestController
@RequestMapping("/api/institute/careers")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('INSTITUTE_ADMIN','INSTITUTE_STAFF')")
@Tag(name = "Institute – Career Connect",
     description = "Available jobs, institute-level application stats, and career performance")
@SecurityRequirement(name = "bearerAuth")
public class InstituteCareerController {

    private final CareerService          careerService;
    private final InstituteUserRepository instituteUserRepository;

    // ── Available jobs (to share with students) ───────────────

    @GetMapping("/jobs")
    @Operation(summary = "List available job opportunities (for sharing with students)")
    public ResponseEntity<ApiResponse<PagedResponse<JobResponse>>> listJobs(
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Jobs retrieved",
                careerService.instituteListJobs(page, size)));
    }

    // ── Career summary (dashboard card) ──────────────────────

    @GetMapping("/summary")
    @Operation(summary = "Career Connect summary stats for this institute's dashboard")
    public ResponseEntity<ApiResponse<InstituteCareerSummaryResponse>> summary(
            Authentication auth) {
        Institute institute = resolveInstitute(auth);
        return ResponseEntity.ok(ApiResponse.success("Career summary retrieved",
                careerService.instituteCareerSummary(institute.getId())));
    }

    // ── Applications from this institute ──────────────────────

    @GetMapping("/applications")
    @Operation(summary = "Applications submitted by students from this institute",
               description = "Personal contact details (mobile, full email) are masked. " +
                             "Resumes are not accessible to institutes.")
    public ResponseEntity<ApiResponse<PagedResponse<JobApplicationResponse>>> listApplications(
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        Institute institute = resolveInstitute(auth);
        return ResponseEntity.ok(ApiResponse.success("Applications retrieved",
                careerService.instituteListApplications(institute.getId(), page, size)));
    }

    // ── Helpers ───────────────────────────────────────────────

    private Institute resolveInstitute(Authentication auth) {
        InstituteUser user = instituteUserRepository.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException(
                        "Authenticated institute user not found: " + auth.getName()));
        return user.getInstitute();
    }
}
