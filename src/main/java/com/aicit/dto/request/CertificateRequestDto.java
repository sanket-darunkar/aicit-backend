package com.aicit.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.time.LocalDate;

@Getter @NoArgsConstructor
public class CertificateRequestDto {
    @NotNull
    private Long studentId;
    @NotNull
    private Long courseId;
    private String marks;
    private String grade;
    /**
     * Requested issue date supplied by the institute at application time.
     * When null the field is left unset on the record — the admin fills it
     * at approval (LocalDate.now() was the old behaviour; we now defer to
     * the institute's input so the physical certificate date matches).
     */
    private LocalDate issueDate;
    /**
     * Per-certificate fee (₹) supplied by the institute.
     * When null, the server falls back to the configured UNIT_AMOUNT (₹250).
     * Must be positive if present.
     */
    private BigDecimal amount;
}
