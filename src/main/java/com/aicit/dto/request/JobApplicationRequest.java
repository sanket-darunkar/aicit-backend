package com.aicit.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class JobApplicationRequest {

    @NotBlank(message = "Full name is required")
    @Size(max = 200)
    private String fullName;

    @NotBlank(message = "Email address is required")
    @Email(message = "Please enter a valid email address")
    @Size(max = 255)
    private String email;

    @NotBlank(message = "Mobile number is required")
    @Pattern(regexp = "^[6-9]\\d{9}$", message = "Please enter a valid 10-digit Indian mobile number")
    private String mobile;

    @Size(max = 100)
    private String city;

    @Size(max = 100)
    private String state;

    @Size(max = 200)
    private String qualification;

    @Size(max = 2000)
    private String computerCourses;

    @Size(max = 2000)
    private String skills;

    @Size(max = 2000)
    private String experienceSummary;

    /** ID of a registered AICIT institute — null if non-registered or independent */
    private Long instituteId;

    /** Free-text institute name when institute is not registered with AICIT */
    @Size(max = 300)
    private String instituteNameText;

    /** True if applying as an independent (no institute) */
    private boolean independent;

    @NotNull(message = "You must agree to the data sharing consent")
    private Boolean consentGiven;
}
