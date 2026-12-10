package com.aicit.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class JobCategoryRequest {

    @NotBlank(message = "Category name is required")
    @Size(max = 100)
    private String name;

    @NotBlank(message = "Category slug is required")
    @Size(max = 100)
    private String slug;

    private String description;

    private boolean active = true;

    private int sortOrder = 0;
}
