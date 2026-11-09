package net.dvmn2.posteffectcontrolplugin.util;

import java.util.Locale;

/**
 * Number formatting helpers for player-visible text.
 */
public final class Format {

    private Format() {
    }

    /**
     * Formats a number with a fixed count of decimals, independent of the server locale.
     */
    public static String fixed(double value, int decimals) {
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }
}
