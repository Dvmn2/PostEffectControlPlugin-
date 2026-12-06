package net.dvmn2.posteffectcontrolplugin.util;

import net.dvmn2.posteffectcontrolplugin.api.PostEffectApi;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parsing and formatting of durations such as {@code 30}, {@code 30s}, {@code 5m}, {@code 1h30m},
 * {@code 500ms} and {@code inf}. All values are milliseconds.
 */
public final class Durations {

    /**
     * Marker for "never expires".
     */
    public static final long INFINITE = PostEffectApi.DURATION_INFINITE;

    /**
     * Longest finite duration, 31 days.
     */
    public static final long MAX_MILLIS = PostEffectApi.MAX_DURATION_MILLIS;

    private static final Pattern PART = Pattern.compile("(\\d+(?:\\.\\d+)?)(ms|s|m|h|d)?");
    private static final double MILLIS_PER_SECOND = 1000.0;
    private static final double MILLIS_PER_MINUTE = 60_000.0;
    private static final double MILLIS_PER_HOUR = 3_600_000.0;
    private static final double MILLIS_PER_DAY = 86_400_000.0;
    private static final long SECONDS_PER_MINUTE = 60L;
    private static final long SECONDS_PER_HOUR = 3600L;
    private static final long ROUND_UP_MILLIS = 999L;

    private Durations() {
    }

    /**
     * Parses a duration.
     *
     * @return milliseconds, or {@link #INFINITE}
     * @throws IllegalArgumentException when the text is not a valid duration or exceeds 31 days
     */
    public static long parse(String text) {
        String value = text.trim().toLowerCase(Locale.ROOT);
        if (value.equals("inf") || value.equals("infinite") || value.equals("forever") || value.equals("-")) {
            return INFINITE;
        }
        if (value.isEmpty()) {
            throw new IllegalArgumentException(text);
        }
        Matcher matcher = PART.matcher(value);
        int position = 0;
        double total = 0;
        while (position < value.length()) {
            if (!matcher.find(position) || matcher.start() != position) {
                throw new IllegalArgumentException(text);
            }
            double amount = Double.parseDouble(matcher.group(1));
            String unit = matcher.group(2) == null ? "s" : matcher.group(2);
            total += amount * switch (unit) {
                case "ms" -> 1.0;
                case "s" -> MILLIS_PER_SECOND;
                case "m" -> MILLIS_PER_MINUTE;
                case "h" -> MILLIS_PER_HOUR;
                default -> MILLIS_PER_DAY;
            };
            position = matcher.end();
        }
        if (total > MAX_MILLIS) {
            throw new IllegalArgumentException(text);
        }
        return Math.round(total);
    }

    /**
     * Formats milliseconds as {@code 1h30m5s}; {@link #INFINITE} becomes an infinity sign.
     */
    public static String format(long millis) {
        if (millis < 0) {
            return "∞";
        }
        long totalSeconds = (millis + ROUND_UP_MILLIS) / 1000L;
        long hours = totalSeconds / SECONDS_PER_HOUR;
        long minutes = (totalSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE;
        long seconds = totalSeconds % SECONDS_PER_MINUTE;
        StringBuilder text = new StringBuilder();
        if (hours > 0) {
            text.append(hours).append('h');
        }
        if (minutes > 0) {
            text.append(minutes).append('m');
        }
        if (seconds > 0 || text.length() == 0) {
            text.append(seconds).append('s');
        }
        return text.toString();
    }
}
