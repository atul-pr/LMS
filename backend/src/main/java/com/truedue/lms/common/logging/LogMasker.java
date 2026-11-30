package com.truedue.lms.common.logging;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Redacts emails, JWT/Bearer/refresh tokens, and national/tax ID numbers before writing logs.
 */
public final class LogMasker {

    private static final Pattern BEARER_PATTERN =
            Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._-]+");
    private static final Pattern JWT_PATTERN =
            Pattern.compile("\\beyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\b");
    private static final Pattern TOKEN_FIELD_PATTERN =
            Pattern.compile("(?i)(\"?(?:accessToken|refreshToken|token|password|jwt|secret)\"?\\s*[:=]\\s*\"?)([^\"\\s,}]+)(\"?)");
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("([A-Za-z0-9._%+-])([A-Za-z0-9._%+-]*)(@[A-Za-z0-9.-]+\\.[A-Za-z]{2,})");
    private static final Pattern PAN_ID_PATTERN =
            Pattern.compile("\\b[A-Z]{5}[0-9]{4}[A-Z]\\b");
    private static final Pattern ID_FIELD_PATTERN =
            Pattern.compile("(?i)(\"?(?:nationalId|national_id|nationalIdMasked|ssn|aadhaar)\"?\\s*[:=]\\s*\"?)([A-Za-z0-9-]+)(\"?)");
    private static final Pattern LONG_NUMERIC_ID_PATTERN =
            Pattern.compile("\\b(?:\\d{4}[- ]?){2}(\\d{4})\\b");

    private LogMasker() {
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String sanitized = input.replace('\r', ' ').replace('\n', ' ');
        sanitized = BEARER_PATTERN.matcher(sanitized).replaceAll("$1[REDACTED]");
        sanitized = JWT_PATTERN.matcher(sanitized).replaceAll("[REDACTED_JWT]");
        sanitized = TOKEN_FIELD_PATTERN.matcher(sanitized).replaceAll("$1[REDACTED]$3");
        sanitized = EMAIL_PATTERN.matcher(sanitized).replaceAll("$1***$3");
        sanitized = PAN_ID_PATTERN.matcher(sanitized).replaceAll("*****XXXX");
        sanitized = maskIdFields(sanitized);
        sanitized = LONG_NUMERIC_ID_PATTERN.matcher(sanitized).replaceAll("****-****-$1");
        return sanitized;
    }

    private static String maskIdFields(String input) {
        Matcher matcher = ID_FIELD_PATTERN.matcher(input);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String raw = matcher.group(2);
            String last4 = raw.length() > 4 ? raw.substring(raw.length() - 4) : "****";
            matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(1) + "****-" + last4 + matcher.group(3)));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }
}
