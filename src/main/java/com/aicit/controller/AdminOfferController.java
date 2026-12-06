package com.aicit.controller;
import com.aicit.dto.request.OfferClaimActionRequest;
import com.aicit.dto.request.OfferRequest;
import com.aicit.dto.response.ApiResponse;
import com.aicit.dto.response.OfferClaimResponse;
import com.aicit.dto.response.OfferResponse;
import com.aicit.dto.response.PagedResponse;
import com.aicit.entity.AdminUser;
import com.aicit.entity.Offer;
import com.aicit.repository.AdminUserRepository;
import com.aicit.service.OfferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
@RestController
@RequestMapping("/api/admin/offers")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN','MCA_ADMIN')")
@Tag(name = "Admin – Offers & Rewards",
     description = "Dynamic reward program creation, scheduling, banners, claim approval & fulfilment")
@SecurityRequirement(name = "bearerAuth")
public class AdminOfferController {
    private final OfferService          offerService;
    private final AdminUserRepository   adminUserRepository;
    // ── Offer CRUD + scheduling ────────────────────────────────
    @GetMapping
    @Operation(summary = "List all offers (any status), with claim counts")
    public ResponseEntity<ApiResponse<PagedResponse<OfferResponse>>> list(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success("Offers retrieved",
                offerService.listAll(status, page, size)));
    }
    @GetMapping("/{id}")
    @Operation(summary = "Get one offer (full detail)")
    public ResponseEntity<ApiResponse<OfferResponse>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Offer retrieved",
                offerService.getById(id)));
    }
    @PostMapping
    @Operation(summary = "Create a reward offer (eligibility rules are data, never code)")
    public ResponseEntity<ApiResponse<OfferResponse>> create(
            @Valid @RequestBody OfferRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.success("Offer created", offerService.create(req, admin(auth))));
    }
    @PutMapping("/{id}")
    @Operation(summary = "Edit a reward offer (rules, schedule, reward, tiers)")
    public ResponseEntity<ApiResponse<OfferResponse>> update(
            @PathVariable Long id, @Valid @RequestBody OfferRequest req, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Offer updated",
                offerService.update(id, req, admin(auth))));
    }
    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate / pause / archive an offer")
    public ResponseEntity<ApiResponse<OfferResponse>> setStatus(
            @PathVariable Long id, @RequestParam Offer.Status status, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Offer status updated",
                offerService.setStatus(id, status, admin(auth))));
    }
    // ── Banner ─────────────────────────────────────────────────
    @PostMapping(value = "/{id}/banner", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload the offer's banner image (max 2 MB)")
    public ResponseEntity<ApiResponse<OfferResponse>> uploadBanner(
            @PathVariable Long id,
            @RequestParam("banner") MultipartFile banner,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Banner uploaded",
                offerService.uploadBanner(id, banner, admin(auth))));
    }
    @DeleteMapping("/{id}/banner")
    @Operation(summary = "Remove the offer's banner image")
    public ResponseEntity<ApiResponse<OfferResponse>> deleteBanner(
            @PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Banner removed",
                offerService.deleteBanner(id, admin(auth))));
    }
    // ── Claim review + fulfilment ──────────────────────────────
    @GetMapping("/claims")
    @Operation(summary = "All reward claims, filterable by status")
    public ResponseEntity<ApiResponse<PagedResponse<OfferClaimResponse>>> claims(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success("Claims retrieved",
                offerService.listClaims(status, page, size)));
    }
    @PostMapping("/claims/{id}/approve")
    @Operation(summary = "Approve a PENDING claim")
    public ResponseEntity<ApiResponse<OfferClaimResponse>> approve(
            @PathVariable Long id,
            @RequestBody(required = false) OfferClaimActionRequest req,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Claim approved",
                offerService.approveClaim(id, req != null ? req.getNote() : null, admin(auth))));
    }
    @PostMapping("/claims/{id}/reject")
    @Operation(summary = "Reject a PENDING claim (reason required)")
    public ResponseEntity<ApiResponse<OfferClaimResponse>> reject(
            @PathVariable Long id,
            @RequestBody(required = false) OfferClaimActionRequest req,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Claim rejected",
                offerService.rejectClaim(id, req != null ? req.getNote() : null, admin(auth))));
    }
    @PostMapping("/claims/{id}/fulfil")
    @Operation(summary = "Mark an APPROVED claim as fulfilled (reward delivered)")
    public ResponseEntity<ApiResponse<OfferClaimResponse>> fulfil(
            @PathVariable Long id,
            @RequestBody(required = false) OfferClaimActionRequest req,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Claim fulfilled",
                offerService.fulfilClaim(id, req != null ? req.getNote() : null, admin(auth))));
    }
    // ── Helpers ───────────────────────────────────────────────
    private AdminUser admin(Authentication auth) {
        return adminUserRepository.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException(
                        "Authenticated admin not found: " + auth.getName()));
    }
}
