package com.aicit.service.impl;
import com.aicit.dto.request.OfferClaimRequest;
import com.aicit.dto.request.OfferRequest;
import com.aicit.dto.response.InstituteOfferView;
import com.aicit.dto.response.OfferClaimResponse;
import com.aicit.dto.response.OfferResponse;
import com.aicit.dto.response.PagedResponse;
import com.aicit.entity.AdminUser;
import com.aicit.entity.Certificate;
import com.aicit.entity.CertificateBatch;
import com.aicit.entity.Institute;
import com.aicit.entity.Offer;
import com.aicit.entity.OfferClaim;
import com.aicit.entity.PaymentStatus;
import com.aicit.exception.DataConflictException;
import com.aicit.exception.ResourceNotFoundException;
import com.aicit.repository.CertificateBatchRepository;
import com.aicit.repository.CertificateRepository;
import com.aicit.repository.InstituteRepository;
import com.aicit.repository.OfferClaimRepository;
import com.aicit.repository.OfferRepository;
import com.aicit.service.AuditLogService;
import com.aicit.service.OfferService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
@Service
@RequiredArgsConstructor
@Slf4j
public class OfferServiceImpl implements OfferService {
    /** Business timezone — calendar-month windows are IST. */
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final List<Certificate.Status> ELIGIBLE_CERT_STATUSES =
            List.of(Certificate.Status.APPROVED, Certificate.Status.ISSUED);
    private final OfferRepository          offerRepository;
    private final OfferClaimRepository     claimRepository;
    private final InstituteRepository      instituteRepository;
    private final CertificateRepository    certificateRepository;
    private final CertificateBatchRepository batchRepository;
    private final AuditLogService         auditLogService;
    private final ObjectMapper            objectMapper;
    // ══════════════════════════════════════════════════════════
    //  Admin — offer CRUD / scheduling / banner
    // ══════════════════════════════════════════════════════════
    @Override
    public PagedResponse<OfferResponse> listAll(String status, int page, int size) {
        if (status != null && !status.isBlank()) {
            try { Offer.Status.valueOf(status.toUpperCase()); }
            catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid offer status: " + status);
            }
        }
        Page<Offer> offers = offerRepository.findAllOffers(PageRequest.of(page, Math.min(size, 100)));
        // Claim counts per offer in ONE grouped query, attached for the admin list
        Map<Long, long[]> counts = claimCountByOffer();
        List<OfferResponse> content = offers.getContent().stream()
                .filter(o -> status == null || status.isBlank()
                        || o.getStatus().name().equalsIgnoreCase(status))
                .map(o -> toResponse(o, counts))
                .toList();
        return PagedResponse.<OfferResponse>builder()
                .content(content)
                .page(offers.getNumber()).size(offers.getSize())
                .totalElements(offers.getTotalElements())
                .totalPages(offers.getTotalPages())
                .last(offers.isLast())
                .build();
    }
    @Override
    @Transactional
    public OfferResponse create(OfferRequest req, AdminUser admin) {
        if (offerRepository.existsByCode(req.getCode())) {
            throw new DataConflictException("An offer with code " + req.getCode() + " already exists.");
        }
        validateSchedule(req.getStartsOn(), req.getEndsOn());
        Offer offer = Offer.builder()
                .code(req.getCode()).title(req.getTitle()).tagline(req.getTagline())
                .description(req.getDescription()).termsAndConditions(req.getTermsAndConditions())
                .metric(req.getMetric()).threshold(req.getThreshold())
                .discountUnitPrice(req.getDiscountUnitPrice())
                .rewardType(req.getRewardType())
                .rewardTitle(req.getRewardTitle()).rewardDescription(req.getRewardDescription())
                .tiersJson(sanitizeTiersJson(req.getTiersJson()))
                .status(req.getStatus())
                .startsOn(req.getStartsOn()).endsOn(req.getEndsOn())
                .createdBy(admin)
                .build();
        offer = offerRepository.save(offer);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "OFFER_CREATED", "OFFER", offer.getId(),
                "Offer " + offer.getCode() + " (" + offer.getTitle() + ") created", null);
        return toResponse(offer, null);
    }
    @Override
    @Transactional
    public OfferResponse update(Long id, OfferRequest req, AdminUser admin) {
        Offer offer = find(id);
        if (!offer.getCode().equals(req.getCode()) && offerRepository.existsByCode(req.getCode())) {
            throw new DataConflictException("An offer with code " + req.getCode() + " already exists.");
        }
        validateSchedule(req.getStartsOn(), req.getEndsOn());
        long claims = claimRepository.countByOfferId(offer.getId());
        if (claims > 0 && req.getThreshold() != null && !req.getThreshold().equals(offer.getThreshold())) {
            throw new DataConflictException(
                "Threshold cannot change after institutes have claimed this offer (" + claims + " claims exist).");
        }
        offer.setCode(req.getCode());
        offer.setTitle(req.getTitle());
        offer.setTagline(req.getTagline());
        offer.setDescription(req.getDescription());
        offer.setTermsAndConditions(req.getTermsAndConditions());
        offer.setMetric(req.getMetric());
        offer.setThreshold(req.getThreshold());
        offer.setDiscountUnitPrice(req.getDiscountUnitPrice());
        offer.setRewardType(req.getRewardType());
        offer.setRewardTitle(req.getRewardTitle());
        offer.setRewardDescription(req.getRewardDescription());
        offer.setTiersJson(sanitizeTiersJson(req.getTiersJson()));
        offer.setStatus(req.getStatus());
        offer.setStartsOn(req.getStartsOn());
        offer.setEndsOn(req.getEndsOn());
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "OFFER_UPDATED", "OFFER", offer.getId(),
                "Offer " + offer.getCode() + " updated", null);
        return toResponse(offer, null);
    }
    @Override
    @Transactional
    public OfferResponse setStatus(Long id, Offer.Status status, AdminUser admin) {
        Offer offer = find(id);
        offer.setStatus(status);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "OFFER_STATUS_CHANGED", "OFFER", offer.getId(),
                "Offer " + offer.getCode() + " status → " + status, null);
        return toResponse(offer, null);
    }
    @Override
    @Transactional
    public OfferResponse uploadBanner(Long id, MultipartFile banner, AdminUser admin) {
        Offer offer = find(id);
        if (banner == null || banner.isEmpty()) {
            throw new DataConflictException("No banner file received.");
        }
        String mime = banner.getContentType();
        if (mime == null || !mime.startsWith("image/")) {
            throw new DataConflictException("Banner must be an image (JPEG, PNG, WebP).");
        }
        try {
            offer.setBannerData(banner.getBytes());
            offer.setBannerMimeType(mime);
            offer.setBannerUpdatedAt(LocalDateTime.now(IST));
        } catch (IOException ex) {
            throw new DataConflictException("Could not read the uploaded banner.");
        }
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "OFFER_BANNER_UPLOADED", "OFFER", offer.getId(),
                "Banner updated for offer " + offer.getCode(), null);
        return toResponse(offer, null);
    }
    @Override
    @Transactional
    public OfferResponse deleteBanner(Long id, AdminUser admin) {
        Offer offer = find(id);
        offer.setBannerData(null);
        offer.setBannerMimeType(null);
        offer.setBannerUpdatedAt(null);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "OFFER_BANNER_DELETED", "OFFER", offer.getId(),
                "Banner removed for offer " + offer.getCode(), null);
        return toResponse(offer, null);
    }
    @Override
    public OfferResponse getById(Long id) {
        return toResponse(find(id), null);
    }
    @Override
    @Transactional(readOnly = true)
    public BannerData getBanner(Long offerId) {
        Offer offer = offerRepository.findById(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("Offer", offerId));
        if (offer.getBannerUpdatedAt() == null) return null;
        return new BannerData(offer.getBannerData(),
                offer.getBannerMimeType() != null ? offer.getBannerMimeType() : "image/jpeg");
    }
    // ══════════════════════════════════════════════════════════
    //  Institute — offers, eligibility, claims
    // ══════════════════════════════════════════════════════════
    @Override
    @Transactional(readOnly = true)
    public List<InstituteOfferView> listForInstitute(Long instituteId) {
        LocalDate today = LocalDate.now(IST);
        List<Offer> visible = offerRepository.findVisible(today);
        if (visible.isEmpty()) return List.of();
        // One query for ALL of this institute's claims, mapped by offer id
        Map<Long, List<OfferClaim>> claimsByOffer = claimRepository
                .findByInstituteIdWithOffer(instituteId).stream()
                .collect(Collectors.groupingBy(c -> c.getOffer().getId()));
        List<InstituteOfferView> views = new ArrayList<>(visible.size());
        for (Offer offer : visible) {
            Eligibility elig = evaluate(instituteId, offer, today);
            // An ACTIVE offer scheduled for a future date is visible as
            // "Coming Soon" but never eligible/claimable until its start date.
            // Visibility + claimability are computed live from the dates, so
            // the offer switches to claimable automatically on its start date.
            boolean upcoming = offer.getStartsOn() != null && offer.getStartsOn().isAfter(today);
            OfferClaim liveClaim = liveClaim(claimsByOffer.get(offer.getId()), elig, offer);
            views.add(InstituteOfferView.builder()
                    .offer(toResponse(offer, null))
                    .progress(elig.progress())
                    .eligible(elig.eligible() && !upcoming)
                    .upcoming(upcoming)
                    .periodKey(elig.periodKey())
                    .qualifyingBatchCode(elig.batchCode())
                    .eligibilityRule(eligibilityRuleText(offer))
                    .claim(liveClaim != null ? OfferClaimResponse.from(liveClaim) : null)
                    .build());
        }
        return views;
    }
    @Override
    @Transactional
    public OfferClaimResponse claim(Long instituteId, Long offerId, OfferClaimRequest req) {
        Institute institute = instituteRepository.findById(instituteId)
                .orElseThrow(() -> new ResourceNotFoundException("Institute", instituteId));
        Offer offer = offerRepository.findById(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("Offer", offerId));
        LocalDate today = LocalDate.now(IST);
        if (offer.getStatus() != Offer.Status.ACTIVE
                || (offer.getStartsOn() != null && offer.getStartsOn().isAfter(today))
                || (offer.getEndsOn() != null && offer.getEndsOn().isBefore(today))) {
            throw new DataConflictException(offer.getStartsOn() != null && offer.getStartsOn().isAfter(today)
                    ? "This offer launches on " + offer.getStartsOn() + " — claims open on the launch date."
                    : "This offer is not currently active.");
        }
        Eligibility elig = evaluate(instituteId, offer, today);
        if (!elig.claimable()) {
            throw new DataConflictException(
                    "This offer is informational and cannot be claimed yet.");
        }
        if (!elig.eligible()) {
            throw new DataConflictException("Institute does not meet the eligibility criteria yet"
                    + (elig.progress() != null
                       ? " (progress " + elig.progress() + " / " + offer.getThreshold() + ")"
                       : "") + ".");
        }
        // Duplicate prevention — batch offers are one-time per institute;
        // monthly/annual offers once per window (periodKey).
        if (offer.getMetric() == Offer.Metric.BATCH_SIZE) {
            if (!claimRepository.findByOfferIdAndInstituteId(offerId, instituteId).isEmpty()) {
                throw new DataConflictException(
                        "This reward has already been claimed for this offer.");
            }
        } else if (claimRepository.findByOfferIdAndInstituteIdAndPeriodKey(
                offerId, instituteId, elig.periodKey()).isPresent()) {
            throw new DataConflictException(
                    "This reward has already been claimed for the current period.");
        }
        // Tier validation
        List<Map<String, Object>> tiers = parseTiers(offer.getTiersJson());
        String tierLabel = req != null ? req.getTierLabel() : null;
        if (tiers != null && !tiers.isEmpty()) {
            boolean ok = tierLabel != null && tiers.stream()
                    .anyMatch(t -> tierLabel.equalsIgnoreCase(String.valueOf(t.get("label"))));
            if (!ok) {
                throw new DataConflictException("Select a valid reward tier: "
                        + tiers.stream().map(t -> String.valueOf(t.get("label"))).toList());
            }
        }
        OfferClaim claim = OfferClaim.builder()
                .offer(offer)
                .institute(institute)
                .batch(elig.batch())
                .periodKey(elig.periodKey())
                .tierLabel(tierLabel)
                .status(OfferClaim.Status.PENDING)
                .instituteNote(req != null ? req.getNote() : null)
                .build();
        claim = claimRepository.save(claim);
        log.info("Offer claim {} created: institute {} claimed offer {} (window {})",
                claim.getId(), instituteId, offer.getCode(), elig.periodKey());
        return OfferClaimResponse.from(claim);
    }
    @Override
    @Transactional(readOnly = true)
    public List<OfferClaimResponse> listInstituteClaims(Long instituteId) {
        return claimRepository.findByInstituteIdWithOffer(instituteId).stream()
                .map(OfferClaimResponse::from)
                .toList();
    }
    // ══════════════════════════════════════════════════════════
    //  Admin — claim review + fulfilment
    // ══════════════════════════════════════════════════════════
    @Override
    @Transactional(readOnly = true)
    public PagedResponse<OfferClaimResponse> listClaims(String status, int page, int size) {
        OfferClaim.Status filter = null;
        if (status != null && !status.isBlank()) {
            try { filter = OfferClaim.Status.valueOf(status.toUpperCase()); }
            catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid claim status: " + status);
            }
        }
        Page<OfferClaim> claims = claimRepository.findFiltered(
                filter, PageRequest.of(page, Math.min(size, 100)));
        return PagedResponse.<OfferClaimResponse>builder()
                .content(claims.getContent().stream().map(OfferClaimResponse::from).toList())
                .page(claims.getNumber()).size(claims.getSize())
                .totalElements(claims.getTotalElements())
                .totalPages(claims.getTotalPages())
                .last(claims.isLast())
                .build();
    }
    @Override
    @Transactional
    public OfferClaimResponse approveClaim(Long claimId, String note, AdminUser admin) {
        OfferClaim claim = reviewableClaim(claimId);
        if (claim.getStatus() != OfferClaim.Status.PENDING) {
            throw new DataConflictException("Only PENDING claims can be approved.");
        }
        claim.setStatus(OfferClaim.Status.APPROVED);
        claim.setReviewedBy(admin);
        claim.setReviewedAt(LocalDateTime.now(IST));
        claim.setReviewNote(note);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "OFFER_CLAIM_APPROVED", "OFFER_CLAIM", claim.getId(),
                "Claim for offer " + claim.getOffer().getCode() + " approved", null);
        return OfferClaimResponse.from(claim);
    }
    @Override
    @Transactional
    public OfferClaimResponse rejectClaim(Long claimId, String note, AdminUser admin) {
        OfferClaim claim = reviewableClaim(claimId);
        if (claim.getStatus() != OfferClaim.Status.PENDING) {
            throw new DataConflictException("Only PENDING claims can be rejected.");
        }
        if (note == null || note.isBlank()) {
            throw new DataConflictException("A rejection reason is required.");
        }
        claim.setStatus(OfferClaim.Status.REJECTED);
        claim.setReviewedBy(admin);
        claim.setReviewedAt(LocalDateTime.now(IST));
        claim.setReviewNote(note);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "OFFER_CLAIM_REJECTED", "OFFER_CLAIM", claim.getId(),
                "Claim for offer " + claim.getOffer().getCode() + " rejected: " + note, null);
        return OfferClaimResponse.from(claim);
    }
    @Override
    @Transactional
    public OfferClaimResponse fulfilClaim(Long claimId, String note, AdminUser admin) {
        OfferClaim claim = reviewableClaim(claimId);
        if (claim.getStatus() != OfferClaim.Status.APPROVED) {
            throw new DataConflictException("Only APPROVED claims can be marked fulfilled.");
        }
        claim.setStatus(OfferClaim.Status.FULFILLED);
        claim.setFulfilledAt(LocalDateTime.now(IST));
        claim.setFulfilmentNote(note);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "OFFER_CLAIM_FULFILLED", "OFFER_CLAIM", claim.getId(),
                "Reward fulfilled for offer " + claim.getOffer().getCode(), null);
        return OfferClaimResponse.from(claim);
    }
    // ══════════════════════════════════════════════════════════
    //  Batch pricing hook (used by BatchCertificateService)
    // ══════════════════════════════════════════════════════════
    @Override
    @Transactional(readOnly = true)
    public BigDecimal activeBatchPrice(int certificateCount) {
        if (certificateCount <= 0) return null;
        List<Offer> applicable = offerRepository.findApplicableBatchPriceOffers(
                certificateCount, LocalDate.now(IST));
        // Cheapest qualifying offer wins; never above the standard ₹250.
        return applicable.stream()
                .map(Offer::getDiscountUnitPrice)
                .filter(p -> p != null && p.compareTo(new BigDecimal("250")) < 0)
                .min(BigDecimal::compareTo)
                .orElse(null);
    }
    // ══════════════════════════════════════════════════════════
    //  Eligibility engine (server-side, data-fenced)
    // ══════════════════════════════════════════════════════════
    private record Eligibility(Integer progress, boolean eligible, String periodKey,
                               CertificateBatch batch, String batchCode, boolean claimable) {}
    private Eligibility evaluate(Long instituteId, Offer offer, LocalDate today) {
        switch (offer.getMetric()) {
            case BATCH_SIZE -> {
                // Single-batch metric: ONE paid batch of >=threshold certs,
                // created on/after the offer start date. When the offer
                // carries a discounted rate, the batch must also be priced
                // at that rate (the pricing hook applies it automatically).
                // Counts are never accumulated across batches/applications.
                java.time.LocalDateTime windowStart = offer.getStartsOn() != null
                        ? offer.getStartsOn().atStartOfDay()
                        : java.time.LocalDateTime.of(1970, 1, 1, 0, 0);
                boolean rateOffer = offer.getDiscountUnitPrice() != null;
                Integer maxPaid = (rateOffer
                        ? batchRepository.findMaxPaidBatchSizeAtRate(
                                instituteId, windowStart, offer.getDiscountUnitPrice())
                        : batchRepository.findMaxPaidBatchSizeSince(instituteId, windowStart))
                        .orElse(0);
                CertificateBatch qualifying = (rateOffer
                        ? batchRepository.findFirstByInstituteIdAndPaymentStatusAndCreatedAtGreaterThanEqualAndCertificateCountGreaterThanEqualAndUnitAmountOrderByCertificateCountDesc(
                                instituteId, PaymentStatus.PAID, windowStart,
                                offer.getThreshold(), offer.getDiscountUnitPrice())
                        : batchRepository.findFirstByInstituteIdAndPaymentStatusAndCreatedAtGreaterThanEqualAndCertificateCountGreaterThanEqualOrderByCertificateCountDesc(
                                instituteId, PaymentStatus.PAID, windowStart, offer.getThreshold()))
                        .orElse(null);
                return new Eligibility(maxPaid, qualifying != null,
                        qualifying != null ? String.valueOf(qualifying.getId()) : "pending-batch",
                        qualifying, qualifying != null ? qualifying.getBatchCode() : null, true);
            }
            case MONTHLY_CERTIFICATES -> {
                YearMonth ym = YearMonth.from(today);
                LocalDateTime start = ym.atDay(1).atStartOfDay();
                LocalDateTime end   = ym.plusMonths(1).atDay(1).atStartOfDay();
                long count = certificateRepository
                        .countByInstituteIdAndPaymentStatusAndStatusInAndCreatedAtBetween(
                                instituteId, PaymentStatus.PAID, ELIGIBLE_CERT_STATUSES,
                                start.minusNanos(1), end);
                return new Eligibility((int) count, count >= offer.getThreshold(),
                        ym.toString(), null, null, true);
            }
            case ANNUAL_CERTIFICATES -> {
                int year = today.getYear();
                LocalDateTime start = LocalDate.of(year, 1, 1).atStartOfDay();
                LocalDateTime end   = LocalDate.of(year + 1, 1, 1).atStartOfDay();
                long count = certificateRepository
                        .countByInstituteIdAndPaymentStatusAndStatusInAndCreatedAtBetween(
                                instituteId, PaymentStatus.PAID, ELIGIBLE_CERT_STATUSES,
                                start.minusNanos(1), end);
                return new Eligibility((int) count, count >= offer.getThreshold(),
                        String.valueOf(year), null, null, true);
            }
            default -> {
                // REFERRALS / CUSTOM — informational until a metric is implemented
                return new Eligibility(null, false, null, null, null, false);
            }
        }
    }
    /**
     * The claim the institute currently sees for this offer window.
     * Time-windowed metrics (monthly/annual) only match the current window;
     * the one-time batch metric also falls back to its single prior claim.
     */
    private OfferClaim liveClaim(List<OfferClaim> claims, Eligibility elig, Offer offer) {
        if (claims == null || claims.isEmpty() || elig.periodKey() == null) return null;
        for (OfferClaim c : claims) {
            if (elig.periodKey().equals(c.getPeriodKey())) return c;
        }
        // Only the one-time batch metric may show a prior claim as its live one.
        return offer.getMetric() == Offer.Metric.BATCH_SIZE ? claims.get(0) : null;
    }
    private String eligibilityRuleText(Offer o) {
        return switch (o.getMetric()) {
            case BATCH_SIZE -> "Place a single order of " + o.getThreshold() + " certificates "
                    + "at the offer rate of ₹" + (o.getDiscountUnitPrice() != null
                        ? o.getDiscountUnitPrice().toBigInteger() : 250)
                    + " per certificate and pay for the batch in full. Certificates are not "
                    + "combined across multiple applications or batches.";
            case MONTHLY_CERTIFICATES -> "Issue " + o.getThreshold()
                    + " eligible (paid) certificates within one calendar month.";
            case ANNUAL_CERTIFICATES -> "Issue " + o.getThreshold()
                    + " eligible (paid) certificates within one calendar year.";
            default -> "Eligibility for this program is managed by AICIT.";
        };
    }
    // ── Helpers ────────────────────────────────────────────────
    private Offer find(Long id) {
        return offerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Offer", id));
    }
    private OfferClaim reviewableClaim(Long id) {
        return claimRepository.findByIdFetched(id)
                .orElseThrow(() -> new ResourceNotFoundException("Offer claim", id));
    }
    private void validateSchedule(LocalDate startsOn, LocalDate endsOn) {
        if (startsOn != null && endsOn != null && endsOn.isBefore(startsOn)) {
            throw new DataConflictException("Offer end date cannot be before its start date.");
        }
    }
    private List<Map<String, Object>> parseTiers(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            List<Map<String, Object>> tiers = objectMapper.readValue(
                    json, new TypeReference<List<Map<String, Object>>>() {});
            return tiers == null || tiers.isEmpty() ? null : tiers;
        } catch (IOException ex) {
            log.warn("Invalid tiers JSON on offer: {}", ex.getMessage());
            return null;
        }
    }
    /** Normalizes/validates the admin-supplied tiers JSON before storing. */
    private String sanitizeTiersJson(String json) {
        if (json == null || json.isBlank()) return null;
        List<Map<String, Object>> tiers = parseTiers(json);
        if (tiers == null) {
            throw new DataConflictException(
                    "tiersJson must be a JSON array like "
                    + "[{\"label\":\"STANDARD\",\"value\":\"₹20,000\",\"description\":\"…\"}]");
        }
        for (Map<String, Object> t : tiers) {
            if (t.get("label") == null || String.valueOf(t.get("label")).isBlank()) {
                throw new DataConflictException("Every reward tier needs a label.");
            }
        }
        try {
            return objectMapper.writeValueAsString(tiers);
        } catch (IOException ex) {
            throw new DataConflictException("Could not serialize reward tiers.");
        }
    }
    private Map<Long, long[]> claimCountByOffer() {
        Map<Long, long[]> map = new HashMap<>();
        for (Object[] row : claimRepository.countGroupByOfferAndStatus()) {
            Long offerId = (Long) row[0];
            OfferClaim.Status status = (OfferClaim.Status) row[1];
            long total = (Long) row[2];
            long[] arr = map.computeIfAbsent(offerId, k -> new long[2]);
            arr[0] += total;
            if (status == OfferClaim.Status.PENDING) arr[1] = total;
        }
        return map;
    }
    private OfferResponse toResponse(Offer o, Map<Long, long[]> claimCounts) {
        OfferResponse base = OfferResponse.from(o, parseTiers(o.getTiersJson()));
        if (claimCounts == null) return base;
        long[] arr = claimCounts.getOrDefault(o.getId(), new long[2]);
        return base.toBuilder()
                .claimCount(arr[0])
                .pendingClaims(arr[1])
                .build();
    }
}
