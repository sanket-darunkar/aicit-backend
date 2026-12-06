package com.aicit.entity;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
/**
 * A dynamic reward/offer program — fully admin-defined, never hardcoded in code.
 *
 * <p>Eligibility is expressed as a {@link Metric} + threshold (+ optional
 * per-certificate discounted price for batch-volume offers), so future
 * referral / annual / partner programs only need new data rows, not code,
 * unless they need a new server-side metric.
 */
@Entity
@Table(name = "offers",
    indexes = {
        @Index(name = "idx_offer_code",   columnList = "code", unique = true),
        @Index(name = "idx_offer_status", columnList = "status"),
        @Index(name = "idx_offer_metric", columnList = "metric")
    })
@EntityListeners(AuditingEntityListener.class)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Offer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Stable slug, e.g. DIGITAL_GROWTH_2027 — used in seeds and deep links. */
    @Column(nullable = false, unique = true, length = 60)
    private String code;
    @Column(nullable = false, length = 200)
    private String title;
    @Column(length = 300)
    private String tagline;
    @Column(columnDefinition = "text")
    private String description;
    @Column(name = "terms_and_conditions", columnDefinition = "text")
    private String termsAndConditions;
    /** How eligibility is measured. CUSTOM = informational only (manual programs). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    @Builder.Default
    private Metric metric = Metric.BATCH_SIZE;
    /** Metric value the institute must reach (e.g. 200 certs in one batch). */
    @Column(nullable = false)
    private Integer threshold;
    /** Optional discounted per-certificate price for qualifying batches (e.g. ₹100). */
    @Column(name = "discount_unit_price", precision = 10, scale = 2)
    private BigDecimal discountUnitPrice;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    @Builder.Default
    private RewardType rewardType = RewardType.CUSTOM;
    @Column(name = "reward_title", length = 200)
    private String rewardTitle;
    @Column(name = "reward_description", columnDefinition = "text")
    private String rewardDescription;
    /** JSON array of tiers: [{"label":"STANDARD","value":"₹20,000","description":"…"}] */
    @Column(name = "tiers_json", columnDefinition = "text")
    private String tiersJson;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.DRAFT;
    /** Schedule — visible & claimable only within the window (inclusive). */
    @Column(name = "starts_on")
    private LocalDate startsOn;
    @Column(name = "ends_on")
    private LocalDate endsOn;
    // ── Banner image (served via /api/public/offers/{id}/banner) ──
    @Column(name = "banner_data", columnDefinition = "bytea")
    @Basic(fetch = FetchType.LAZY)
    private byte[] bannerData;
    @Column(name = "banner_mime_type", length = 60)
    private String bannerMimeType;
    @Column(name = "banner_updated_at")
    private LocalDateTime bannerUpdatedAt;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private AdminUser createdBy;
    /** Optimistic lock — prevents concurrent admin edits from losing updates. */
    @Version
    @Column(nullable = false)
    @Builder.Default
    private Long version = 0L;
    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
    public enum Metric {
        /** One paid batch with certificateCount >= threshold. */
        BATCH_SIZE,
        /** threshold eligible certificates inside one calendar month. */
        MONTHLY_CERTIFICATES,
        /** threshold eligible certificates inside one calendar year. */
        ANNUAL_CERTIFICATES,
        /** Future programs — informational, claims disabled until a metric exists. */
        REFERRALS, CUSTOM
    }
    public enum RewardType { FREE_WEBSITE, MEMENTO, RECOGNITION, CUSTOM }
    public enum Status { DRAFT, ACTIVE, PAUSED, ARCHIVED }
}
