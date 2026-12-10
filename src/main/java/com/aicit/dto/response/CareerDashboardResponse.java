package com.aicit.dto.response;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.Map;

@Getter @Builder
public class CareerDashboardResponse {

    // Job stats
    private long totalJobs;
    private long publishedJobs;
    private long draftJobs;
    private long closedJobs;
    private long activeJobs;      // published + not expired

    // Application stats
    private long totalApplications;
    private long appliedCount;
    private long underReviewCount;
    private long shortlistedCount;
    private long interviewScheduledCount;
    private long selectedCount;
    private long notSelectedCount;

    // Category breakdown: categoryName -> count
    private List<Map<String, Object>> jobsByCategory;

    // Top jobs by applications
    private List<JobResponse> topJobs;
}
