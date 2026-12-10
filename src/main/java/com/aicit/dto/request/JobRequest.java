package com.aicit.dto.request;

import com.aicit.entity.Job;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter @Setter
public class JobRequest {

    @NotBlank(message = "Job title is required")
    @Size(max = 200)
    private String title;

    @NotBlank(message = "Company / organisation name is required")
    @Size(max = 200)
    private String companyName;

    private Long categoryId;

    @NotNull(message = "Job type is required")
    private Job.JobType jobType;

    @Size(max = 100)
    private String locationCity;

    @Size(max = 100)
    private String locationState;

    private boolean workFromHome;

    private BigDecimal salaryMin;
    private BigDecimal salaryMax;

    @Size(max = 100)
    private String salaryDisplay;

    private String qualification;

    @NotNull(message = "Experience level is required")
    private Job.ExperienceLevel experienceLevel;

    private String skillsRequired;

    @NotBlank(message = "Job description is required")
    private String description;

    private String responsibilities;
    private String benefits;

    private LocalDate applicationDeadline;

    private Integer vacancies;

    @Size(max = 255)
    private String contactEmail;

    @Size(max = 500)
    private String externalApplyUrl;

    @NotNull(message = "Job status is required")
    private Job.Status status;

    private boolean featured;
}
