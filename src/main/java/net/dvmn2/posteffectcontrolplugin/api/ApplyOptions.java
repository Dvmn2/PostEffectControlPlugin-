package net.dvmn2.posteffectcontrolplugin.api;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Optional parameters of a grant. A {@code null} component means "use the default of the effect or of the
 * config". For presets the color and parameters are ignored: they are set per layer in the config.
 * Values are clamped to their ranges on construction.
 *
 * @param intensity     overall intensity 0..1
 * @param color         RGB color (0..0xFFFFFF)
 * @param fadeInMs      fade-in time in milliseconds (0..{@link #MAX_FADE_MS})
 * @param fadeOutMs     fade-out time in milliseconds (0..{@link #MAX_FADE_MS})
 * @param paramsByIndex parameter values by index (0..{@link #PARAM_COUNT} - 1)
 * @param paramsByName  parameter values by the names from the effect description (see {@link #PARAM_NAME})
 */
public record ApplyOptions(
        @Nullable Float intensity,
        @Nullable Integer color,
        @Nullable Integer fadeInMs,
        @Nullable Integer fadeOutMs,
        Map<Integer, Float> paramsByIndex,
        Map<String, Float> paramsByName
) {

    public static final int MAX_FADE_MS = 60_000;
    public static final int PARAM_COUNT = 8;

    /**
     * Mask of the RGB part of a color.
     */
    public static final int RGB_MASK = 0xFFFFFF;

    /**
     * Valid parameter name: lowercase letters, digits and '_', 1 to 24 characters.
     */
    public static final Pattern PARAM_NAME = Pattern.compile("[a-z0-9_]{1,24}");

    public ApplyOptions {
        intensity = intensity == null || Float.isNaN(intensity) ? null : Math.max(0f, Math.min(1f, intensity));
        color = color == null ? null : color & RGB_MASK;
        fadeInMs = fadeInMs == null ? null : Math.max(0, Math.min(MAX_FADE_MS, fadeInMs));
        fadeOutMs = fadeOutMs == null ? null : Math.max(0, Math.min(MAX_FADE_MS, fadeOutMs));

        Map<Integer, Float> indexed = new HashMap<>();
        paramsByIndex.forEach((index, value) -> {
            if (index >= 0 && index < PARAM_COUNT && Float.isFinite(value)) {
                indexed.put(index, value);
            }
        });
        paramsByIndex = Map.copyOf(indexed);

        Map<String, Float> named = new HashMap<>();
        paramsByName.forEach((name, value) -> {
            if (PARAM_NAME.matcher(name).matches() && Float.isFinite(value)) {
                named.put(name, value);
            }
        });
        paramsByName = Map.copyOf(named);
    }

    /**
     * Returns options with every value left to defaults.
     */
    public static ApplyOptions defaults() {
        return new ApplyOptions(null, null, null, null, Map.of(), Map.of());
    }

    /**
     * Returns a copy with the overall intensity set (clamped to 0..1).
     */
    public ApplyOptions withIntensity(float value) {
        return new ApplyOptions(value, color, fadeInMs, fadeOutMs, paramsByIndex, paramsByName);
    }

    /**
     * Returns a copy with the color set; only the RGB bits are used.
     */
    public ApplyOptions withColor(int rgb) {
        return new ApplyOptions(intensity, rgb, fadeInMs, fadeOutMs, paramsByIndex, paramsByName);
    }

    /**
     * Returns a copy with the fade-in time set (clamped to 0..{@link #MAX_FADE_MS}).
     */
    public ApplyOptions withFadeInMs(int millis) {
        return new ApplyOptions(intensity, color, millis, fadeOutMs, paramsByIndex, paramsByName);
    }

    /**
     * Returns a copy with the fade-out time set (clamped to 0..{@link #MAX_FADE_MS}).
     */
    public ApplyOptions withFadeOutMs(int millis) {
        return new ApplyOptions(intensity, color, fadeInMs, millis, paramsByIndex, paramsByName);
    }

    /**
     * Returns a copy with one more parameter set by index. An index outside 0..{@link #PARAM_COUNT} - 1 or a
     * non-finite value is dropped.
     */
    public ApplyOptions withParam(int index, float value) {
        Map<Integer, Float> copy = new HashMap<>(paramsByIndex);
        copy.put(index, value);
        return new ApplyOptions(intensity, color, fadeInMs, fadeOutMs, copy, paramsByName);
    }

    /**
     * Returns a copy with one more parameter set by name. A name that does not match {@link #PARAM_NAME} or a
     * non-finite value is dropped.
     */
    public ApplyOptions withParam(String name, float value) {
        Map<String, Float> copy = new HashMap<>(paramsByName);
        copy.put(name, value);
        return new ApplyOptions(intensity, color, fadeInMs, fadeOutMs, paramsByIndex, copy);
    }
}
