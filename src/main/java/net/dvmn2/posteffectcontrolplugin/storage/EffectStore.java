package net.dvmn2.posteffectcontrolplugin.storage;

import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.model.Applied;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * Reads and writes {@code effects.yml}: the effects granted to players, including offline ones.
 * <pre>
 * version: 1
 * players:
 *   &lt;uuid&gt;:
 *     - source: nightmare
 *       intensity: 1.0
 *       end: 1767225600000      # epoch milliseconds, -1 = never
 *       fade-in: 600
 *       fade-out: 800
 *       layers:
 *         - effect: vignette
 *           intensity: 0.9
 *           color: 8060928      # -1 = not set
 *           params: [0.25, 0.7, .nan, .nan, .nan, .nan, .nan, .nan]
 *           named: { glow: 0.5 }
 * </pre>
 * The effect id is stored as a value (never as a key) because it may contain dots.
 */
public final class EffectStore {

    private static final int FORMAT_VERSION = 1;
    private static final String FILE_NAME = "effects.yml";

    private final File file;
    private final Logger logger;
    private final AtomicWriter writer;

    public EffectStore(File dataFolder, Logger logger) {
        this.file = new File(dataFolder, FILE_NAME);
        this.logger = logger;
        this.writer = new AtomicWriter(file.toPath(), logger);
    }

    /**
     * Loads grants. Expired grants and layers of unknown effects are dropped.
     *
     * @param now         current wall-clock time in milliseconds
     * @param knownEffect tells whether an effect id can still be used
     */
    public Map<UUID, LinkedHashMap<String, Applied>> load(long now, Predicate<String> knownEffect) {
        Map<UUID, LinkedHashMap<String, Applied>> result = new HashMap<>();
        if (!file.isFile()) {
            return result;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection players = yaml.getConfigurationSection("players");
        if (players == null) {
            return result;
        }
        for (String key : players.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                logger.warning("Entry '" + key + "' skipped in " + FILE_NAME + " (not a UUID).");
                continue;
            }
            LinkedHashMap<String, Applied> grants = new LinkedHashMap<>();
            for (Map<?, ?> raw : players.getMapList(key)) {
                Applied applied = readGrant(raw, now, knownEffect);
                if (applied != null) {
                    grants.put(applied.source(), applied);
                }
            }
            if (!grants.isEmpty()) {
                result.put(uuid, grants);
            }
        }
        return result;
    }

    /**
     * Builds the file content for a snapshot. Call on the main thread.
     */
    public String serialize(Map<UUID, ? extends Collection<Applied>> grants) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("version", FORMAT_VERSION);
        for (Map.Entry<UUID, ? extends Collection<Applied>> entry : grants.entrySet()) {
            List<Map<String, Object>> list = new ArrayList<>();
            for (Applied applied : entry.getValue()) {
                list.add(writeGrant(applied));
            }
            if (!list.isEmpty()) {
                yaml.set("players." + entry.getKey(), list);
            }
        }
        return yaml.saveToString();
    }

    /**
     * Writes a serialized snapshot; safe to call from any thread.
     */
    public void write(long sequence, String content) {
        writer.write(sequence, content);
    }

    private @Nullable Applied readGrant(Map<?, ?> raw, long now, Predicate<String> knownEffect) {
        Object sourceValue = raw.get("source");
        if (sourceValue == null) {
            return null;
        }
        String source = sourceValue.toString().toLowerCase(Locale.ROOT);
        long end = raw.get("end") instanceof Number number ? number.longValue() : -1L;
        if (end >= 0 && end <= now) {
            return null;
        }
        List<Applied.Layer> layers = new ArrayList<>();
        if (raw.get("layers") instanceof List<?> rawLayers) {
            for (Object rawLayer : rawLayers) {
                if (rawLayer instanceof Map<?, ?> map) {
                    Applied.Layer layer = readLayer(map, knownEffect);
                    if (layer != null) {
                        layers.add(layer);
                    }
                }
            }
        }
        if (layers.isEmpty()) {
            return null;
        }
        float intensity = raw.get("intensity") instanceof Number number ? number.floatValue() : 1f;
        int fadeIn = raw.get("fade-in") instanceof Number number ? Math.max(0, number.intValue()) : 0;
        int fadeOut = raw.get("fade-out") instanceof Number number ? Math.max(0, number.intValue()) : 0;
        return new Applied(source, layers, intensity, end, fadeIn, fadeOut);
    }

    private @Nullable Applied.Layer readLayer(Map<?, ?> raw, Predicate<String> knownEffect) {
        Object id = raw.get("effect");
        if (id == null) {
            return null;
        }
        String effectId = id.toString().toLowerCase(Locale.ROOT);
        if (!knownEffect.test(effectId)) {
            return null;
        }
        float[] params = Applied.unsetParams();
        if (raw.get("params") instanceof List<?> list) {
            for (int i = 0; i < Math.min(list.size(), params.length); i++) {
                if (list.get(i) instanceof Number number && Float.isFinite(number.floatValue())) {
                    params[i] = number.floatValue();
                }
            }
        }
        Map<String, Float> named = new LinkedHashMap<>();
        if (raw.get("named") instanceof Map<?, ?> rawNamed) {
            for (Map.Entry<?, ?> entry : rawNamed.entrySet()) {
                if (entry.getValue() instanceof Number number && Float.isFinite(number.floatValue())) {
                    named.put(entry.getKey().toString().toLowerCase(Locale.ROOT), number.floatValue());
                }
            }
        }
        int color = Applied.COLOR_UNSET;
        if (raw.get("color") instanceof Number number && number.intValue() >= 0) {
            color = number.intValue() & ApplyOptions.RGB_MASK;
        }
        float intensity = raw.get("intensity") instanceof Number number ? number.floatValue() : 1f;
        return new Applied.Layer(effectId, intensity, color, params, named);
    }

    private static Map<String, Object> writeGrant(Applied applied) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("source", applied.source());
        map.put("intensity", (double) applied.intensity());
        map.put("end", applied.endMillis());
        map.put("fade-in", applied.fadeInMs());
        map.put("fade-out", applied.fadeOutMs());
        List<Map<String, Object>> layers = new ArrayList<>();
        for (Applied.Layer layer : applied.layers()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("effect", layer.effectId());
            entry.put("intensity", (double) layer.intensity());
            entry.put("color", layer.color());
            List<Double> params = new ArrayList<>();
            for (float param : layer.params()) {
                params.add((double) param);
            }
            entry.put("params", params);
            if (!layer.named().isEmpty()) {
                Map<String, Double> named = new LinkedHashMap<>();
                layer.named().forEach((name, value) -> named.put(name, (double) value));
                entry.put("named", named);
            }
            layers.add(entry);
        }
        map.put("layers", layers);
        return map;
    }
}
