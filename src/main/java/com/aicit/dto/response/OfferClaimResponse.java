package com.aicit.dto.response;
import com.aicit.entity.OfferClaim;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;
import java.time.LocalDateTime;
@Getter @Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class OfferClaimResponse {
    private Long                    id;
    private Long                    offerId;
    private String                  offerCode;
    private String                  offerTitle;
    private String                  instituteName;
    private String                  instituteCode;
    private Long                    batchId;
    private String                  batchCode;
    private String                  periodKey;
    private String                  tierLabel;
    private OfferClaim.Status        status;
    private String                   instituteNote;
    private String                   reviewNote;
    private String                   fulfilmentNote;
    private LocalDateTime            reviewedAt;
    private LocalDateTime            fulfilledAt;
    private String                   reviewedByEmail;
    private LocalDateTime            createdAt;
    public static OfferClaimResponse from(OfferClaim c) {
        return OfferClaimResponse.builder()
                .id(c.getId())
                .offerId(c.getOffer().getId())
                .offerCode(c.getOffer().getCode())
                .offerTitle(c.getOffer().getTitle())
                .instituteName(c.getInstitute().getName())
                .instituteCode(c.getInstitute().getInstituteCode())
                .batchId(c.getBatch() != null ? c.getBatch().getId() : null)
                .batchCode(c.getBatch() != null ? c.getBatch().getBatchCode() : null)
                .periodKey(c.getPeriodKey())
                .tierLabel(c.getTierLabel())
                .status(c.getStatus())
                .instituteNote(c.getInstituteNote())
                .reviewNote(c.getReviewNote())
                .fulfilmentNote(c.getFulfilmentNote())
                .reviewedAt(c.getReviewedAt())
                .fulfilledAt(c.getFulfilledAt())
                .reviewedByEmail(c.getReviewedBy() != null ? c.getReviewedBy().getEmail() : null)
                .createdAt(c.getCreatedAt())
                .build();
    }
}
