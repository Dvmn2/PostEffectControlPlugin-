package net.dvmn2.posteffectcontrolplugin.model;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * One grant of an effect to a player: a single effect (one layer) or a preset (several layers). Granting
 * again with the same source replaces the previous grant.
 *
 * @param source    name the player was given: an effect id or a preset id
 * @param layers    layers drawn for this grant
 * @param intensity overall intensity, 0..1
 * @param endMillis wall-clock end time (epoch milliseconds) or -1 for "never"; wall-clock because grants
 *                  survive restarts
 * @param fadeInMs  fade-in time in milliseconds
 * @param fadeOutMs fade-out time in milliseconds
 */
public record Applied(String source, List<Layer> layers, float intensity, long endMillis, int fadeInMs,
                      int fadeOutMs) {

    /**
     * Color value meaning "not set": the client takes the default color from the effect description.
     */
    public static final int COLOR_UNSET = -1;

    /**
     * One layer: a concrete effect with parameters. {@code params} always has
     * {@link EffectDef#PARAM_COUNT} values.
     * <p>
     * Built-in effects are expanded into final values when granted. For pack effects only the client knows
     * the defaults, so unset values stay {@link #COLOR_UNSET} and NaN, and parameters given by name stay in
     * {@code named} until they are turned into indexes at send time using the client's description.
     */
    public record Layer(String effectId, float intensity, int color, float[] params, Map<String, Float> named) {

        public Layer {
            params = Arrays.copyOf(params, EffectDef.PARAM_COUNT);
            named = Map.copyOf(named);
        }

        @Override
        public float[] params() {
            return Arrays.copyOf(params, params.length);
        }
    }

    public Applied {
        layers = List.copyOf(layers);
    }

    /**
     * Returns an array of {@link EffectDef#PARAM_COUNT} NaN values ("not set").
     */
    public static float[] unsetParams() {
        float[] values = new float[EffectDef.PARAM_COUNT];
        Arrays.fill(values, Float.NaN);
        return values;
    }

    public boolean isInfinite() {
        return endMillis < 0;
    }

    public boolean isExpired(long now) {
        return endMillis >= 0 && now >= endMillis;
    }

    /**
     * Returns a text that changes whenever something the client must be told about changes (the remaining
     * time is not part of it).
     */
    public String toSignature() {
        StringBuilder text = new StringBuilder();
        text.append(source).append('|').append(intensity).append('|').append(endMillis)
                .append('|').append(fadeInMs).append('|').append(fadeOutMs);
        for (Layer layer : layers) {
            text.append('[').append(layer.effectId()).append(',').append(layer.intensity())
                    .append(',').append(layer.color());
            for (float param : layer.params()) {
                text.append(',').append(String.format(Locale.ROOT, "%.4f", param));
            }
            text.append(new TreeMap<>(layer.named())).append(']');
        }
        return text.toString();
    }
}
