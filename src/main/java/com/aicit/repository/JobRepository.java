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
     *
     * All nullable params use CAST(:p AS type) instead of :p::type.
     * The PostgreSQL JDBC driver intercepts "::" as a parameter prefix
     * and produces "syntax error at or near ':'", so the PG cast shorthand
     * cannot be used in any Spring Data native query.
     */
    @Query(value = """
        SELECT j.* FROM jobs j
        LEFT JOIN job_categories c ON j.category_id = c.id
        WHERE j.status = 'PUBLISHED'
          AND (CAST(:today AS date) IS NULL
               OR j.application_deadline IS NULL
               OR j.application_deadline >= CAST(:today AS date))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(j.title)          LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(j.company_name)   LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(COALESCE(j.skills_required,'')) LIKE LOWER('%' || CAST(:search AS text) || '%'))
          AND (CAST(:jobType AS text) IS NULL
               OR j.job_type = CAST(:jobType AS text))
          AND (CAST(:categoryId AS bigint) IS NULL
               OR j.category_id = CAST(:categoryId AS bigint))
          AND (CAST(:state AS text) IS NULL
               OR LOWER(j.location_state) LIKE LOWER('%' || CAST(:state AS text) || '%'))
          AND (CAST(:city AS text) IS NULL
               OR LOWER(j.location_city)  LIKE LOWER('%' || CAST(:city AS text) || '%'))
          AND (CAST(:wfh AS boolean) IS NULL
               OR j.is_work_from_home = CAST(:wfh AS boolean))
          AND (CAST(:expLevel AS text) IS NULL
               OR j.experience_level = CAST(:expLevel AS text))
          AND (CAST(:qualification AS text) IS NULL
               OR LOWER(COALESCE(j.qualification,'')) LIKE LOWER('%' || CAST(:qualification AS text) || '%'))
          AND (CAST(:skills AS text) IS NULL
               OR LOWER(COALESCE(j.skills_required,'')) LIKE LOWER('%' || CAST(:skills AS text) || '%'))
        ORDER BY j.is_featured DESC, j.published_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM jobs j
        WHERE j.status = 'PUBLISHED'
          AND (CAST(:today AS date) IS NULL
               OR j.application_deadline IS NULL
               OR j.application_deadline >= CAST(:today AS date))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(j.title)          LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(j.company_name)   LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(COALESCE(j.skills_required,'')) LIKE LOWER('%' || CAST(:search AS text) || '%'))
          AND (CAST(:jobType AS text) IS NULL
               OR j.job_type = CAST(:jobType AS text))
          AND (CAST(:categoryId AS bigint) IS NULL
               OR j.category_id = CAST(:categoryId AS bigint))
          AND (CAST(:state AS text) IS NULL
               OR LOWER(j.location_state) LIKE LOWER('%' || CAST(:state AS text) || '%'))
          AND (CAST(:city AS text) IS NULL
               OR LOWER(j.location_city)  LIKE LOWER('%' || CAST(:city AS text) || '%'))
          AND (CAST(:wfh AS boolean) IS NULL
               OR j.is_work_from_home = CAST(:wfh AS boolean))
          AND (CAST(:expLevel AS text) IS NULL
               OR j.experience_level = CAST(:expLevel AS text))
          AND (CAST(:qualification AS text) IS NULL
               OR LOWER(COALESCE(j.qualification,'')) LIKE LOWER('%' || CAST(:qualification AS text) || '%'))
          AND (CAST(:skills AS text) IS NULL
               OR LOWER(COALESCE(j.skills_required,'')) LIKE LOWER('%' || CAST(:skills AS text) || '%'))
        """,
        nativeQuery = true)
    Page<Job> publicSearch(
            @Param("search")        String    search,
            @Param("jobType")       String    jobType,
            @Param("categoryId")    Long      categoryId,
            @Param("state")         String    state,
            @Param("city")          String    city,
            @Param("wfh")           Boolean   wfh,
            @Param("expLevel")      String    expLevel,
            @Param("today")         LocalDate today,
            @Param("qualification") String    qualification,
            @Param("skills")        String    skills,
            Pageable pageable);

    /** Featured published jobs. */
    @Query("""
        SELECT j FROM Job j LEFT JOIN FETCH j.category c
        WHERE j.status = 'PUBLISHED'
          AND j.isFeatured = true
          AND (j.applicationDeadline IS NULL OR j.applicationDeadline >= :today)
        ORDER BY j.publishedAt DESC
        """)
    List<Job> findFeaturedPublished(@Param("today") LocalDate today);

    /** Latest published jobs. */
    @Query("""
        SELECT j FROM Job j LEFT JOIN FETCH j.category c
        WHERE j.status = 'PUBLISHED'
          AND (j.applicationDeadline IS NULL OR j.applicationDeadline >= :today)
        ORDER BY j.publishedAt DESC
        """)
    List<Job> findLatestPublished(@Param("today") LocalDate today, Pageable pageable);

    /** Single job with category — public detail view. */
    @Query("SELECT j FROM Job j LEFT JOIN FETCH j.category c WHERE j.id = :id")
    Optional<Job> findByIdFetched(@Param("id") Long id);

    // ── Admin queries ─────────────────────────────────────────

    @Query(value = """
        SELECT j.* FROM jobs j
        LEFT JOIN job_categories c ON j.category_id = c.id
        WHERE (CAST(:status AS text) IS NULL
               OR j.status = CAST(:status AS text))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(j.title)        LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(j.company_name) LIKE LOWER('%' || CAST(:search AS text) || '%'))
          AND (CAST(:categoryId AS bigint) IS NULL
               OR j.category_id = CAST(:categoryId AS bigint))
        ORDER BY j.created_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM jobs j
        WHERE (CAST(:status AS text) IS NULL
               OR j.status = CAST(:status AS text))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(j.title)        LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(j.company_name) LIKE LOWER('%' || CAST(:search AS text) || '%'))
          AND (CAST(:categoryId AS bigint) IS NULL
               OR j.category_id = CAST(:categoryId AS bigint))
        """,
        nativeQuery = true)
    Page<Job> adminSearch(
            @Param("status")     String status,
            @Param("search")     String search,
            @Param("categoryId") Long   categoryId,
            Pageable pageable);

    // ── Stats ─────────────────────────────────────────────────

    long countByStatus(Job.Status status);

    @Query("""
        SELECT COUNT(j) FROM Job j
        WHERE j.status = 'PUBLISHED'
          AND (j.applicationDeadline IS NULL OR j.applicationDeadline >= :today)
        """)
    long countActivePublished(@Param("today") LocalDate today);

    /** Jobs per status — single GROUP BY instead of N count() calls. Returns [status, count]. */
    @Query("SELECT j.status, COUNT(j) FROM Job j GROUP BY j.status")
    List<Object[]> countGroupByStatus();

    /** Jobs per category — single GROUP BY. Returns [categoryId, categoryName, count]. */
    @Query(value = """
        SELECT j.category_id, c.name, COUNT(j.id)
        FROM jobs j
        JOIN job_categories c ON j.category_id = c.id
        GROUP BY j.category_id, c.name
        ORDER BY COUNT(j.id) DESC
        """, nativeQuery = true)
    List<Object[]> countByCategoryGrouped();

    // ── Atomic counters ───────────────────────────────────────

    @Modifying
    @Query(value = "UPDATE jobs SET view_count = view_count + 1 WHERE id = :id", nativeQuery = true)
    void incrementViewCount(@Param("id") Long id);

    @Modifying
    @Query(value = "UPDATE jobs SET application_count = application_count + 1 WHERE id = :id", nativeQuery = true)
    void incrementApplicationCount(@Param("id") Long id);
}
