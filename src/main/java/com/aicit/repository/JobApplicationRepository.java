package com.aicit.repository;

import com.aicit.entity.JobApplication;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {

    // ── Duplicate prevention ──────────────────────────────────
    boolean existsByJobIdAndEmail(Long jobId, String email);

    Optional<JobApplication> findByReferenceNumber(String referenceNumber);

    // ── Full fetch ────────────────────────────────────────────
    @Query("SELECT a FROM JobApplication a LEFT JOIN FETCH a.job LEFT JOIN FETCH a.institute WHERE a.id = :id")
    Optional<JobApplication> findByIdFetched(@Param("id") Long id);

    @Query("SELECT a FROM JobApplication a LEFT JOIN FETCH a.job LEFT JOIN FETCH a.institute WHERE a.referenceNumber = :ref")
    Optional<JobApplication> findByReferenceNumberFetched(@Param("ref") String ref);

    // ── Admin search ──────────────────────────────────────────
    @Query(value = """
        SELECT a.* FROM job_applications a
        JOIN jobs j ON a.job_id = j.id
        WHERE (CAST(:jobId AS bigint) IS NULL
               OR a.job_id = CAST(:jobId AS bigint))
          AND (CAST(:status AS text) IS NULL
               OR a.status = CAST(:status AS text))
          AND (CAST(:instId AS bigint) IS NULL
               OR a.institute_id = CAST(:instId AS bigint))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(a.full_name)        LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(a.email)            LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(a.mobile)           LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(a.reference_number) LIKE LOWER('%' || CAST(:search AS text) || '%'))
        ORDER BY a.applied_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM job_applications a
        WHERE (CAST(:jobId AS bigint) IS NULL
               OR a.job_id = CAST(:jobId AS bigint))
          AND (CAST(:status AS text) IS NULL
               OR a.status = CAST(:status AS text))
          AND (CAST(:instId AS bigint) IS NULL
               OR a.institute_id = CAST(:instId AS bigint))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(a.full_name)        LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(a.email)            LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(a.mobile)           LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(a.reference_number) LIKE LOWER('%' || CAST(:search AS text) || '%'))
        """,
        nativeQuery = true)
    Page<JobApplication> adminSearch(
            @Param("jobId")  Long   jobId,
            @Param("status") String status,
            @Param("instId") Long   instId,
            @Param("search") String search,
            Pageable pageable);

    // ── Institute dashboard ───────────────────────────────────
    Page<JobApplication> findByInstituteIdOrderByAppliedAtDesc(Long instituteId, Pageable pageable);

    long countByInstituteId(Long instituteId);

    long countByInstituteIdAndStatus(Long instituteId, JobApplication.Status status);

    // ── Institute analytics grouped ───────────────────────────
    @Query("""
        SELECT a.status, COUNT(a) FROM JobApplication a
        WHERE a.institute.id = :instituteId
        GROUP BY a.status
        """)
    List<Object[]> countByStatusForInstitute(@Param("instituteId") Long instituteId);

    // ── Admin dashboard stats ─────────────────────────────────
    long countByStatus(JobApplication.Status status);

    /** Applications per status — single GROUP BY. Returns [status, count]. */
    @Query("SELECT a.status, COUNT(a) FROM JobApplication a GROUP BY a.status")
    List<Object[]> countGroupByStatus();

    @Query("SELECT COUNT(a) FROM JobApplication a WHERE a.job.id = :jobId")
    long countByJobId(@Param("jobId") Long jobId);

    // ── Institute-wise breakdown (admin analytics) ────────────
    @Query(value = """
        SELECT
            COALESCE(i.name, a.institute_name_text, 'Independent / Unregistered') AS institute_name,
            a.institute_id,
            COUNT(*)                                     AS total,
            SUM(CASE WHEN a.status = 'SHORTLISTED'         THEN 1 ELSE 0 END) AS shortlisted,
            SUM(CASE WHEN a.status = 'SELECTED'            THEN 1 ELSE 0 END) AS selected,
            SUM(CASE WHEN a.status = 'INTERVIEW_SCHEDULED' THEN 1 ELSE 0 END) AS interview_scheduled
        FROM job_applications a
        LEFT JOIN institutes i ON a.institute_id = i.id
        WHERE (CAST(:jobId AS bigint) IS NULL
               OR a.job_id = CAST(:jobId AS bigint))
        GROUP BY i.name, a.institute_id, a.institute_name_text
        ORDER BY total DESC
        """,
        nativeQuery = true)
    List<Object[]> instituteWiseAnalytics(@Param("jobId") Long jobId);

    // ── Notification tracking ─────────────────────────────────
    @Query("""
        SELECT a FROM JobApplication a
        WHERE a.status = :status
          AND (a.lastNotifiedStatus IS NULL OR a.lastNotifiedStatus <> :statusStr)
        """)
    List<JobApplication> findUnnotifiedForStatus(
            @Param("status")    JobApplication.Status status,
            @Param("statusStr") String statusStr);

    // ── Export ────────────────────────────────────────────────
    @Query("SELECT a FROM JobApplication a LEFT JOIN FETCH a.institute WHERE a.job.id = :jobId ORDER BY a.appliedAt DESC")
    List<JobApplication> findAllByJobIdForExport(@Param("jobId") Long jobId);
}
