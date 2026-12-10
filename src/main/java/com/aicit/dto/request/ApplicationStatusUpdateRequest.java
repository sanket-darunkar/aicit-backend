package com.aicit.dto.request;

import com.aicit.entity.JobApplication;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class ApplicationStatusUpdateRequest {

    @NotNull(message = "New status is required")
    private JobApplication.Status status;

    private String note;
}
