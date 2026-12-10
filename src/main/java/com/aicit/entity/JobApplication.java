package com.aicit.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

@Entity
@Table(name = "job_applications",
    indexes = {
        @Index(name = "idx_app_job_id",      columnList = "job_id"),
        @Index(name = "idx_app_email",        columnList = "email"),
        @Index(name = "idx_app_status",       columnList = "status"),
        @Index(name = "idx_app_institute",    columnList = "institute_id"),
        @Index(name = "idx_app_reference",    columnList = "reference_number"),
        @Index(name = "idx_app_applied_at",   columnList = "applied_at"),
        @Index(name = "idx_app_inst_status",  columnList = "institute_id,status")
    })
@EntityListeners(AuditingEntityListener.class)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class JobApplication {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @Column(name = "reference_number", nullable = false, unique = true, length = 30)
    private String referenceNumber;

    // ── Applicant personal details ────────────────────────────
    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(nullable = false, length = 15)
    private String mobile;

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String state;

    @Column(length = 200)
    private String qualification;

    @Column(name = "computer_courses", columnDefinition = "text")
    private String computerCourses;

    @Column(columnDefinition = "text")
    private String skills;

    @Column(name = "experience_summary", columnDefinition = "text")
    private String experienceSummary;

    // ── Institute linkage ─────────────────────────────────────
    /** Linked AICIT-registered institute (nullable — may be non-registered) */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "institute_id")
    private Institute institute;

    /** Free-text institute name when not linked to a registered institute */
    @Column(name = "institute_name_text", length = 300)
    private String instituteNameText;

    @Column(name = "is_independent", nullable = false)
    @Builder.Default
    private boolean isIndependent = false;

    // ── Resume ────────────────────────────────────────────────
    @Column(name = "resume_filename", length = 300)
    private String resumeFilename;

    @Column(name = "resume_data", columnDefinition = "bytea")
    @Basic(fetch = FetchType.LAZY)
    private byte[] resumeData;

    @Column(name = "resume_mime_type", length = 100)
    private String resumeMimeType;

    @Column(name = "resume_uploaded_at")
    private LocalDateTime resumeUploadedAt;

    // ── Consent ───────────────────────────────────────────────
    @Column(name = "consent_given", nullable = false)
    @Builder.Default
    private boolean consentGiven = false;

    // ── Status tracking ───────────────────────────────────────
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    @Builder.Default
    private Status status = Status.APPLIED;

    @Column(name = "status_note", length = 1000)
    private String statusNote;

    // ── Email notification tracking ───────────────────────────
    @Column(name = "confirmation_sent", nullable = false)
    @Builder.Default
    private boolean confirmationSent = false;

    @Column(name = "last_notified_status", length = 30)
    private String lastNotifiedStatus;

    @Column(name = "last_notified_at")
    private LocalDateTime lastNotifiedAt;

    // ── Review info ───────────────────────────────────────────
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private AdminUser reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "applied_at", nullable = false)
    private LocalDateTime appliedAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public enum Status {
        APPLIED,
        UNDER_REVIEW,
        SHORTLISTED,
        INTERVIEW_SCHEDULED,
        SELECTED,
        NOT_SELECTED
    }

    /** Returns the display name of the institute: registered name, free-text, or Independent. */
    public String resolvedInstituteName() {
        if (isIndependent) return "Independent Applicant";
        if (institute != null) return institute.getName();
        if (instituteNameText != null && !instituteNameText.isBlank()) return instituteNameText;
        return "Not specified";
    }
}
