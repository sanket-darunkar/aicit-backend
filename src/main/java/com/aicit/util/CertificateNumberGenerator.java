package com.aicit.util;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * Generates unique AICIT certificate numbers in the format:
 *   {2 uppercase letters}{6 random digits}  — 8 characters total
 *   e.g. RX784291, MK583927
 *
 * <p>Letters are drawn from A–Z excluding O and I (visually ambiguous).
 * Digits are 0–9. {@link SecureRandom} is used so the numbers are
 * unpredictable and cannot be guessed or enumerated.
 *
 * <p>Database-level uniqueness is enforced by the UNIQUE constraint on
 * {@code certificates.certificate_number}. Callers must handle the
 * resulting {@code DataIntegrityViolationException} and retry if needed
 * (collision probability is negligible: 24² × 10⁶ ≈ 576 million values).
 */
@Component
public class CertificateNumberGenerator {

    /** Uppercase letters with visually ambiguous O and I removed. */
    private static final char[] LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray(); // 24 chars

    private final SecureRandom rng = new SecureRandom();

    /**
     * Generates a new 8-character alphanumeric certificate number:
     * 2 uppercase letters (no O, no I) followed by 6 random digits.
     */
    public String generate() {
        char l1 = LETTERS[rng.nextInt(LETTERS.length)];
        char l2 = LETTERS[rng.nextInt(LETTERS.length)];
        // 6 random digits: pad with leading zeros if the value is small
        int digits = rng.nextInt(1_000_000);  // 0–999999
        return String.format("%c%c%06d", l1, l2, digits);
    }
}
