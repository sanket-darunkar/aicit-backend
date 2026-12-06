package com.aicit.dto.response;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;
/**
 * An offer as the Institute Portal sees it: offer data + server-computed
 * eligibility + the institute's claim state for the current window.
 */
@Getter @Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class InstituteOfferView {
    private OfferResponse offer;
    /** Current server-computed metric value (null for informational offers). */
    private Integer progress;
    /** True when the institute currently sees the offer as claim-ready. */
    private boolean eligible;
    /** True when the offer is ACTIVE but scheduled for a future date. */
    private boolean upcoming;
    /** Window identifier this view refers to (batch id / YYYY-MM / YYYY). */
    private String periodKey;
    /** The qualifying batch, when the metric is batch-based. */
    private String qualifyingBatchCode;
    /** Human-readable statement of the eligibility rule. */
    private String eligibilityRule;
    /** The institute's live claim in this window, if any. */
    private OfferClaimResponse claim;
}
