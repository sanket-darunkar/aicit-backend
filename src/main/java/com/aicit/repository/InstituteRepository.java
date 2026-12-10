package com.aicit.repository;

import com.aicit.entity.Institute;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InstituteRepository extends JpaRepository<Institute, Long> {

    Optional<Institute> findByInstituteCode(String code);
    boolean existsByContactEmail(String email);
    boolean existsByInstituteCode(String code);
    long countByStatus(Institute.Status status);

    @Query("SELECT i.status, COUNT(i) FROM Institute i GROUP BY i.status")
    List<Object[]> countGroupByStatus();

    @Query(value = """
        SELECT COALESCE(MAX(CAST(SUBSTRING(institute_code FROM '[0-9]+$') AS INTEGER)), 0)
        FROM institutes
        WHERE institute_code ~ '^AICIT-INST-[0-9]+$'
        """, nativeQuery = true)
    int findMaxInstituteCodeSuffix();

    @Query(value = """
        SELECT * FROM institutes i
        WHERE (CAST(:status AS text) IS NULL
               OR i.status = CAST(:status AS text))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(i.name)          LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(i.contact_email) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(COALESCE(i.city,'')) LIKE LOWER('%' || CAST(:search AS text) || '%'))
        ORDER BY i.created_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM institutes i
        WHERE (CAST(:status AS text) IS NULL
               OR i.status = CAST(:status AS text))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(i.name)          LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(i.contact_email) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(COALESCE(i.city,'')) LIKE LOWER('%' || CAST(:search AS text) || '%'))
        """,
        nativeQuery = true)
    Page<Institute> findByFilters(
            @Param("status") String status,
            @Param("search") String search,
            Pageable pageable);
}
