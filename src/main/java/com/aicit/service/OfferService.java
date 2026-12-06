package com.aicit.service;
import com.aicit.dto.request.OfferClaimRequest;
import com.aicit.dto.request.OfferRequest;
import com.aicit.dto.response.InstituteOfferView;
import com.aicit.dto.response.OfferClaimResponse;
import com.aicit.dto.response.OfferResponse;
import com.aicit.dto.response.PagedResponse;
import com.aicit.entity.AdminUser;
import com.aicit.entity.Offer;
import org.springframework.web.multipart.MultipartFile;
import java.math.BigDecimal;
import java.util.List;
/**
 * Offers & Rewards — dynamic, admin-defined reward programs with
 * server-side eligibility evaluation over existing certificate/payment data.
 */
public interface OfferService {
    // ── Admin: offer management ────────────────────────────────
    PagedResponse<OfferResponse> listAll(String status, int page, int size);
    OfferResponse create(OfferRequest req, AdminUser admin);
    OfferResponse update(Long id, OfferRequest req, AdminUser admin);
    OfferResponse setStatus(Long id, Offer.Status status, AdminUser admin);
    OfferResponse uploadBanner(Long id, MultipartFile banner, AdminUser admin);
    OfferResponse deleteBanner(Long id, AdminUser admin);
    OfferResponse getById(Long id);
    /** Banner bytes + real stored MIME type (public marketing content). */
    BannerData getBanner(Long offerId);
    record BannerData(byte[] data, String mimeType) {}
    // ── Admin: claim review + fulfilment ───────────────────────
    PagedResponse<OfferClaimResponse> listClaims(String status, int page, int size);
    OfferClaimResponse approveClaim(Long claimId, String note, AdminUser admin);
    OfferClaimResponse rejectClaim(Long claimId, String note, AdminUser admin);
    OfferClaimResponse fulfilClaim(Long claimId, String note, AdminUser admin);
    // ── Institute: offers, eligibility, claims ────────────────
    List<InstituteOfferView> listForInstitute(Long instituteId);
    OfferClaimResponse claim(Long instituteId, Long offerId, OfferClaimRequest req);
    List<OfferClaimResponse> listInstituteClaims(Long instituteId);
    // ── Batch pricing hook ─────────────────────────────────────
    /**
     * Best ACTIVE batch-volume discount price for a batch of the given size,
     * or null when no scheduled offer applies (standard ₹250 stays).
     */
    BigDecimal activeBatchPrice(int certificateCount);
}
