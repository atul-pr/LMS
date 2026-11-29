package com.truedue.lms.integration.mock;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Shared deterministic hashing and latency simulation helpers for mock external adapters.
 */
final class StubSupport {

    static final long DEFAULT_ARTIFICIAL_DELAY_MS = 50L;

    private StubSupport() {
    }

    static byte[] sha256(String canonicalInput) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(canonicalInput.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    static int unsignedInt(byte[] digest, int offset) {
        return ((digest[offset] & 0x7F) << 24)
                | ((digest[offset + 1] & 0xFF) << 16)
                | ((digest[offset + 2] & 0xFF) << 8)
                | (digest[offset + 3] & 0xFF);
    }

    static String hexPrefix(byte[] digest, int byteCount) {
        StringBuilder builder = new StringBuilder(byteCount * 2);
        for (int i = 0; i < byteCount; i++) {
            builder.append(String.format(Locale.ROOT, "%02X", digest[i]));
        }
        return builder.toString();
    }

    static String normalizeText(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    static void pause(long delayMillis) {
        if (delayMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
