package com.aicit.dto.response;

import com.aicit.entity.Certificate;
import com.aicit.service.PdfGeneratorService;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter @Builder
public class CertificateResponse {
    /**
     * Shown with institute-portal certificate records so portal users always
     * see how delivery works under the offline model.
     */
    public static final String PHYSICAL_DELIVERY_NOTE =
            "Your certificate application has been successfully recorded. "
          + "The physical certificate will be issued by AICIT. "
          + "This certificate can be verified online using the certificate number.";

    private Long          id;
    private String        certificateNumber;
    private Long          instituteId;
    private String        instituteName;
    /** Institute (centre) code, e.g. AICIT-INST-0001 */
    private String        instituteCode;
    private Long          studentId;
    private String        studentName;
    /** Institute's own student code (students.student_id) */
    private String        studentCode;
    private String        studentMobile;
    private LocalDate     studentDob;
    /** True when the linked student record has a passport photo on file. */
    private boolean       hasPhoto;
    private String        courseName;
    private String        certificateType;  // "AICIT" | "TYPING" — derived from course name
    private String        marks;
    private String        grade;
    private LocalDate     issueDate;
    private String        status;
    private String        rejectionReason;
    private LocalDateTime reviewedAt;
    // Payment / batch
    private java.math.BigDecimal amount;
    private String        paymentStatus;
    private Long          batchId;
    private String        batchCode;
    private boolean       hasPdf;
    private LocalDateTime pdfGeneratedAt;
    /** Static note explaining the offline (physical) certificate delivery model. */
    private String        deliveryNote;
    private LocalDateTime revokedAt;
    private String        revokeReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static CertificateResponse from(Certificate c) {
        return CertificateResponse.builder()
                .id(c.getId())
                .certificateNumber(c.getCertificateNumber())
                .instituteId(c.getInstitute().getId())
                .instituteName(c.getInstitute().getName())
                .instituteCode(c.getInstitute().getInstituteCode())
                .studentId(c.getStudent().getId())
                .studentName(c.getStudent().getFirstName() + " " + c.getStudent().getSurname())
                .studentCode(c.getStudent().getStudentId())
                .studentMobile(c.getStudent().getOwnMobile())
                .studentDob(c.getStudent().getDateOfBirth())
                // photoMimeType is a plain column, so availability is known
                // without touching the lazy photo blob.
                .hasPhoto(c.getStudent().getPhotoMimeType() != null)
                .courseName(c.getCourse().getName())
                .certificateType(PdfGeneratorService.isTypingCourse(c.getCourse().getName()) ? "TYPING" : "AICIT")
                .marks(c.getMarks())
                .grade(c.getGrade())
                .issueDate(c.getIssueDate())
                .status(c.getStatus().name())
                .rejectionReason(c.getRejectionReason())
                .reviewedAt(c.getReviewedAt())
                .amount(c.getAmount())
                .paymentStatus(c.getPaymentStatus() != null ? c.getPaymentStatus().name() : null)
                .batchId(c.getBatch() != null ? c.getBatch().getId() : null)
                .batchCode(c.getBatch() != null ? c.getBatch().getBatchCode() : null)
                // Derived from the timestamp so read paths never touch the
                // pdf_data blob (offline delivery model — most records have no PDF).
                .hasPdf(c.getPdfGeneratedAt() != null)
                .pdfGeneratedAt(c.getPdfGeneratedAt())
                .deliveryNote(PHYSICAL_DELIVERY_NOTE)
                .revokedAt(c.getRevokedAt())
                .revokeReason(c.getRevokeReason())
                .createdAt(c.getCreatedAt())
                .updatedAt(c.getUpdatedAt())
                .build();
    }

    /** Public verification — only safe fields */
    public static CertificateResponse publicView(Certificate c) {
        return CertificateResponse.builder()
                .certificateNumber(c.getCertificateNumber())
                .studentName(c.getStudent().getFirstName() + " " + c.getStudent().getSurname())
                .courseName(c.getCourse().getName())
                .instituteName(c.getInstitute().getName())
                .grade(c.getGrade())
                .issueDate(c.getIssueDate())
                .status(c.getStatus().name())
                .build();
    }
}
