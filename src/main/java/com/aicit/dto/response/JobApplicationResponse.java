package com.aicit.dto.response;

import com.aicit.entity.JobApplication;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter @Builder
public class JobApplicationResponse {

    private Long   id;
    private String referenceNumber;

    // Job details (safe subset for public confirmation)
    private Long   jobId;
    private String jobTitle;
    private String companyName;

    // Applicant details
    private String fullName;
    private String email;
    private String mobile;
    private String city;
    private String state;
    private String qualification;
    private String computerCourses;
    private String skills;
    private String experienceSummary;

    // Institute linkage
    private Long   instituteId;
    private String instituteName;
    private boolean independent;

    // Resume
    private boolean resumeAttached;
    private String  resumeFilename;

    // Status
    private String  status;
    private String  statusLabel;
    private String  statusNote;

    // Notification
    private boolean confirmationSent;
    private String  lastNotifiedStatus;
    private LocalDateTime lastNotifiedAt;

    // Timestamps
    private LocalDateTime appliedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static JobApplicationResponse from(JobApplication a) {
        return JobApplicationResponse.builder()
                .id(a.getId())
                .referenceNumber(a.getReferenceNumber())
                .jobId(a.getJob() != null ? a.getJob().getId() : null)
                .jobTitle(a.getJob() != null ? a.getJob().getTitle() : null)
                .companyName(a.getJob() != null ? a.getJob().getCompanyName() : null)
                .fullName(a.getFullName())
                .email(a.getEmail())
                .mobile(a.getMobile())
                .city(a.getCity())
                .state(a.getState())
                .qualification(a.getQualification())
                .computerCourses(a.getComputerCourses())
                .skills(a.getSkills())
                .experienceSummary(a.getExperienceSummary())
                .instituteId(a.getInstitute() != null ? a.getInstitute().getId() : null)
                .instituteName(a.resolvedInstituteName())
                .independent(a.isIndependent())
                .resumeAttached(a.getResumeData() != null && a.getResumeData().length > 0)
                .resumeFilename(a.getResumeFilename())
                .status(a.getStatus().name())
                .statusLabel(statusLabel(a.getStatus()))
                .statusNote(a.getStatusNote())
                .confirmationSent(a.isConfirmationSent())
                .lastNotifiedStatus(a.getLastNotifiedStatus())
                .lastNotifiedAt(a.getLastNotifiedAt())
                .appliedAt(a.getAppliedAt())
                .createdAt(a.getCreatedAt())
                .updatedAt(a.getUpdatedAt())
                .build();
    }

    /** Public-safe view — omits mobile and resume details for non-admin access. */
    public static JobApplicationResponse publicConfirmation(JobApplication a) {
        return JobApplicationResponse.builder()
                .id(a.getId())
                .referenceNumber(a.getReferenceNumber())
                .jobId(a.getJob() != null ? a.getJob().getId() : null)
                .jobTitle(a.getJob() != null ? a.getJob().getTitle() : null)
                .companyName(a.getJob() != null ? a.getJob().getCompanyName() : null)
                .fullName(a.getFullName())
                .email(a.getEmail())
                .status(a.getStatus().name())
                .statusLabel(statusLabel(a.getStatus()))
                .confirmationSent(a.isConfirmationSent())
                .appliedAt(a.getAppliedAt())
                .build();
    }

    private static String statusLabel(JobApplication.Status s) {
        return switch (s) {
            case APPLIED             -> "Applied";
            case UNDER_REVIEW        -> "Under Review";
            case SHORTLISTED         -> "Shortlisted";
            case INTERVIEW_SCHEDULED -> "Interview Scheduled";
            case SELECTED            -> "Selected";
            case NOT_SELECTED        -> "Not Selected";
        };
    }
}
