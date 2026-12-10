package com.aicit.repository;

import com.aicit.entity.Certificate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CertificateRepository extends JpaRepository<Certificate, Long> {
    Optional<Certificate> findByCertificateNumber(String number);

    /** Eagerly fetches all associations needed for public verification — avoids LazyInitializationException. */
    @Query("SELECT c FROM Certificate c " +
           "JOIN FETCH c.student " +
           "JOIN FETCH c.course " +
           "JOIN FETCH c.institute " +
           "WHERE c.certificateNumber = :number")
    Optional<Certificate> findByCertificateNumberFetched(@Param("number") String number);
    Optional<Certificate> findByIdAndInstituteId(Long id, Long instituteId);
    long countByInstituteId(Long instituteId);
    long countByInstituteIdAndStatus(Long instituteId, Certificate.Status status);
    long countByStatus(Certificate.Status status);
    // ── Offers & Rewards eligibility (server-side, data-fenced) ──
    /**
     * Eligible certificates for an institute inside a time window:
     * paid and approved/issued. One COUNT scan on the (institute_id,
     * created_at) index — used for monthly/annual reward metrics.
     */
    long countByInstituteIdAndPaymentStatusAndStatusInAndCreatedAtBetween(
            Long instituteId,
            com.aicit.entity.PaymentStatus paymentStatus,
            java.util.List<Certificate.Status> statuses,
            java.time.LocalDateTime start,
            java.time.LocalDateTime end);

    // ── Dashboard status breakdowns (single GROUP BY instead of N count queries) ──
    /** Certificates per status, platform-wide. Returns [status, count] rows. */
    @Query("SELECT c.status, COUNT(c) FROM Certificate c GROUP BY c.status")
    List<Object[]> countGroupByStatus();

    /** Certificates per status for one institute. Returns [status, count] rows. */
    @Query("SELECT c.status, COUNT(c) FROM Certificate c WHERE c.institute.id = :instituteId GROUP BY c.status")
    List<Object[]> countByInstituteGroupByStatus(@Param("instituteId") Long instituteId);

    // Duplicate check — active certs for same student + course
    @Query("SELECT c FROM Certificate c WHERE c.student.id = :studentId AND c.course.id = :courseId " +
           "AND c.status NOT IN :excludedStatuses")
    List<Certificate> findActiveByStudentAndCourse(
            @Param("studentId")       Long studentId,
            @Param("courseId")        Long courseId,
            @Param("excludedStatuses") java.util.List<Certificate.Status> excludedStatuses);

    // All certificates belonging to a batch — blob-free version for list/response views
    @Query(value = """
        SELECT c.id, c.certificate_number, c.institute_id, c.student_id,
               c.enrollment_id, c.course_id, c.batch_id, c.amount, c.payment_status,
               c.marks, c.grade, c.issue_date,
               c.status, c.rejection_reason, c.reviewed_by, c.reviewed_at,
               CAST(NULL AS bytea) AS pdf_data, c.pdf_generated_at, c.revoked_at, c.revoke_reason,
               c.created_at, c.updated_at
        FROM certificates c WHERE c.batch_id = :batchId
        ORDER BY c.created_at ASC
        """, nativeQuery = true)
    List<Certificate> findByBatchIdNoPdf(@Param("batchId") Long batchId);

    /**
     * Batch certificates with student, course and institute pre-fetched in ONE
     * query — used by batch detail views and the offline preparation kit.
     * pdf_data is LAZY and never accessed on this path, so the blob is not read.
     */
    @Query("SELECT c FROM Certificate c " +
           "JOIN FETCH c.student " +
           "JOIN FETCH c.course " +
           "JOIN FETCH c.institute " +
           "WHERE c.batch.id = :batchId " +
           "ORDER BY c.createdAt ASC")
    List<Certificate> findByBatchIdFetched(@Param("batchId") Long batchId);

    // Full version (with pdf_data) used only by admin ZIP download
    List<Certificate> findByBatchId(Long batchId);

    // Count certs in a batch by status (used for batch GENERATED/COMPLETED transitions)
    long countByBatchId(Long batchId);
    long countByBatchIdAndStatus(Long batchId, Certificate.Status status);

    // Single-statement payment-status propagation to all certs in a batch (avoids N+1)
    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE Certificate c SET c.paymentStatus = :status WHERE c.batch.id = :batchId")
    int updatePaymentStatusByBatchId(@Param("batchId") Long batchId,
                                     @Param("status") com.aicit.entity.PaymentStatus status);

    /**
     * All certificates for an institute, newest first (no status filter).
     * Returns pdf_data as NULL — blob is never needed for list views.
     */
    @Query(value = """
        SELECT c.id, c.certificate_number, c.institute_id, c.student_id,
               c.enrollment_id, c.course_id, c.batch_id, c.amount, c.payment_status,
               c.marks, c.grade, c.issue_date,
               c.status, c.rejection_reason, c.reviewed_by, c.reviewed_at,
               CAST(NULL AS bytea) AS pdf_data, c.pdf_generated_at, c.revoked_at, c.revoke_reason,
               c.created_at, c.updated_at
        FROM certificates c
        WHERE c.institute_id = :instituteId
        ORDER BY c.created_at DESC
        """,
        countQuery = "SELECT COUNT(*) FROM certificates c WHERE c.institute_id = :instituteId",
        nativeQuery = true)
    Page<Certificate> findByInstituteId(
            @Param("instituteId") Long instituteId,
            Pageable pageable);

    /**
     * Institute certificates filtered by a specific status.
     * Returns pdf_data as NULL — blob is never needed for list views.
     */
    @Query(value = """
        SELECT c.id, c.certificate_number, c.institute_id, c.student_id,
               c.enrollment_id, c.course_id, c.batch_id, c.amount, c.payment_status,
               c.marks, c.grade, c.issue_date,
               c.status, c.rejection_reason, c.reviewed_by, c.reviewed_at,
               CAST(NULL AS bytea) AS pdf_data, c.pdf_generated_at, c.revoked_at, c.revoke_reason,
               c.created_at, c.updated_at
        FROM certificates c
        WHERE c.institute_id = :instituteId
          AND c.status = :status
        ORDER BY c.created_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM certificates c
        WHERE c.institute_id = :instituteId AND c.status = :status
        """,
        nativeQuery = true)
    Page<Certificate> findByInstituteIdFiltered(
            @Param("instituteId") Long instituteId,
            @Param("status") String status,
            Pageable pageable);

    @Query(value = """
        SELECT c.id, c.certificate_number, c.institute_id, c.student_id,
               c.enrollment_id, c.course_id, c.batch_id, c.amount, c.payment_status,
               c.marks, c.grade, c.issue_date,
               c.status, c.rejection_reason, c.reviewed_by, c.reviewed_at,
               CAST(NULL AS bytea) AS pdf_data, c.pdf_generated_at, c.revoked_at, c.revoke_reason,
               c.created_at, c.updated_at
        FROM certificates c
        JOIN students s ON s.id = c.student_id
        WHERE (CAST(:status AS text) IS NULL OR c.status = CAST(:status AS text))
          AND (CAST(:search AS text) IS NULL
               OR c.certificate_number LIKE '%' || CAST(:search AS text) || '%'
               OR LOWER(s.first_name) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.surname)    LIKE LOWER('%' || CAST(:search AS text) || '%'))
        ORDER BY c.created_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM certificates c
        JOIN students s ON s.id = c.student_id
        WHERE (CAST(:status AS text) IS NULL OR c.status = CAST(:status AS text))
          AND (CAST(:search AS text) IS NULL
               OR c.certificate_number LIKE '%' || CAST(:search AS text) || '%'
               OR LOWER(s.first_name) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.surname)    LIKE LOWER('%' || CAST(:search AS text) || '%'))
        """,
        nativeQuery = true)
    Page<Certificate> findAllFiltered(
            @Param("status") String status,
            @Param("search") String search,
            Pageable pageable);
}
