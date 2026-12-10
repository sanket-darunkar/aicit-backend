package com.aicit.dto.request;

import com.aicit.entity.JobApplication;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter @Setter
public class BulkStatusUpdateRequest {

    @NotEmpty(message = "Application IDs list must not be empty")
    private List<Long> applicationIds;

    @NotNull(message = "New status is required")
    private JobApplication.Status status;

    private String note;
}
