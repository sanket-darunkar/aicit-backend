package com.aicit.service.impl;

import com.aicit.dto.request.*;
import com.aicit.dto.response.*;
import com.aicit.entity.*;
import com.aicit.exception.DataConflictException;
import com.aicit.exception.ResourceNotFoundException;
import com.aicit.repository.*;
import com.aicit.service.AuditLogService;
import com.aicit.service.CareerService;
import com.aicit.service.EmailService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CareerServiceImpl implements CareerService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Set<String> ALLOWED_RESUME_TYPES = Set.of(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    );
    private static final long MAX_RESUME_BYTES = 2 * 1024 * 1024; // 2 MB

    private final JobRepository              jobRepository;
    private final JobCategoryRepository      categoryRepository;
    private final JobApplicationRepository   applicationRepository;
    private final InstituteRepository        instituteRepository;
    private final AuditLogService            auditLogService;
    private final EmailService               emailService;

    // ══════════════════════════════════════════════════════════
    //  Public portal
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<JobResponse> publicSearchJobs(
            String search, String jobType, Long categoryId,
            String state, String city, Boolean wfh, String expLevel,
            String qualification, String skills,
            int page, int size) {

        String s      = blank(search)        ? null : search.trim();
        String jt     = blank(jobType)       ? null : jobType.trim().toUpperCase();
        String st     = blank(state)         ? null : state.trim();
        String ct     = blank(city)          ? null : city.trim();
        String el     = blank(expLevel)      ? null : expLevel.trim().toUpperCase();
        String qual   = blank(qualification) ? null : qualification.trim();
        String sk     = blank(skills)        ? null : skills.trim();
        Long   catId  = categoryId;

        int safeSize = Math.min(Math.max(size, 1), 50);
        var pageable  = PageRequest.of(Math.max(page, 0), safeSize);
        Page<Job> pg  = jobRepository.publicSearch(s, jt, catId, st, ct, wfh, el,
                LocalDate.now(IST), qual, sk, pageable);
        return PagedResponse.from(pg.map(JobResponse::from));
    }

    @Override
    @Transactional
    public JobResponse publicGetJob(Long id) {
        Job job = jobRepository.findByIdFetched(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job", id));
        if (job.getStatus() != Job.Status.PUBLISHED) {
            throw new ResourceNotFoundException("Job", id);
        }
        // Increment view count non-blocking
        try { jobRepository.incrementViewCount(id); } catch (Exception ignored) {}
        return JobResponse.from(job);
    }

    @Override
    @Transactional(readOnly = true)
    public List<JobResponse> publicFeaturedJobs() {
        return jobRepository.findFeaturedPublished(LocalDate.now(IST))
                .stream().limit(6).map(JobResponse::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<JobResponse> publicLatestJobs(int limit) {
        int safe = Math.min(Math.max(limit, 1), 20);
        return jobRepository.findLatestPublished(LocalDate.now(IST), PageRequest.of(0, safe))
                .stream().map(JobResponse::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<JobCategoryResponse> listActiveCategories() {
        return categoryRepository.findByIsActiveTrueOrderBySortOrderAsc()
                .stream().map(JobCategoryResponse::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> publicCareerStats() {
        LocalDate today = LocalDate.now(IST);
        long activeJobs = jobRepository.countActivePublished(today);
        long totalApps  = applicationRepository.count();
        long selected   = applicationRepository.countByStatus(JobApplication.Status.SELECTED);
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("activeJobs",          activeJobs);
        stats.put("totalApplications",   totalApps);
        stats.put("studentsSelected",     selected);
        return stats;
    }

    // ══════════════════════════════════════════════════════════
    //  Student application flow
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional
    public JobApplicationResponse submitApplication(Long jobId,
                                                     JobApplicationRequest req,
                                                     MultipartFile resume) {
        // 1. Validate job exists and is accepting applications
        Job job = jobRepository.findByIdFetched(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId));
        if (!job.isAcceptingApplications()) {
            throw new DataConflictException(
                    "This job is no longer accepting applications.");
        }

        // 2. Duplicate check
        String emailNorm = req.getEmail().trim().toLowerCase();
        if (applicationRepository.existsByJobIdAndEmail(jobId, emailNorm)) {
            throw new DataConflictException(
                    "You have already applied for this job. Each applicant can apply once per listing.");
        }

        // 3. Consent required
        if (req.getConsentGiven() == null || !req.getConsentGiven()) {
            throw new DataConflictException(
                    "You must agree to the data sharing consent to submit your application.");
        }

        // 4. Resolve institute
        Institute linkedInstitute = null;
        String instituteNameText  = null;
        boolean isIndependent     = req.isIndependent();

        if (!isIndependent) {
            if (req.getInstituteId() != null) {
                linkedInstitute = instituteRepository.findById(req.getInstituteId())
                        .orElseThrow(() -> new ResourceNotFoundException("Institute", req.getInstituteId()));
            } else if (req.getInstituteNameText() != null && !req.getInstituteNameText().isBlank()) {
                instituteNameText = req.getInstituteNameText().trim();
            } else {
                isIndependent = true;
            }
        }

        // 5. Validate & store resume
        byte[]  resumeBytes    = null;
        String  resumeMime     = null;
        String  resumeFilename = null;
        LocalDateTime resumeAt = null;

        if (resume != null && !resume.isEmpty()) {
            String mime = resume.getContentType();
            if (mime == null || !ALLOWED_RESUME_TYPES.contains(mime)) {
                throw new DataConflictException(
                        "Resume must be a PDF or Word document (.pdf, .doc, .docx).");
            }
            if (resume.getSize() > MAX_RESUME_BYTES) {
                throw new DataConflictException(
                        "Resume file must not exceed 2 MB.");
            }
            try {
                resumeBytes    = resume.getBytes();
                resumeMime     = mime;
                resumeFilename = sanitizeFilename(resume.getOriginalFilename());
                resumeAt       = LocalDateTime.now(IST);
            } catch (IOException ex) {
                throw new DataConflictException("Could not read the uploaded resume file.");
            }
        }

        // 6. Build & save application
        String refNumber = generateReferenceNumber();
        JobApplication application = JobApplication.builder()
                .job(job)
                .referenceNumber(refNumber)
                .fullName(req.getFullName().trim())
                .email(emailNorm)
                .mobile(req.getMobile().trim())
                .city(req.getCity())
                .state(req.getState())
                .qualification(req.getQualification())
                .computerCourses(req.getComputerCourses())
                .skills(req.getSkills())
                .experienceSummary(req.getExperienceSummary())
                .institute(linkedInstitute)
                .instituteNameText(instituteNameText)
                .isIndependent(isIndependent)
                .resumeData(resumeBytes)
                .resumeMimeType(resumeMime)
                .resumeFilename(resumeFilename)
                .resumeUploadedAt(resumeAt)
                .consentGiven(true)
                .status(JobApplication.Status.APPLIED)
                .appliedAt(LocalDateTime.now(IST))
                .build();

        application = applicationRepository.save(application);

        // 7. Increment application count on job
        try { jobRepository.incrementApplicationCount(jobId); } catch (Exception ignored) {}

        // 8. Send confirmation email async
        final JobApplication saved = application;
        emailService.sendJobApplicationConfirmation(
                saved.getEmail(),
                saved.getFullName(),
                job.getTitle(),
                job.getCompanyName(),
                saved.getReferenceNumber());

        // Mark sent
        saved.setConfirmationSent(true);
        applicationRepository.save(saved);

        log.info("Job application {} submitted: job={} email={}", refNumber, jobId, emailNorm);
        return JobApplicationResponse.publicConfirmation(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public JobApplicationResponse getApplicationByReference(String referenceNumber) {
        JobApplication app = applicationRepository.findByReferenceNumberFetched(referenceNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Application with reference " + referenceNumber + " not found"));
        return JobApplicationResponse.publicConfirmation(app);
    }

    // ══════════════════════════════════════════════════════════
    //  Admin – jobs
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<JobResponse> adminSearchJobs(
            String status, String search, Long categoryId, int page, int size) {
        String st = blank(status) ? null : status.trim().toUpperCase();
        String s  = blank(search) ? null : search.trim();
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<Job> pg = jobRepository.adminSearch(st, s, categoryId,
                PageRequest.of(Math.max(page, 0), safeSize));
        return PagedResponse.from(pg.map(JobResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public JobResponse adminGetJob(Long id) {
        return JobResponse.from(findJob(id));
    }

    @Override
    @Transactional
    public JobResponse createJob(JobRequest req, AdminUser admin) {
        JobCategory category = req.getCategoryId() != null
                ? categoryRepository.findById(req.getCategoryId())
                        .orElseThrow(() -> new ResourceNotFoundException("Job category", req.getCategoryId()))
                : null;

        LocalDateTime now = LocalDateTime.now(IST);
        Job job = Job.builder()
                .title(req.getTitle().trim())
                .companyName(req.getCompanyName().trim())
                .category(category)
                .jobType(req.getJobType())
                .locationCity(req.getLocationCity())
                .locationState(req.getLocationState())
                .isWorkFromHome(req.isWorkFromHome())
                .salaryMin(req.getSalaryMin())
                .salaryMax(req.getSalaryMax())
                .salaryDisplay(req.getSalaryDisplay())
                .qualification(req.getQualification())
                .experienceLevel(req.getExperienceLevel())
                .skillsRequired(req.getSkillsRequired())
                .description(req.getDescription())
                .responsibilities(req.getResponsibilities())
                .benefits(req.getBenefits())
                .applicationDeadline(req.getApplicationDeadline())
                .vacancies(req.getVacancies())
                .contactEmail(req.getContactEmail())
                .externalApplyUrl(req.getExternalApplyUrl())
                .status(req.getStatus())
                .isFeatured(req.isFeatured())
                .createdBy(admin)
                .publishedAt(req.getStatus() == Job.Status.PUBLISHED ? now : null)
                .build();

        job = jobRepository.save(job);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "JOB_CREATED", "JOB", job.getId(),
                "Job '" + job.getTitle() + "' created with status " + job.getStatus(), null);
        return JobResponse.from(job);
    }

    @Override
    @Transactional
    public JobResponse updateJob(Long id, JobRequest req, AdminUser admin) {
        Job job = findJob(id);

        JobCategory category = req.getCategoryId() != null
                ? categoryRepository.findById(req.getCategoryId())
                        .orElseThrow(() -> new ResourceNotFoundException("Job category", req.getCategoryId()))
                : null;

        boolean wasPublished = job.getStatus() == Job.Status.PUBLISHED;
        boolean nowPublished  = req.getStatus() == Job.Status.PUBLISHED;

        job.setTitle(req.getTitle().trim());
        job.setCompanyName(req.getCompanyName().trim());
        job.setCategory(category);
        job.setJobType(req.getJobType());
        job.setLocationCity(req.getLocationCity());
        job.setLocationState(req.getLocationState());
        job.setWorkFromHome(req.isWorkFromHome());
        job.setSalaryMin(req.getSalaryMin());
        job.setSalaryMax(req.getSalaryMax());
        job.setSalaryDisplay(req.getSalaryDisplay());
        job.setQualification(req.getQualification());
        job.setExperienceLevel(req.getExperienceLevel());
        job.setSkillsRequired(req.getSkillsRequired());
        job.setDescription(req.getDescription());
        job.setResponsibilities(req.getResponsibilities());
        job.setBenefits(req.getBenefits());
        job.setApplicationDeadline(req.getApplicationDeadline());
        job.setVacancies(req.getVacancies());
        job.setContactEmail(req.getContactEmail());
        job.setExternalApplyUrl(req.getExternalApplyUrl());
        job.setStatus(req.getStatus());
        job.setFeatured(req.isFeatured());

        if (!wasPublished && nowPublished) {
            job.setPublishedAt(LocalDateTime.now(IST));
        }
        if (wasPublished && !nowPublished && req.getStatus() == Job.Status.CLOSED) {
            job.setClosedAt(LocalDateTime.now(IST));
        }

        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "JOB_UPDATED", "JOB", job.getId(),
                "Job '" + job.getTitle() + "' updated", null);
        return JobResponse.from(job);
    }

    @Override
    @Transactional
    public JobResponse setJobStatus(Long id, Job.Status status, AdminUser admin) {
        Job job = findJob(id);
        Job.Status prev = job.getStatus();
        job.setStatus(status);
        if (prev != Job.Status.PUBLISHED && status == Job.Status.PUBLISHED) {
            job.setPublishedAt(LocalDateTime.now(IST));
        }
        if (status == Job.Status.CLOSED && job.getClosedAt() == null) {
            job.setClosedAt(LocalDateTime.now(IST));
        }
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "JOB_STATUS_CHANGED", "JOB", job.getId(),
                "Job '" + job.getTitle() + "' status " + prev + " → " + status, null);
        return JobResponse.from(job);
    }

    @Override
    @Transactional
    public void deleteJob(Long id, AdminUser admin) {
        Job job = findJob(id);
        if (applicationRepository.countByJobId(id) > 0) {
            throw new DataConflictException(
                    "Cannot delete a job that has applications. Archive it instead.");
        }
        jobRepository.delete(job);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "JOB_DELETED", "JOB", id,
                "Job '" + job.getTitle() + "' deleted", null);
    }

    // ══════════════════════════════════════════════════════════
    //  Admin – categories
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public List<JobCategoryResponse> adminListCategories() {
        return categoryRepository.findAll(Sort.by("sortOrder", "name"))
                .stream().map(JobCategoryResponse::from).toList();
    }

    @Override
    @Transactional
    public JobCategoryResponse createCategory(JobCategoryRequest req, AdminUser admin) {
        if (categoryRepository.existsBySlug(req.getSlug())) {
            throw new DataConflictException("A category with slug '" + req.getSlug() + "' already exists.");
        }
        JobCategory cat = JobCategory.builder()
                .name(req.getName().trim())
                .slug(req.getSlug().trim().toLowerCase())
                .description(req.getDescription())
                .isActive(req.isActive())
                .sortOrder(req.getSortOrder())
                .build();
        cat = categoryRepository.save(cat);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "JOB_CATEGORY_CREATED", "JOB_CATEGORY", cat.getId(),
                "Category '" + cat.getName() + "' created", null);
        return JobCategoryResponse.from(cat);
    }

    @Override
    @Transactional
    public JobCategoryResponse updateCategory(Long id, JobCategoryRequest req, AdminUser admin) {
        JobCategory cat = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job category", id));
        if (!cat.getSlug().equals(req.getSlug()) && categoryRepository.existsBySlug(req.getSlug())) {
            throw new DataConflictException("Slug '" + req.getSlug() + "' is already used.");
        }
        cat.setName(req.getName().trim());
        cat.setSlug(req.getSlug().trim().toLowerCase());
        cat.setDescription(req.getDescription());
        cat.setActive(req.isActive());
        cat.setSortOrder(req.getSortOrder());
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "JOB_CATEGORY_UPDATED", "JOB_CATEGORY", cat.getId(),
                "Category '" + cat.getName() + "' updated", null);
        return JobCategoryResponse.from(cat);
    }

    @Override
    @Transactional
    public void deleteCategory(Long id, AdminUser admin) {
        JobCategory cat = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job category", id));
        categoryRepository.delete(cat);
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "JOB_CATEGORY_DELETED", "JOB_CATEGORY", id,
                "Category '" + cat.getName() + "' deleted", null);
    }

    // ══════════════════════════════════════════════════════════
    //  Admin – applications
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<JobApplicationResponse> adminSearchApplications(
            Long jobId, String status, Long instituteId,
            String search, int page, int size) {
        String st = blank(status) ? null : status.trim().toUpperCase();
        String s  = blank(search) ? null : search.trim();
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<JobApplication> pg = applicationRepository.adminSearch(
                jobId, st, instituteId, s,
                PageRequest.of(Math.max(page, 0), safeSize));
        return PagedResponse.from(pg.map(JobApplicationResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public JobApplicationResponse adminGetApplication(Long id) {
        return JobApplicationResponse.from(findApplication(id));
    }

    @Override
    @Transactional
    public JobApplicationResponse updateApplicationStatus(Long id,
                                                           ApplicationStatusUpdateRequest req,
                                                           AdminUser admin) {
        JobApplication app = findApplication(id);
        JobApplication.Status prev = app.getStatus();
        JobApplication.Status next = req.getStatus();

        app.setStatus(next);
        app.setStatusNote(req.getNote());
        app.setReviewedBy(admin);
        app.setReviewedAt(LocalDateTime.now(IST));
        app = applicationRepository.save(app);

        // Send email notification if status has changed and not already notified
        if (prev != next) {
            sendStatusChangeEmail(app);
        }

        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "APPLICATION_STATUS_UPDATED", "JOB_APPLICATION", app.getId(),
                "Application " + app.getReferenceNumber() + " status " + prev + " → " + next,
                null);
        return JobApplicationResponse.from(app);
    }

    @Override
    @Transactional
    public int bulkUpdateStatus(BulkStatusUpdateRequest req, AdminUser admin) {
        int count = 0;
        for (Long appId : req.getApplicationIds()) {
            try {
                JobApplication app = findApplication(appId);
                JobApplication.Status prev = app.getStatus();
                app.setStatus(req.getStatus());
                app.setStatusNote(req.getNote());
                app.setReviewedBy(admin);
                app.setReviewedAt(LocalDateTime.now(IST));
                app = applicationRepository.save(app);
                if (prev != req.getStatus()) {
                    sendStatusChangeEmail(app);
                }
                count++;
            } catch (Exception ex) {
                log.warn("Bulk status update skipped for application {}: {}", appId, ex.getMessage());
            }
        }
        auditLogService.logAdminAction(admin.getId(), admin.getEmail(),
                "APPLICATIONS_BULK_STATUS_UPDATED", "JOB_APPLICATION", null,
                "Bulk update: " + count + " applications → " + req.getStatus(), null);
        return count;
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getResumeBytes(Long applicationId) {
        JobApplication app = findApplication(applicationId);
        if (app.getResumeData() == null) {
            throw new ResourceNotFoundException("Resume not found for application " + applicationId);
        }
        return app.getResumeData();
    }

    @Override
    @Transactional(readOnly = true)
    public String getResumeMimeType(Long applicationId) {
        JobApplication app = findApplication(applicationId);
        return app.getResumeMimeType() != null ? app.getResumeMimeType() : "application/octet-stream";
    }

    @Override
    @Transactional(readOnly = true)
    public String getResumeFilename(Long applicationId) {
        JobApplication app = findApplication(applicationId);
        return app.getResumeFilename() != null ? app.getResumeFilename() : "resume.pdf";
    }

    // ══════════════════════════════════════════════════════════
    //  Admin – analytics
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public CareerDashboardResponse getAdminDashboard() {
        LocalDate today = LocalDate.now(IST);

        // ── Job counts: one GROUP BY instead of 5 individual COUNTs ──
        long totalJobs = 0, publishedJobs = 0, draftJobs = 0,
             closedJobs = 0, archivedJobs = 0;
        for (Object[] row : jobRepository.countGroupByStatus()) {
            String s   = row[0].toString();
            long   cnt = ((Number) row[1]).longValue();
            totalJobs += cnt;
            switch (s) {
                case "PUBLISHED" -> publishedJobs = cnt;
                case "DRAFT"     -> draftJobs     = cnt;
                case "CLOSED"    -> closedJobs    = cnt;
                case "ARCHIVED"  -> archivedJobs  = cnt;
            }
        }
        long activeJobs = jobRepository.countActivePublished(today);

        // ── Application counts: one GROUP BY instead of 6 individual COUNTs ──
        long totalApps = 0, applied = 0, underReview = 0, shortlisted = 0,
             interview = 0, selected = 0, notSelected = 0;
        for (Object[] row : applicationRepository.countGroupByStatus()) {
            String s   = row[0].toString();
            long   cnt = ((Number) row[1]).longValue();
            totalApps += cnt;
            switch (s) {
                case "APPLIED"              -> applied     = cnt;
                case "UNDER_REVIEW"         -> underReview = cnt;
                case "SHORTLISTED"          -> shortlisted = cnt;
                case "INTERVIEW_SCHEDULED"  -> interview   = cnt;
                case "SELECTED"             -> selected    = cnt;
                case "NOT_SELECTED"         -> notSelected = cnt;
            }
        }

        // ── Category breakdown: one GROUP BY instead of N×adminSearch calls ──
        List<Map<String, Object>> byCategory = new ArrayList<>();
        for (Object[] row : jobRepository.countByCategoryGrouped()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("categoryId",   row[0]);
            m.put("categoryName", row[1]);
            m.put("jobCount",     ((Number) row[2]).longValue());
            byCategory.add(m);
        }

        // ── Top 5 jobs by application count ──────────────────────────────────
        List<JobResponse> topJobs = jobRepository
                .findAll(PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "applicationCount")))
                .getContent().stream().map(JobResponse::from).toList();

        return CareerDashboardResponse.builder()
                .totalJobs(totalJobs)
                .publishedJobs(publishedJobs)
                .draftJobs(draftJobs)
                .closedJobs(closedJobs)
                .activeJobs(activeJobs)
                .totalApplications(totalApps)
                .appliedCount(applied)
                .underReviewCount(underReview)
                .shortlistedCount(shortlisted)
                .interviewScheduledCount(interview)
                .selectedCount(selected)
                .notSelectedCount(notSelected)
                .jobsByCategory(byCategory)
                .topJobs(topJobs)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getInstituteWiseAnalytics(Long jobId) {
        List<Object[]> rows = applicationRepository.instituteWiseAnalytics(jobId);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object[] row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("instituteName",       row[0]);
            m.put("instituteId",         row[1]);
            m.put("totalApplications",   row[2]);
            m.put("shortlisted",         row[3]);
            m.put("selected",            row[4]);
            m.put("interviewScheduled",  row[5]);
            result.add(m);
        }
        return result;
    }

    // ══════════════════════════════════════════════════════════
    //  Institute dashboard
    // ══════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<JobResponse> instituteListJobs(int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<Job> pg = jobRepository.publicSearch(null, null, null, null, null, null, null,
                LocalDate.now(IST), null, null, PageRequest.of(Math.max(page, 0), safeSize));
        return PagedResponse.from(pg.map(JobResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public InstituteCareerSummaryResponse instituteCareerSummary(Long instituteId) {
        long total       = applicationRepository.countByInstituteId(instituteId);
        long shortlisted = applicationRepository.countByInstituteIdAndStatus(
                instituteId, JobApplication.Status.SHORTLISTED);
        long interview   = applicationRepository.countByInstituteIdAndStatus(
                instituteId, JobApplication.Status.INTERVIEW_SCHEDULED);
        long selected    = applicationRepository.countByInstituteIdAndStatus(
                instituteId, JobApplication.Status.SELECTED);
        long notSelected = applicationRepository.countByInstituteIdAndStatus(
                instituteId, JobApplication.Status.NOT_SELECTED);
        long activeJobs  = jobRepository.countActivePublished(LocalDate.now(IST));

        return InstituteCareerSummaryResponse.builder()
                .totalApplications(total)
                .shortlistedCount(shortlisted)
                .interviewScheduledCount(interview)
                .selectedCount(selected)
                .notSelectedCount(notSelected)
                .activeJobs(activeJobs)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<JobApplicationResponse> instituteListApplications(
            Long instituteId, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<JobApplication> pg = applicationRepository.findByInstituteIdOrderByAppliedAtDesc(
                instituteId, PageRequest.of(Math.max(page, 0), safeSize));
        return PagedResponse.from(pg.map(this::toInstituteView));
    }

    // ══════════════════════════════════════════════════════════
    //  Private helpers
    // ══════════════════════════════════════════════════════════

    private Job findJob(Long id) {
        return jobRepository.findByIdFetched(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job", id));
    }

    private JobApplication findApplication(Long id) {
        return applicationRepository.findByIdFetched(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job application", id));
    }

    private boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private String generateReferenceNumber() {
        // Format: AICIT-JOB-{YYYYMMDD}-{6 random chars}
        String date = LocalDate.now(IST).toString().replace("-", "");
        String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        return "AICIT-JOB-" + date + "-" + rand;
    }

    private String sanitizeFilename(String original) {
        if (original == null) return "resume.pdf";
        // Keep only safe characters
        String name = original.replaceAll("[^a-zA-Z0-9._\\-]", "_");
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }

    private void sendStatusChangeEmail(JobApplication app) {
        try {
            String statusName = app.getStatus().name();
            // Skip if already notified for this status
            if (statusName.equals(app.getLastNotifiedStatus())) return;

            emailService.sendJobApplicationStatusUpdate(
                    app.getEmail(),
                    app.getFullName(),
                    app.getJob().getTitle(),
                    app.getJob().getCompanyName(),
                    app.getReferenceNumber(),
                    app.getStatus(),
                    app.getStatusNote());

            app.setLastNotifiedStatus(statusName);
            app.setLastNotifiedAt(LocalDateTime.now(IST));
            applicationRepository.save(app);
        } catch (Exception ex) {
            log.warn("Status change email failed for application {}: {}",
                    app.getReferenceNumber(), ex.getMessage());
        }
    }

    /**
     * Institute view — strips personal data (mobile, resume) per privacy rules.
     * Institutes can see name, status, and institute attribution but not full contact info.
     */
    private JobApplicationResponse toInstituteView(JobApplication a) {
        return JobApplicationResponse.builder()
                .id(a.getId())
                .referenceNumber(a.getReferenceNumber())
                .jobId(a.getJob() != null ? a.getJob().getId() : null)
                .jobTitle(a.getJob() != null ? a.getJob().getTitle() : null)
                .companyName(a.getJob() != null ? a.getJob().getCompanyName() : null)
                .fullName(a.getFullName())
                // Email masked for institute view: show only domain part
                .email(maskEmail(a.getEmail()))
                .city(a.getCity())
                .state(a.getState())
                .qualification(a.getQualification())
                .skills(a.getSkills())
                .instituteName(a.resolvedInstituteName())
                .independent(a.isIndependent())
                .resumeAttached(a.getResumeData() != null && a.getResumeData().length > 0)
                .status(a.getStatus().name())
                .statusLabel(statusLabel(a.getStatus()))
                .appliedAt(a.getAppliedAt())
                .createdAt(a.getCreatedAt())
                .build();
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return email;
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        String domain = email.substring(at);
        if (local.length() <= 3) return local.charAt(0) + "***" + domain;
        return local.substring(0, 2) + "***" + domain;
    }

    private String statusLabel(JobApplication.Status s) {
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
