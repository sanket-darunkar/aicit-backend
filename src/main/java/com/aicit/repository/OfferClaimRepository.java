package com.aicit.repository;
import com.aicit.entity.OfferClaim;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;
@Repository
public interface OfferClaimRepository extends JpaRepository<OfferClaim, Long> {
    // ── Institute-scoped (data fence: always filter by instituteId) ──
    Optional<OfferClaim> findByIdAndInstituteId(Long id, Long instituteId);
    /** All claims of one institute, newest first, with offer pre-fetched. */
    @Query("""
        SELECT c FROM OfferClaim c
        JOIN FETCH c.offer
        WHERE c.institute.id = :instituteId
        ORDER BY c.createdAt DESC
        """)
    List<OfferClaim> findByInstituteIdWithOffer(@Param("instituteId") Long instituteId);
    /** Duplicate-claim pre-check for the exact window. */
    Optional<OfferClaim> findByOfferIdAndInstituteIdAndPeriodKey(
            Long offerId, Long instituteId, String periodKey);
    /** All claims of an institute for one offer (any window). */
    List<OfferClaim> findByOfferIdAndInstituteId(Long offerId, Long instituteId);
    /** Total claims for one offer — guards threshold changes after claims exist. */
    long countByOfferId(Long offerId);
    /** [offerId, status, count] rows — one grouped query for the admin offer list. */
    @Query("SELECT c.offer.id, c.status, COUNT(c) FROM OfferClaim c "
         + "GROUP BY c.offer.id, c.status")
    List<Object[]> countGroupByOfferAndStatus();
    // ── Admin (global) ──────────────────────────────────────────
    @Query("""
        SELECT c FROM OfferClaim c
        JOIN FETCH c.offer
        JOIN FETCH c.institute
        LEFT JOIN FETCH c.batch
        WHERE (:status IS NULL OR c.status = :status)
        ORDER BY c.createdAt DESC
        """)
    Page<OfferClaim> findFiltered(@Param("status") OfferClaim.Status status, Pageable pageable);
    @Query("""
        SELECT c FROM OfferClaim c
        JOIN FETCH c.offer
        JOIN FETCH c.institute
        WHERE c.id = :id
        """)
    Optional<OfferClaim> findByIdFetched(@Param("id") Long id);
}
