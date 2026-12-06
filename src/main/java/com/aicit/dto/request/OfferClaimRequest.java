package com.aicit.dto.request;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
/** Institute-side claim payload (tier choice + optional note). */
@Getter @Setter @NoArgsConstructor
public class OfferClaimRequest {
    @Size(max = 60)
    private String tierLabel;
    @Size(max = 1000)
    private String note;
}
