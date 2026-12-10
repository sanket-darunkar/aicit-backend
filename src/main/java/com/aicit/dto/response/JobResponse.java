package com.aicit.dto.response;

import com.aicit.entity.Job;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter @Builder
public class JobResponse {

    private Long   id;
    private String title;
    private String companyName;

    // Category
    private Long   categoryId;
    private String categoryName;
    private String categorySlug;

    private String  jobType;
    private String  jobTypeLabel;
    private String  locationCity;
    private String  locationState;
    private boolean workFromHome;

    private BigDecimal salaryMin;
    private BigDecimal salaryMax;
    private String     salaryDisplay;

    private String qualification;
    private String experienceLevel;
    private String experienceLevelLabel;
    private String skillsRequired;
    private String description;
    private String responsibilities;
    private String benefits;

    private LocalDate applicationDeadline;
    private boolean   deadlineExpired;
    private Integer   vacancies;

    private String contactEmail;
    private String externalApplyUrl;

    private String  status;
    private boolean featured;
    private int     viewCount;
    private int     applicationCount;

    private LocalDateTime publishedAt;
    private LocalDateTime closedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** True when status=PUBLISHED and deadline not past */
    private boolean acceptingApplications;

    public static JobResponse from(Job j) {
        boolean deadlineExpired = j.getApplicationDeadline() != null
                && j.getApplicationDeadline().isBefore(LocalDate.now());
        return JobResponse.builder()
                .id(j.getId())
                .title(j.getTitle())
                .companyName(j.getCompanyName())
                .categoryId(j.getCategory() != null ? j.getCategory().getId() : null)
                .categoryName(j.getCategory() != null ? j.getCategory().getName() : null)
                .categorySlug(j.getCategory() != null ? j.getCategory().getSlug() : null)
                .jobType(j.getJobType().name())
                .jobTypeLabel(jobTypeLabel(j.getJobType()))
                .locationCity(j.getLocationCity())
                .locationState(j.getLocationState())
                .workFromHome(j.isWorkFromHome())
                .salaryMin(j.getSalaryMin())
                .salaryMax(j.getSalaryMax())
                .salaryDisplay(j.getSalaryDisplay())
                .qualification(j.getQualification())
                .experienceLevel(j.getExperienceLevel().name())
                .experienceLevelLabel(expLabel(j.getExperienceLevel()))
                .skillsRequired(j.getSkillsRequired())
                .description(j.getDescription())
                .responsibilities(j.getResponsibilities())
                .benefits(j.getBenefits())
                .applicationDeadline(j.getApplicationDeadline())
                .deadlineExpired(deadlineExpired)
                .vacancies(j.getVacancies())
                .contactEmail(j.getContactEmail())
                .externalApplyUrl(j.getExternalApplyUrl())
                .status(j.getStatus().name())
                .featured(j.isFeatured())
                .viewCount(j.getViewCount())
                .applicationCount(j.getApplicationCount())
                .publishedAt(j.getPublishedAt())
                .closedAt(j.getClosedAt())
                .createdAt(j.getCreatedAt())
                .updatedAt(j.getUpdatedAt())
                .acceptingApplications(j.isAcceptingApplications())
                .build();
    }

    private static String jobTypeLabel(Job.JobType t) {
        return switch (t) {
            case FULL_TIME        -> "Full-Time";
            case PART_TIME        -> "Part-Time";
            case INTERNSHIP       -> "Internship";
            case FREELANCE        -> "Freelance";
            case CONTRACT         -> "Contract";
            case WORK_FROM_HOME   -> "Work From Home";
        };
    }

    private static String expLabel(Job.ExperienceLevel e) {
        return switch (e) {
            case FRESHER       -> "Fresher";
            case ZERO_TO_ONE   -> "0–1 Year";
            case ONE_TO_THREE  -> "1–3 Years";
            case THREE_TO_FIVE -> "3–5 Years";
            case FIVE_PLUS     -> "5+ Years";
        };
    }
}
