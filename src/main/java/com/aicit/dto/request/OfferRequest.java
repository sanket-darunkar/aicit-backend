package com.aicit.dto.request;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDate;
/**
 * Admin create/update payload for a reward offer. Eligibility rules live
 * here (metric + threshold + schedule) so offers are pure data.
 */
@Getter @Setter @NoArgsConstructor
public class OfferRequest {
    @NotBlank @Size(max = 60)
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "Code must be UPPERCASE letters, digits and underscores")
    private String code;
    @NotBlank @Size(max = 200)
    private String title;
    @Size(max = 300)
    private String tagline;
    private String description;
    private String termsAndConditions;
    @NotNull
    private com.aicit.entity.Offer.Metric metric;
    @NotNull @Min(1)
    private Integer threshold;
    /** Optional discounted per-certificate price, e.g. 100 for the ₹100 batch offer. */
    @Min(1)
    private BigDecimal discountUnitPrice;
    @NotNull
    private com.aicit.entity.Offer.RewardType rewardType;
    @Size(max = 200)
    private String rewardTitle;
    private String rewardDescription;
    /** JSON array: [{"label":"STANDARD","value":"₹20,000","description":"…"}] */
    private String tiersJson;
    @NotNull
    private com.aicit.entity.Offer.Status status;
    private LocalDate startsOn;
    private LocalDate endsOn;
}
