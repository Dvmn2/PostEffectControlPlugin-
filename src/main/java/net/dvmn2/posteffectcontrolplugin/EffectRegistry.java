package net.dvmn2.posteffectcontrolplugin;

import net.dvmn2.posteffectcontrolplugin.model.EffectDef;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef.ParamDef;
import net.dvmn2.posteffectcontrolplugin.util.Values;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Immutable index of built-in effects, presets and layer priorities, built from config.yml.
 * <p>
 * Effects from resource packs are not stored here: the server knows nothing about the client's packs. Their
 * id {@code namespace:path} is accepted by syntax ({@link #isCustomId}); the description (parameters and
 * defaults) comes from the list the client sends.
 */
public final class EffectRegistry {

    public static final int MIN_PRIORITY = -1000;
    public static final int MAX_PRIORITY = 1000;

    /**
     * Longest pack effect id; it must match the client's limit because ids appear in layer keys and strings.
     */
    public static final int MAX_CUSTOM_ID_LENGTH = 80;

    private static final Pattern SHORT_ID = Pattern.compile("[a-z0-9_]{1,24}");
    private static final Pattern CUSTOM_ID = Pattern.compile("[a-z0-9_.-]{1,40}:[a-z0-9_./-]{1,70}");
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]{1,40}");

    /**
     * One layer of a preset; {@code params} are keyed by name or pN.
     */
    public record PresetLayer(String effectId, float intensity, @Nullable Integer color, Map<String, Float> params) {

        public PresetLayer {
            params = Map.copyOf(params);
        }
    }

    /**
     * A named group of layers.
     */
    public record Preset(String id, String displayName, List<PresetLayer> layers) {

        public Preset {
            layers = List.copyOf(layers);
        }
    }

    private final Map<String, EffectDef> builtins;
    private final Map<String, Preset> presets;
    private final Map<String, Integer> priorities;

    private EffectRegistry(Map<String, EffectDef> builtins, Map<String, Preset> presets,
                           Map<String, Integer> priorities) {
        this.builtins = Collections.unmodifiableMap(builtins);
        this.presets = Collections.unmodifiableMap(presets);
        this.priorities = Collections.unmodifiableMap(priorities);
    }

    /**
     * Builds the registry from the config. Invalid entries are skipped with a warning.
     */
    public static EffectRegistry parse(ConfigurationSection config, Logger logger) {
        Map<String, EffectDef> builtins = builtinEffects();
        Map<String, Preset> presets = parsePresets(config, builtins, logger);
        Map<String, Integer> priorities = parsePriorities(config, logger);
        return new EffectRegistry(builtins, presets, priorities);
    }

    /**
     * Whether the text is the id of an effect from a resource pack.
     */
    public static boolean isCustomId(String id) {
        return id.length() <= MAX_CUSTOM_ID_LENGTH && CUSTOM_ID.matcher(id).matches() && !id.startsWith("minecraft:");
    }

    /**
     * Whether the text can be used as a key of {@code resource-packs}: a namespace or a full effect id.
     */
    public static boolean isValidBindingId(String id) {
        return NAMESPACE.matcher(id).matches() || isCustomId(id);
    }

    /**
     * Finds a built-in effect by short name; null for pack effects.
     */
    public @Nullable EffectDef findBuiltin(String id) {
        return builtins.get(id.toLowerCase(Locale.ROOT));
    }

    public @Nullable Preset findPreset(String id) {
        return presets.get(id.toLowerCase(Locale.ROOT));
    }

    /**
     * Returns the layer priority of an effect (0 when not configured); a higher value is drawn later, on top.
     */
    public int getPriority(String effectId) {
        return priorities.getOrDefault(effectId.toLowerCase(Locale.ROOT), 0);
    }

    public List<String> getBuiltinIds() {
        return List.copyOf(builtins.keySet());
    }

    public List<String> getPresetIds() {
        return List.copyOf(presets.keySet());
    }

    /**
     * Returns the short names a command can give: built-in effects and presets.
     */
    public List<String> getGivableNames() {
        List<String> names = new ArrayList<>(builtins.keySet());
        names.addAll(presets.keySet());
        return names;
    }

    public int getBuiltinCount() {
        return builtins.size();
    }

    public int getPresetCount() {
        return presets.size();
    }

    private static Map<String, EffectDef> builtinEffects() {
        Map<String, EffectDef> map = new LinkedHashMap<>();
        add(map, "freeze", "Freeze", false, 0xA6D9FF,
                param("coverage", 0, 0.7f, 0f, 1f), param("blur", 1, 0.4f, 0f, 1f), param("tint", 2, 0.5f, 0f, 1f));
        add(map, "blur", "Blur", false, 0xFFFFFF, param("radius", 0, 6f, 0f, 24f));
        add(map, "grayscale", "Grayscale", false, 0xFFFFFF);
        add(map, "sepia", "Sepia", false, 0xFFFFFF);
        add(map, "invert", "Invert", false, 0xFFFFFF);
        add(map, "pixelate", "Pixelate", false, 0xFFFFFF, param("size", 0, 10f, 1f, 64f));
        add(map, "vignette", "Vignette", false, 0x000000,
                param("radius", 0, 0.35f, 0f, 1f), param("softness", 1, 0.6f, 0.05f, 1f));
        add(map, "wobble", "Wobble", false, 0xFFFFFF,
                param("amplitude", 0, 0.012f, 0f, 0.1f), param("frequency", 1, 14f, 1f, 60f),
                param("speed", 2, 2f, 0f, 10f));
        add(map, "chromatic", "Chromatic aberration", false, 0xFFFFFF, param("offset", 0, 0.012f, 0f, 0.1f));
        add(map, "glitch", "Glitch", true, 0xFFFFFF, param("amount", 0, 1f, 0f, 2f));
        add(map, "crt", "CRT", false, 0xFFFFFF, param("scanlines", 0, 0.8f, 0f, 1f));
        add(map, "heartbeat", "Heartbeat", false, 0xCC0000, param("bpm", 0, 80f, 30f, 200f));
        return map;
    }

    private static ParamDef param(String name, int index, float def, float min, float max) {
        return new ParamDef(name, index, def, min, max);
    }

    private static void add(Map<String, EffectDef> map, String id, String name, boolean flashing, int color,
                            ParamDef... params) {
        map.put(id, new EffectDef(id, false, name, flashing, false, 1f, color, List.of(params)));
    }

    private static Map<String, Preset> parsePresets(ConfigurationSection config, Map<String, EffectDef> builtins,
                                                    Logger logger) {
        Map<String, Preset> result = new LinkedHashMap<>();
        ConfigurationSection root = config.getConfigurationSection("presets");
        if (root == null) {
            return result;
        }
        for (String id : root.getKeys(false)) {
            String key = id.toLowerCase(Locale.ROOT);
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) {
                continue;
            }
            if (!SHORT_ID.matcher(key).matches()) {
                logger.warning("Preset '" + id
                        + "' skipped: the name must match [a-z0-9_] and be up to 24 characters.");
                continue;
            }
            if (builtins.containsKey(key)) {
                logger.warning("Preset '" + id + "' skipped: the name is the same as a built-in effect.");
                continue;
            }
            List<PresetLayer> layers = parseLayers(id, section, builtins, logger);
            if (layers.isEmpty()) {
                logger.warning("Preset '" + id + "' skipped: it has no valid layers.");
                continue;
            }
            result.put(key, new Preset(key, section.getString("display-name", id), layers));
        }
        return result;
    }

    private static List<PresetLayer> parseLayers(String preset, ConfigurationSection section,
                                                 Map<String, EffectDef> builtins, Logger logger) {
        List<PresetLayer> layers = new ArrayList<>();
        for (Map<?, ?> raw : section.getMapList("layers")) {
            Object effect = raw.get("effect");
            String effectId = effect == null ? "" : effect.toString().toLowerCase(Locale.ROOT);
            if (!builtins.containsKey(effectId) && !isCustomId(effectId)) {
                logger.warning("Preset '" + preset + "' has an unknown effect '" + effect + "'; layer skipped.");
                continue;
            }
            float intensity = raw.get("intensity") instanceof Number number
                    ? Values.clamp01(number.floatValue()) : 1f;
            Integer color = null;
            if (raw.get("color") != null) {
                try {
                    color = Values.parseColor(raw.get("color").toString());
                } catch (IllegalArgumentException ex) {
                    logger.warning("Preset '" + preset + "' has an invalid color '" + raw.get("color") + "'.");
                }
            }
            Map<String, Float> params = new HashMap<>();
            if (raw.get("params") instanceof Map<?, ?> rawParams) {
                for (Map.Entry<?, ?> entry : rawParams.entrySet()) {
                    if (entry.getValue() instanceof Number number && Float.isFinite(number.floatValue())) {
                        params.put(entry.getKey().toString().toLowerCase(Locale.ROOT), number.floatValue());
                    }
                }
            }
            layers.add(new PresetLayer(effectId, intensity, color, params));
        }
        return layers;
    }

    /**
     * Bukkit splits keys by '.', so ids with a dot in the namespace arrive as nested sections: all keys are
     * walked and the path is put back together.
     */
    private static Map<String, Integer> parsePriorities(ConfigurationSection config, Logger logger) {
        Map<String, Integer> result = new HashMap<>();
        ConfigurationSection root = config.getConfigurationSection("priorities");
        if (root == null) {
            return result;
        }
        for (String key : root.getKeys(true)) {
            Object value = root.get(key);
            if (value instanceof ConfigurationSection) {
                continue;
            }
            String id = key.toLowerCase(Locale.ROOT);
            if (!(value instanceof Number number)) {
                logger.warning("Priority of '" + key + "' must be a number; skipped.");
                continue;
            }
            if (!SHORT_ID.matcher(id).matches() && !isCustomId(id)) {
                logger.warning("Priority key '" + key + "' is not a valid effect id; skipped.");
                continue;
            }
            if (number.doubleValue() != Math.rint(number.doubleValue())
                    || number.intValue() < MIN_PRIORITY || number.intValue() > MAX_PRIORITY) {
                logger.warning("Priority of '" + key + "' must be an integer in " + MIN_PRIORITY + ".."
                        + MAX_PRIORITY + "; skipped.");
                continue;
            }
            result.put(id, number.intValue());
        }
        return result;
    }
}
