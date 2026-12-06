package com.aicit.repository;
import com.aicit.entity.Offer;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
@Repository
public interface OfferRepository extends JpaRepository<Offer, Long> {
    Optional<Offer> findByCode(String code);
    boolean existsByCode(String code);
    /** Admin list — every offer, newest first (banner blob never selected here). */
    @Query("SELECT o FROM Offer o ORDER BY o.createdAt DESC")
    Page<Offer> findAllOffers(Pageable pageable);
    /**
     * Offers visible to institutes: ACTIVE, not yet ended. Future-dated
     * offers are INCLUDED so the portal can show "Coming Soon" cards with a
     * launch date/countdown; claimability is gated separately by the claim
     * flow. Running offers sort before upcoming ones.
     */
    @Query("""
        SELECT o FROM Offer o
        WHERE o.status = 'ACTIVE'
          AND (o.endsOn IS NULL OR o.endsOn >= :today)
        ORDER BY CASE WHEN o.startsOn IS NULL OR o.startsOn <= :today THEN 0 ELSE 1 END,
                 o.createdAt DESC
        """)
    List<Offer> findVisible(@Param("today") LocalDate today);
    /**
     * ACTIVE batch-volume offers that change batch pricing for a given
     * certificate count — scheduled window checked in SQL, threshold in SQL.
     * Used by the batch creation flow to resolve the ₹/certificate.
     */
    @Query("""
        SELECT o FROM Offer o
        WHERE o.status = 'ACTIVE'
          AND o.metric = 'BATCH_SIZE'
          AND o.discountUnitPrice IS NOT NULL
          AND o.threshold <= :certificateCount
          AND (o.startsOn IS NULL OR o.startsOn <= :today)
          AND (o.endsOn   IS NULL OR o.endsOn   >= :today)
        ORDER BY o.discountUnitPrice ASC
        """)
    List<Offer> findApplicableBatchPriceOffers(@Param("certificateCount") int certificateCount,
                                               @Param("today") LocalDate today);
}
