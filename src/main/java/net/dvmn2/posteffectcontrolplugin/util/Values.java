package net.dvmn2.posteffectcontrolplugin.util;

/**
 * Small helpers for effect values.
 */
public final class Values {

    private static final int RGB_MASK = 0xFFFFFF;
    private static final int HEX_RADIX = 16;
    private static final int HEX_COLOR_LENGTH = 6;

    private Values() {
    }

    /**
     * Clamps into 0..1; NaN becomes 0.
     */
    public static float clamp01(float value) {
        if (Float.isNaN(value)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, value));
    }

    /**
     * Parses {@code #rrggbb}, {@code rrggbb} or {@code 0xrrggbb}.
     *
     * @throws IllegalArgumentException when the text is not a 6-digit hex color
     */
    public static int parseColor(String text) {
        String hex = text.trim();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        } else if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        if (hex.length() != HEX_COLOR_LENGTH) {
            throw new IllegalArgumentException(text);
        }
        return Integer.parseInt(hex, HEX_RADIX) & RGB_MASK;
    }
}
