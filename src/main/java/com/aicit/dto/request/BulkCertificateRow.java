package com.aicit.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One parsed row from a bulk certificate entry (table UI or CSV upload).
 * References an EXISTING student by the institute's own student code.
 */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BulkCertificateRow {
    /** Institute's own student code (students.student_id), NOT the DB PK */
    private String studentId;
    /** Course code (courses.code) OR exact course name — resolved server-side */
    private String course;
    /** Alias kept for CSV parity (optional; {@code course} wins when both set) */
    private String courseCode;
    private String marks;
    private String grade;
    /**
     * Requested issue date for this certificate (optional).
     * When null the field is left unset; the admin populates it at approval.
     */
    private LocalDate issueDate;
    /**
     * Per-certificate fee (₹) for this row (optional).
     * When null, the server falls back to the configured UNIT_AMOUNT (₹250).
     * Must be positive if present.
     */
    private BigDecimal amount;
}
