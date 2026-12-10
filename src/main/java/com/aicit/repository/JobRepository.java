package com.aicit.repository;

import com.aicit.entity.Job;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface JobRepository extends JpaRepository<Job, Long> {

    // ── Public portal queries ─────────────────────────────────

    /**
     * Public job search — published only, with optional filters.
     * Deadline null OR >= today are both included (no deadline = no expiry).
     */
    @Query(value = """
        SELECT j.* FROM jobs j
        LEFT JOIN job_categories c ON j.category_id = c.id
        WHERE j.status = 'PUBLISHED'
          AND (:today IS NULL OR j.application_deadline IS NULL OR j.application_deadline >= :today)
          AND (:search  IS NULL OR LOWER(j.title) LIKE LOWER('%' || :search || '%')
                                OR LOWER(j.company_name) LIKE LOWER('%' || :search || '%')
                                OR LOWER(COALESCE(j.skills_required,'')) LIKE LOWER('%' || :search || '%'))
          AND (:jobType IS NULL OR j.job_type = :jobType)
          AND (:categoryId IS NULL OR j.category_id = :categoryId)
          AND (:state IS NULL OR LOWER(j.location_state) LIKE LOWER('%' || :state || '%'))
          AND (:city  IS NULL OR LOWER(j.location_city)  LIKE LOWER('%' || :city  || '%'))
          AND (:wfh   IS NULL OR j.is_work_from_home = :wfh)
          AND (:expLevel IS NULL OR j.experience_level = :expLevel)
          AND (:qualification IS NULL OR LOWER(COALESCE(j.qualification,'')) LIKE LOWER('%' || :qualification || '%'))
          AND (:skills IS NULL OR LOWER(COALESCE(j.skills_required,'')) LIKE LOWER('%' || :skills || '%'))
        ORDER BY j.is_featured DESC, j.published_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM jobs j
        WHERE j.status = 'PUBLISHED'
          AND (:today IS NULL OR j.application_deadline IS NULL OR j.application_deadline >= :today)
          AND (:search  IS NULL OR LOWER(j.title) LIKE LOWER('%' || :search || '%')
                                OR LOWER(j.company_name) LIKE LOWER('%' || :search || '%')
                                OR LOWER(COALESCE(j.skills_required,'')) LIKE LOWER('%' || :search || '%'))
          AND (:jobType IS NULL OR j.job_type = :jobType)
          AND (:categoryId IS NULL OR j.category_id = :categoryId)
          AND (:state IS NULL OR LOWER(j.location_state) LIKE LOWER('%' || :state || '%'))
          AND (:city  IS NULL OR LOWER(j.location_city)  LIKE LOWER('%' || :city  || '%'))
          AND (:wfh   IS NULL OR j.is_work_from_home = :wfh)
          AND (:expLevel IS NULL OR j.experience_level = :expLevel)
          AND (:qualification IS NULL OR LOWER(COALESCE(j.qualification,'')) LIKE LOWER('%' || :qualification || '%'))
          AND (:skills IS NULL OR LOWER(COALESCE(j.skills_required,'')) LIKE LOWER('%' || :skills || '%'))
        """,
        nativeQuery = true)
    Page<Job> publicSearch(
            @Param("search")        String  search,
            @Param("jobType")       String  jobType,
            @Param("categoryId")    Long    categoryId,
            @Param("state")         String  state,
            @Param("city")          String  city,
            @Param("wfh")           Boolean wfh,
            @Param("expLevel")      String  expLevel,
            @Param("today")         LocalDate today,
            @Param("qualification") String  qualification,
            @Param("skills")        String  skills,
            Pageable pageable);

    /** Featured published jobs (for home page / hero section). */
    @Query("SELECT j FROM Job j LEFT JOIN FETCH j.category c WHERE j.status = 'PUBLISHED' AND j.isFeatured = true AND (j.applicationDeadline IS NULL OR j.applicationDeadline >= :today) ORDER BY j.publishedAt DESC")
    List<Job> findFeaturedPublished(@Param("today") LocalDate today);

    /** Latest published jobs (for home page listing). */
    @Query("SELECT j FROM Job j LEFT JOIN FETCH j.category c WHERE j.status = 'PUBLISHED' AND (j.applicationDeadline IS NULL OR j.applicationDeadline >= :today) ORDER BY j.publishedAt DESC")
    List<Job> findLatestPublished(@Param("today") LocalDate today, Pageable pageable);

    /** Fetch single job with category for public detail view. */
    @Query("SELECT j FROM Job j LEFT JOIN FETCH j.category c WHERE j.id = :id")
    Optional<Job> findByIdFetched(@Param("id") Long id);

    // ── Admin queries ─────────────────────────────────────────

    @Query(value = """
        SELECT j.* FROM jobs j
        LEFT JOIN job_categories c ON j.category_id = c.id
        WHERE (:status IS NULL OR j.status = :status)
          AND (:search IS NULL
               OR LOWER(j.title) LIKE LOWER('%' || :search || '%')
               OR LOWER(j.company_name) LIKE LOWER('%' || :search || '%'))
          AND (:categoryId IS NULL OR j.category_id = :categoryId)
        ORDER BY j.created_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM jobs j
        WHERE (:status IS NULL OR j.status = :status)
          AND (:search IS NULL
               OR LOWER(j.title) LIKE LOWER('%' || :search || '%')
               OR LOWER(j.company_name) LIKE LOWER('%' || :search || '%'))
          AND (:categoryId IS NULL OR j.category_id = :categoryId)
        """,
        nativeQuery = true)
    Page<Job> adminSearch(
            @Param("status")     String status,
            @Param("search")     String search,
            @Param("categoryId") Long   categoryId,
            Pageable pageable);

    // ── Stats ─────────────────────────────────────────────────

    long countByStatus(Job.Status status);

    @Query("SELECT COUNT(j) FROM Job j WHERE j.status = 'PUBLISHED' AND (j.applicationDeadline IS NULL OR j.applicationDeadline >= :today)")
    long countActivePublished(@Param("today") LocalDate today);

    // ── View count increment (native for atomicity) ───────────
    @Modifying
    @Query(value = "UPDATE jobs SET view_count = view_count + 1 WHERE id = :id", nativeQuery = true)
    void incrementViewCount(@Param("id") Long id);

    @Modifying
    @Query(value = "UPDATE jobs SET application_count = application_count + 1 WHERE id = :id", nativeQuery = true)
    void incrementApplicationCount(@Param("id") Long id);
}
