package com.aicit.entity;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import java.time.LocalDateTime;
/**
 * An institute's claim of a reward it became eligible for.
 *
 * <p>Duplicate prevention: one claim per (offer, institute, periodKey).
 * periodKey is the batch id for batch offers, "YYYY-MM" for monthly offers,
 * "YYYY" for annual ones.
 */
@Entity
@Table(name = "offer_claims",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_offer_claim_once",
        columnNames = { "offer_id", "institute_id", "period_key" }),
    indexes = {
        @Index(name = "idx_claim_institute", columnList = "institute_id"),
        @Index(name = "idx_claim_status",    columnList = "status"),
        @Index(name = "idx_claim_offer",      columnList = "offer_id")
    })
@EntityListeners(AuditingEntityListener.class)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OfferClaim {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "offer_id", nullable = false)
    private Offer offer;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institute_id", nullable = false)
    private Institute institute;
    /** Qualifying batch, for BATCH_SIZE offers. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id")
    private CertificateBatch batch;
    /** Uniqueness window — batch id string / "YYYY-MM" / "YYYY". */
    @Column(name = "period_key", nullable = false, length = 20)
    private String periodKey;
    /** Chosen tier label (e.g. STANDARD / PREMIUM), when the offer has tiers. */
    @Column(name = "tier_label", length = 60)
    private String tierLabel;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.PENDING;
    @Column(name = "institute_note", length = 1000)
    private String instituteNote;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private AdminUser reviewedBy;
    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;
    @Column(name = "review_note", length = 1000)
    private String reviewNote;
    @Column(name = "fulfilled_at")
    private LocalDateTime fulfilledAt;
    @Column(name = "fulfilment_note", length = 1000)
    private String fulfilmentNote;
    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
    public enum Status { PENDING, APPROVED, REJECTED, FULFILLED }
}
