package com.aicit.dto.request;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
/** Admin review/fulfilment payload for a reward claim. */
@Getter @Setter @NoArgsConstructor
public class OfferClaimActionRequest {
    @Size(max = 1000)
    private String note;
}
