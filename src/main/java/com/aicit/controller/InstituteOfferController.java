package com.aicit.controller;
import com.aicit.dto.request.OfferClaimRequest;
import com.aicit.dto.response.ApiResponse;
import com.aicit.dto.response.InstituteOfferView;
import com.aicit.dto.response.OfferClaimResponse;
import com.aicit.service.OfferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController
@RequestMapping("/api/institute/offers")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('INSTITUTE_ADMIN','INSTITUTE_STAFF')")
@Tag(name = "Institute – Offers & Rewards",
     description = "Offer catalogue with live server-computed eligibility, progress and claims")
@SecurityRequirement(name = "bearerAuth")
public class InstituteOfferController {
    private final OfferService offerService;
    @GetMapping
    @Operation(summary = "Active offers with eligibility, progress and claim status")
    public ResponseEntity<ApiResponse<List<InstituteOfferView>>> list(HttpServletRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Offers retrieved",
                offerService.listForInstitute(getInstituteId(request))));
    }
    @PostMapping("/{offerId}/claim")
    @Operation(summary = "Claim an unlocked reward (server re-validates eligibility)")
    public ResponseEntity<ApiResponse<OfferClaimResponse>> claim(
            @PathVariable Long offerId,
            @Valid @RequestBody(required = false) OfferClaimRequest req,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.success("Reward claim submitted for review",
                        offerService.claim(getInstituteId(request), offerId, req)));
    }
    @GetMapping("/claims")
    @Operation(summary = "Own institute's reward claims (institute-scoped)")
    public ResponseEntity<ApiResponse<List<OfferClaimResponse>>> claims(HttpServletRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Claims retrieved",
                offerService.listInstituteClaims(getInstituteId(request))));
    }
    private Long getInstituteId(HttpServletRequest request) {
        Object attr = request.getAttribute("authenticatedInstituteId");
        if (attr == null) throw new IllegalStateException("Institute context not found in token.");
        return (Long) attr;
    }
}
