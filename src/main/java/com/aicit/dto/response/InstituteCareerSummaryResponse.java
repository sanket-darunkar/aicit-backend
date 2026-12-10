package com.aicit.dto.response;

import lombok.Builder;
import lombok.Getter;

@Getter @Builder
public class InstituteCareerSummaryResponse {

    private long totalApplications;
    private long shortlistedCount;
    private long interviewScheduledCount;
    private long selectedCount;
    private long notSelectedCount;
    private long activeJobs;         // available jobs they can share
}
