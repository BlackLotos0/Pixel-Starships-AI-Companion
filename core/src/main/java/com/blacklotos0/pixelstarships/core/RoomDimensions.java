package com.blacklotos0.pixelstarships.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses explicitly documented room footprints; unknown sizes are never assumed to be 1x1. */
public final class RoomDimensions {
    private static final Pattern SIZE = Pattern.compile("Размер\\s*=\\s*(\\d+)\\s*[x×]\\s*(\\d+)", Pattern.CASE_INSENSITIVE);

    private RoomDimensions() { }

    /** Returns {width, height}; returns {0, 0} when no explicit positive dimensions exist. */
    public static int[] parse(String values) {
        if (values == null || values.isEmpty()) return new int[]{0, 0};
        Matcher matcher = SIZE.matcher(values);
        if (!matcher.find()) return new int[]{0, 0};
        try {
            int width = Integer.parseInt(matcher.group(1));
            int height = Integer.parseInt(matcher.group(2));
            return width > 0 && height > 0 ? new int[]{width, height} : new int[]{0, 0};
        } catch (NumberFormatException ignored) {
            return new int[]{0, 0};
        }
    }
}
