package com.aicit.repository;

import com.aicit.entity.Student;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StudentRepository extends JpaRepository<Student, Long> {

    boolean existsByInstituteIdAndStudentId(Long instituteId, String studentId);

    Optional<Student> findByInstituteIdAndStudentId(Long instituteId, String studentId);

    Optional<Student> findByIdAndInstituteId(Long id, Long instituteId);

    long countByInstituteId(Long instituteId);

    @Query(value = """
        SELECT COALESCE(MAX(CAST(SUBSTRING(student_id FROM '[0-9]+$') AS INTEGER)), 0)
        FROM students
        WHERE institute_id = :instituteId
          AND student_id LIKE :prefixPattern
        """, nativeQuery = true)
    long findMaxStudentIdSuffix(
            @Param("instituteId")   Long   instituteId,
            @Param("prefixPattern") String prefixPattern);

    /** Institute-scoped search — photo_data returned as NULL (never needed in lists). */
    @Query(value = """
        SELECT s.id, s.aadhaar_number, s.address_line1, s.city, s.created_at,
               s.created_by, s.date_of_birth, s.district, s.first_name, s.gender,
               s.institute_id, s.middle_name, s.notes, s.own_mobile,
               CAST(NULL AS bytea) AS photo_data,
               s.photo_mime_type, s.pin_code, s.qualification, s.state, s.status,
               s.student_id, s.surname, s.updated_at
        FROM students s
        WHERE s.institute_id = :instituteId
          AND (CAST(:status AS text) IS NULL
               OR s.status = CAST(:status AS text))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(s.first_name) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.surname)    LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.student_id) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR s.own_mobile        LIKE '%' || CAST(:search AS text) || '%')
        ORDER BY s.created_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM students s
        WHERE s.institute_id = :instituteId
          AND (CAST(:status AS text) IS NULL
               OR s.status = CAST(:status AS text))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(s.first_name) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.surname)    LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.student_id) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR s.own_mobile        LIKE '%' || CAST(:search AS text) || '%')
        """,
        nativeQuery = true)
    Page<Student> findByInstituteIdFiltered(
            @Param("instituteId") Long   instituteId,
            @Param("search")      String search,
            @Param("status")      String status,
            Pageable pageable);

    /** Admin platform-wide search — photo_data returned as NULL. */
    @Query(value = """
        SELECT s.id, s.aadhaar_number, s.address_line1, s.city, s.created_at,
               s.created_by, s.date_of_birth, s.district, s.first_name, s.gender,
               s.institute_id, s.middle_name, s.notes, s.own_mobile,
               CAST(NULL AS bytea) AS photo_data,
               s.photo_mime_type, s.pin_code, s.qualification, s.state, s.status,
               s.student_id, s.surname, s.updated_at
        FROM students s
        WHERE (CAST(:instituteId AS bigint) IS NULL
               OR s.institute_id = CAST(:instituteId AS bigint))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(s.first_name) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.surname)    LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.student_id) LIKE LOWER('%' || CAST(:search AS text) || '%'))
        ORDER BY s.created_at DESC
        """,
        countQuery = """
        SELECT COUNT(*) FROM students s
        WHERE (CAST(:instituteId AS bigint) IS NULL
               OR s.institute_id = CAST(:instituteId AS bigint))
          AND (CAST(:search AS text) IS NULL
               OR LOWER(s.first_name) LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.surname)    LIKE LOWER('%' || CAST(:search AS text) || '%')
               OR LOWER(s.student_id) LIKE LOWER('%' || CAST(:search AS text) || '%'))
        """,
        nativeQuery = true)
    Page<Student> findAllFiltered(
            @Param("search")      String search,
            @Param("instituteId") Long   instituteId,
            Pageable pageable);
}
