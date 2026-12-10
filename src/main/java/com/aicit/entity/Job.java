package com.aicit.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "jobs",
    indexes = {
        @Index(name = "idx_jobs_status",    columnList = "status"),
        @Index(name = "idx_jobs_category",  columnList = "category_id"),
        @Index(name = "idx_jobs_job_type",  columnList = "job_type"),
        @Index(name = "idx_jobs_featured",  columnList = "is_featured,status"),
        @Index(name = "idx_jobs_deadline",  columnList = "application_deadline,status"),
        @Index(name = "idx_jobs_location",  columnList = "location_state,location_city"),
        @Index(name = "idx_jobs_created_at", columnList = "created_at")
    })
@EntityListeners(AuditingEntityListener.class)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Job {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "company_name", nullable = false, length = 200)
    private String companyName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private JobCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_type", nullable = false, length = 30)
    @Builder.Default
    private JobType jobType = JobType.FULL_TIME;

    @Column(name = "location_city", length = 100)
    private String locationCity;

    @Column(name = "location_state", length = 100)
    private String locationState;

    @Column(name = "is_work_from_home", nullable = false)
    @Builder.Default
    private boolean isWorkFromHome = false;

    @Column(name = "salary_min", precision = 12, scale = 2)
    private BigDecimal salaryMin;

    @Column(name = "salary_max", precision = 12, scale = 2)
    private BigDecimal salaryMax;

    /** Display label like "₹15,000 – ₹25,000 / month" or "Competitive" */
    @Column(name = "salary_display", length = 100)
    private String salaryDisplay;

    @Column(columnDefinition = "text")
    private String qualification;

    @Enumerated(EnumType.STRING)
    @Column(name = "experience_level", nullable = false, length = 50)
    @Builder.Default
    private ExperienceLevel experienceLevel = ExperienceLevel.FRESHER;

    @Column(name = "skills_required", columnDefinition = "text")
    private String skillsRequired;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(columnDefinition = "text")
    private String responsibilities;

    @Column(columnDefinition = "text")
    private String benefits;

    @Column(name = "application_deadline")
    private LocalDate applicationDeadline;

    private Integer vacancies;

    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Column(name = "external_apply_url", length = 500)
    private String externalApplyUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.DRAFT;

    @Column(name = "is_featured", nullable = false)
    @Builder.Default
    private boolean isFeatured = false;

    @Column(name = "view_count", nullable = false)
    @Builder.Default
    private int viewCount = 0;

    @Column(name = "application_count", nullable = false)
    @Builder.Default
    private int applicationCount = 0;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private AdminUser createdBy;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public enum JobType {
        FULL_TIME, PART_TIME, INTERNSHIP, FREELANCE, CONTRACT, WORK_FROM_HOME
    }

    public enum ExperienceLevel {
        FRESHER, ZERO_TO_ONE, ONE_TO_THREE, THREE_TO_FIVE, FIVE_PLUS
    }

    public enum Status {
        DRAFT, PUBLISHED, CLOSED, ARCHIVED
    }

    /** Returns true if the job is currently accepting applications. */
    public boolean isAcceptingApplications() {
        if (status != Status.PUBLISHED) return false;
        if (applicationDeadline != null && applicationDeadline.isBefore(LocalDate.now())) return false;
        return true;
    }
}
