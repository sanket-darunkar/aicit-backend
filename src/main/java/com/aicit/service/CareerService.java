package com.aicit.service;

import com.aicit.dto.request.*;
import com.aicit.dto.response.*;
import com.aicit.entity.AdminUser;
import com.aicit.entity.Job;
import com.aicit.entity.JobApplication;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface CareerService {

    // ── Public portal ─────────────────────────────────────────

    PagedResponse<JobResponse> publicSearchJobs(
            String search, String jobType, Long categoryId,
            String state, String city, Boolean wfh, String expLevel,
            String qualification, String skills,
            int page, int size);

    JobResponse publicGetJob(Long id);

    List<JobResponse> publicFeaturedJobs();

    List<JobResponse> publicLatestJobs(int limit);

    List<JobCategoryResponse> listActiveCategories();

    Map<String, Object> publicCareerStats();

    // ── Student application flow ──────────────────────────────

    JobApplicationResponse submitApplication(Long jobId,
                                              JobApplicationRequest req,
                                              MultipartFile resume);

    JobApplicationResponse getApplicationByReference(String referenceNumber);

    // ── Admin – jobs ──────────────────────────────────────────

    PagedResponse<JobResponse> adminSearchJobs(
            String status, String search, Long categoryId, int page, int size);

    JobResponse adminGetJob(Long id);

    JobResponse createJob(JobRequest req, AdminUser admin);

    JobResponse updateJob(Long id, JobRequest req, AdminUser admin);

    JobResponse setJobStatus(Long id, Job.Status status, AdminUser admin);

    void deleteJob(Long id, AdminUser admin);

    // ── Admin – categories ────────────────────────────────────

    List<JobCategoryResponse> adminListCategories();

    JobCategoryResponse createCategory(JobCategoryRequest req, AdminUser admin);

    JobCategoryResponse updateCategory(Long id, JobCategoryRequest req, AdminUser admin);

    void deleteCategory(Long id, AdminUser admin);

    // ── Admin – applications ──────────────────────────────────

    PagedResponse<JobApplicationResponse> adminSearchApplications(
            Long jobId, String status, Long instituteId,
            String search, int page, int size);

    JobApplicationResponse adminGetApplication(Long id);

    JobApplicationResponse updateApplicationStatus(Long id,
                                                     ApplicationStatusUpdateRequest req,
                                                     AdminUser admin);

    int bulkUpdateStatus(BulkStatusUpdateRequest req, AdminUser admin);

    byte[] getResumeBytes(Long applicationId);

    String getResumeMimeType(Long applicationId);

    String getResumeFilename(Long applicationId);

    // ── Admin – analytics ─────────────────────────────────────

    CareerDashboardResponse getAdminDashboard();

    List<Map<String, Object>> getInstituteWiseAnalytics(Long jobId);

    // ── Institute dashboard ───────────────────────────────────

    PagedResponse<JobResponse> instituteListJobs(int page, int size);

    InstituteCareerSummaryResponse instituteCareerSummary(Long instituteId);

    PagedResponse<JobApplicationResponse> instituteListApplications(
            Long instituteId, int page, int size);
}
