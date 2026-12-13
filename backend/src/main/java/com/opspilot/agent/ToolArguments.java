package com.opspilot.agent;

import com.opspilot.api.error.ApiException;

import java.util.Map;

public final class ToolArguments {

    private ToolArguments() {
    }

    public static int requiredInt(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        if (!(value instanceof Number number)) {
            throw ApiException.badRequest("TOOL_ARGUMENT_INVALID", "Argument '" + key + "' must be an integer");
        }
        return number.intValue();
    }

    public static Integer optionalInt(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        return value instanceof Number number ? number.intValue() : null;
    }

    public static int optionalInt(Map<String, Object> arguments, String key, int defaultValue, int min, int max) {
        Integer value = optionalInt(arguments, key);
        if (value == null) {
            return defaultValue;
        }
        return Math.max(min, Math.min(max, value));
    }

    public static String optionalString(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }
}
