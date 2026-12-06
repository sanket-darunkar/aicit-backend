package com.aicit.dto.response;
import com.aicit.entity.Offer;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
/**
 * Offer data as seen by both portals. Banner bytes are never serialized —
 * only a {@code hasBanner} flag; the image is fetched from the public
 * banner endpoint on demand.
 */
@Getter @Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class OfferResponse {
    private Long              id;
    private String            code;
    private String            title;
    private String            tagline;
    private String            description;
    private String            termsAndConditions;
    private Offer.Metric      metric;
    private Integer           threshold;
    private BigDecimal        discountUnitPrice;
    private Offer.RewardType  rewardType;
    private String            rewardTitle;
    private String            rewardDescription;
    private List<Map<String, Object>> tiers;
    private Offer.Status      status;
    private LocalDate         startsOn;
    private LocalDate         endsOn;
    private boolean           hasBanner;
    private LocalDateTime     createdAt;
    private LocalDateTime     updatedAt;
    private long              claimCount;      // admin list only
    private long              pendingClaims;   // admin list only
    public static OfferResponse from(Offer o, List<Map<String, Object>> tiers) {
        return OfferResponse.builder()
                .id(o.getId()).code(o.getCode()).title(o.getTitle())
                .tagline(o.getTagline()).description(o.getDescription())
                .termsAndConditions(o.getTermsAndConditions())
                .metric(o.getMetric()).threshold(o.getThreshold())
                .discountUnitPrice(o.getDiscountUnitPrice())
                .rewardType(o.getRewardType())
                .rewardTitle(o.getRewardTitle())
                .rewardDescription(o.getRewardDescription())
                .tiers(tiers)
                .status(o.getStatus())
                .startsOn(o.getStartsOn()).endsOn(o.getEndsOn())
                .hasBanner(o.getBannerUpdatedAt() != null)
                .createdAt(o.getCreatedAt()).updatedAt(o.getUpdatedAt())
                .build();
    }
}
