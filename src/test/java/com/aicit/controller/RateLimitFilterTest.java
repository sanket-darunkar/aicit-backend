package com.aicit.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the rate limiter on the unauthenticated abuse-prone public
 * endpoints (forgot-password, contact). With a capacity of 2 per window,
 * the 3rd request from the same client must get HTTP 429.
 *
 * <p>Each test uses a DISTINCT X-Forwarded-For IP so the shared in-memory
 * buckets don't interfere across tests (they never refill within a run).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.rate-limit.public.capacity=2",
        "app.rate-limit.public.refill-minutes=10",
        "app.rate-limit.login.capacity=1000"
})
class RateLimitFilterTest {

    @Autowired MockMvc  mvc;
    @Autowired ObjectMapper mapper;

    private static final String FF = "X-Forwarded-For";

    @Test @DisplayName("forgot-password: 3rd request within the window → 429")
    void forgotPassword_rateLimited() throws Exception {
        String body = mapper.writeValueAsString(Map.of("email", "nobody@test.local"));
        for (int i = 1; i <= 2; i++) {
            mvc.perform(post("/api/public/forgot-password")
                            .header(FF, "10.10.0.1")
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/api/public/forgot-password")
                        .header(FF, "10.10.0.1")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests());
    }

    @Test @DisplayName("contact: 3rd request within the window → 429")
    void contactForm_rateLimited() throws Exception {
        String body = mapper.writeValueAsString(Map.of(
                "name", "T", "email", "t@x.test", "mobile", "9000000000",
                "subject", "hi", "message", "hello"));
        for (int i = 1; i <= 2; i++) {
            mvc.perform(post("/api/public/contact")
                            .header(FF, "10.10.0.2")
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/api/public/contact")
                        .header(FF, "10.10.0.2")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests());
    }

    @Test @DisplayName("A different client IP is not affected by another IP's limit")
    void distinctIp_hasOwnBucket() throws Exception {
        String body = mapper.writeValueAsString(Map.of("email", "other@test.local"));
        // 10.10.0.3 was never used before → allowed
        mvc.perform(post("/api/public/forgot-password")
                        .header(FF, "10.10.0.3")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }
}
