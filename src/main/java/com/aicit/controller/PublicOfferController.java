package com.aicit.controller;
import com.aicit.service.OfferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
/**
 * Serves offer banner images. Banners are public marketing content shown in
 * both portals, so no auth is required — the same policy as the public
 * certificate verification endpoints.
 */
@RestController
@RequestMapping("/api/public/offers")
@RequiredArgsConstructor
@Tag(name = "Public – Offer banners")
public class PublicOfferController {
    private final OfferService offerService;
    @GetMapping(value = "/{id}/banner")
    @Operation(summary = "Get an offer's banner image (cached client-side)")
    public ResponseEntity<byte[]> banner(@PathVariable Long id) {
        OfferService.BannerData banner = offerService.getBanner(id);
        if (banner == null || banner.data() == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(banner.mimeType()))
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(30)).cachePublic())
                .body(banner.data());
    }
}
