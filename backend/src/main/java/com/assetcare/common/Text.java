package com.assetcare.common;

public final class Text {
    private Text() {}

    /** Optional text is stored as null rather than as an empty string. */
    public static String clean(String value) {
        if (value == null) return null;
        var stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
