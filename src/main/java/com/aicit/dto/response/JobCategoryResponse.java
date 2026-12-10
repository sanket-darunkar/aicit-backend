package com.aicit.dto.response;

import com.aicit.entity.JobCategory;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter @Builder
public class JobCategoryResponse {

    private Long   id;
    private String name;
    private String slug;
    private String description;
    private boolean active;
    private int     sortOrder;
    private LocalDateTime createdAt;

    public static JobCategoryResponse from(JobCategory c) {
        return JobCategoryResponse.builder()
                .id(c.getId())
                .name(c.getName())
                .slug(c.getSlug())
                .description(c.getDescription())
                .active(c.isActive())
                .sortOrder(c.getSortOrder())
                .createdAt(c.getCreatedAt())
                .build();
    }
}
