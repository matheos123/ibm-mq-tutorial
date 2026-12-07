package com.documentprocessor.action.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Locale;
import java.util.Map;

/**
 * Supported user security actions received from IBM MQ.
 */
public enum ActionType {
    RESET_PIN,
    RESET_PASSWORD;

    private static final Map<String, ActionType> ALIASES = Map.of(
            "RESET_PIN", RESET_PIN,
            "RESETPIN", RESET_PIN,
            "RESET_PASSWORD", RESET_PASSWORD,
            "RESETPASSWORD", RESET_PASSWORD,
            "RESET_PASS", RESET_PASSWORD,
            "RESETPASS", RESET_PASSWORD
    );

    /**
     * Parses incoming action strings flexibly (e.g., "reset pin", "reset_pass", "RESET_PASSWORD").
     */
    @JsonCreator
    public static ActionType fromValue(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new IllegalArgumentException("Action type must not be blank");
        }
        String normalized = rawValue.trim()
                .toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');

        ActionType match = ALIASES.get(normalized);
        if (match == null) {
            throw new IllegalArgumentException("Unsupported action type: " + rawValue);
        }
        return match;
    }
}
