package net.dvmn2.posteffectcontrolplugin;

import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.model.Applied;
import net.dvmn2.posteffectcontrolplugin.model.ApplyResult;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef;
import net.dvmn2.posteffectcontrolplugin.storage.EffectStore;
import net.dvmn2.posteffectcontrolplugin.util.Durations;
import net.dvmn2.posteffectcontrolplugin.util.Values;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Owns the effects granted to each player (offline ones too), works out expiry and saves them to
 * effects.yml. Main thread only; disk writes happen asynchronously.
 */
public final class EffectManager {

    /**
     * Period of the flush of unsaved changes, ticks (30 seconds).
     */
    private static final long FLUSH_INTERVAL_TICKS = 600L;
    private static final int PARAM_NAME_LENGTH = 2;

    private final PostEffectControlPlugin plugin;
    private final Supplier<PostEffectSettings> settings;
    private final Supplier<EffectRegistry> registry;
    private final EffectStore store;
    private final Map<UUID, LinkedHashMap<String, Applied>> data = new HashMap<>();

    private @Nullable BukkitTask flushTask;
    private boolean dirty;
    private long sequence;

    public EffectManager(PostEffectControlPlugin plugin, Supplier<PostEffectSettings> settings,
                         Supplier<EffectRegistry> registry) {
        this.plugin = plugin;
        this.settings = settings;
        this.registry = registry;
        this.store = new EffectStore(plugin.getDataFolder(), plugin.getLogger());
    }

    /**
     * Loads grants from disk, replacing the in-memory state.
     */
    public void load() {
        data.clear();
        EffectRegistry current = registry.get();
        data.putAll(store.load(System.currentTimeMillis(),
                id -> current.findBuiltin(id) != null || EffectRegistry.isCustomId(id)));
        dirty = false;
    }

    /**
     * Starts the periodic flush of unsaved changes.
     */
    public void start() {
        flushTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flushAsync,
                FLUSH_INTERVAL_TICKS, FLUSH_INTERVAL_TICKS);
    }

    /**
     * Stops the flush task and writes unsaved changes synchronously.
     */
    public void shutdown() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
        flushNow();
    }

    /**
     * Writes unsaved changes, then re-reads the file (hand edits).
     */
    public void reload() {
        flushNow();
        load();
    }

    /**
     * Grants an effect or a preset to a player.
     *
     * @param durationMs duration in milliseconds, {@link Durations#INFINITE} for never
     */
    public ApplyResult apply(UUID uuid, String name, long durationMs, ApplyOptions options) {
        String key = name.toLowerCase(Locale.ROOT);
        EffectRegistry reg = registry.get();
        EffectRegistry.Preset preset = reg.findPreset(key);
        EffectDef def = reg.findBuiltin(key);
        boolean custom = def == null && preset == null && EffectRegistry.isCustomId(key);
        if (preset == null && def == null && !custom) {
            return ApplyResult.UNKNOWN;
        }

        List<Applied.Layer> layers = new ArrayList<>();
        if (preset != null) {
            addPresetLayers(layers, reg, preset);
        } else if (def != null) {
            layers.add(builtinLayer(def, options));
        } else {
            Integer color = options.color();
            layers.add(rawLayer(key, 1f, color == null ? Applied.COLOR_UNSET : color,
                    options.paramsByIndex(), options.paramsByName()));
        }
        if (layers.isEmpty()) {
            return ApplyResult.UNKNOWN;
        }

        LinkedHashMap<String, Applied> grants = data.computeIfAbsent(uuid, k -> new LinkedHashMap<>());
        int others = 0;
        for (Applied other : grants.values()) {
            if (!other.source().equals(key)) {
                others += other.layers().size();
            }
        }
        PostEffectSettings current = settings.get();
        if (others + layers.size() > current.maxLayersPerPlayer()) {
            return ApplyResult.LIMIT;
        }

        int fadeIn = options.fadeInMs() != null ? options.fadeInMs() : current.defaultFadeInMs();
        int fadeOut = options.fadeOutMs() != null ? options.fadeOutMs() : current.defaultFadeOutMs();
        float intensity = options.intensity() != null ? options.intensity() : 1f;
        long clamped = durationMs < 0 ? Durations.INFINITE : Math.min(durationMs, Durations.MAX_MILLIS);
        long end = clamped < 0 ? Durations.INFINITE : System.currentTimeMillis() + clamped;

        // Granting again moves the grant to the end, which is the top layer.
        grants.remove(key);
        grants.put(key, new Applied(key, layers, intensity, end, fadeIn, fadeOut));
        dirty = true;
        return ApplyResult.OK;
    }

    /**
     * Removes one grant; returns false when the player had none with this name.
     */
    public boolean remove(UUID uuid, String name) {
        LinkedHashMap<String, Applied> grants = data.get(uuid);
        if (grants == null || grants.remove(name.toLowerCase(Locale.ROOT)) == null) {
            return false;
        }
        if (grants.isEmpty()) {
            data.remove(uuid);
        }
        dirty = true;
        return true;
    }

    /**
     * Removes every grant of a player; returns false when there was none.
     */
    public boolean clear(UUID uuid) {
        LinkedHashMap<String, Applied> grants = data.remove(uuid);
        if (grants == null || grants.isEmpty()) {
            return false;
        }
        dirty = true;
        return true;
    }

    /**
     * Returns the grants of a player in grant order (the last one is on top).
     */
    public List<Applied> get(UUID uuid) {
        LinkedHashMap<String, Applied> grants = data.get(uuid);
        return grants == null ? List.of() : List.copyOf(grants.values());
    }

    /**
     * Removes expired grants.
     *
     * @return players that lost something
     */
    public Set<UUID> expire(long now) {
        Set<UUID> changed = new HashSet<>();
        Iterator<Map.Entry<UUID, LinkedHashMap<String, Applied>>> iterator = data.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, LinkedHashMap<String, Applied>> entry = iterator.next();
            if (entry.getValue().values().removeIf(applied -> applied.isExpired(now))) {
                changed.add(entry.getKey());
                dirty = true;
            }
            if (entry.getValue().isEmpty()) {
                iterator.remove();
            }
        }
        return changed;
    }

    private void addPresetLayers(List<Applied.Layer> layers, EffectRegistry reg, EffectRegistry.Preset preset) {
        for (EffectRegistry.PresetLayer presetLayer : preset.layers()) {
            EffectDef layerDef = reg.findBuiltin(presetLayer.effectId());
            Integer color = presetLayer.color();
            if (layerDef != null) {
                float[] params = layerDef.defaultParams();
                for (Map.Entry<String, Float> entry : presetLayer.params().entrySet()) {
                    setParam(layerDef, params, entry.getKey(), entry.getValue());
                }
                layers.add(new Applied.Layer(layerDef.id(), presetLayer.intensity() * layerDef.defaultIntensity(),
                        color != null ? color : layerDef.defaultColor(), params, Map.of()));
            } else if (EffectRegistry.isCustomId(presetLayer.effectId())) {
                layers.add(rawLayer(presetLayer.effectId(), presetLayer.intensity(),
                        color != null ? color : Applied.COLOR_UNSET, Map.of(), presetLayer.params()));
            }
        }
    }

    private static Applied.Layer builtinLayer(EffectDef def, ApplyOptions options) {
        float[] params = def.defaultParams();
        for (Map.Entry<Integer, Float> entry : options.paramsByIndex().entrySet()) {
            setParam(def, params, "p" + entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, Float> entry : options.paramsByName().entrySet()) {
            setParam(def, params, entry.getKey(), entry.getValue());
        }
        Integer color = options.color();
        return new Applied.Layer(def.id(), def.defaultIntensity(), color != null ? color : def.defaultColor(),
                params, Map.of());
    }

    /**
     * A layer of a pack effect: the server does not know the defaults, so unset values stay "empty" (NaN and
     * {@link Applied#COLOR_UNSET}) and parameters given by name are kept until sending. Keys like pN go to
     * the parameter array right away.
     */
    private static Applied.Layer rawLayer(String id, float intensity, int color, Map<Integer, Float> byIndex,
                                          Map<String, Float> byName) {
        float[] params = Applied.unsetParams();
        Map<String, Float> named = new LinkedHashMap<>();
        for (Map.Entry<Integer, Float> entry : byIndex.entrySet()) {
            params[entry.getKey()] = entry.getValue();
        }
        for (Map.Entry<String, Float> entry : byName.entrySet()) {
            putNamedOrIndexed(params, named, entry.getKey(), entry.getValue());
        }
        return new Applied.Layer(id, Values.clamp01(intensity), color, params, named);
    }

    private static void putNamedOrIndexed(float[] params, Map<String, Float> named, String name, float value) {
        String lower = name.toLowerCase(Locale.ROOT);
        int index = parseIndexName(lower);
        if (index >= 0 && index < params.length) {
            params[index] = value;
        } else {
            named.put(lower, value);
        }
    }

    private static void setParam(EffectDef def, float[] params, String name, float value) {
        int index = -1;
        EffectDef.ParamDef param = def.findParam(name);
        if (param != null) {
            index = param.index();
        } else {
            int parsed = parseIndexName(name);
            if (parsed >= 0) {
                index = parsed;
                param = def.findParamByIndex(index);
            }
        }
        if (index < 0 || index >= EffectDef.PARAM_COUNT) {
            return;
        }
        params[index] = param != null ? Math.max(param.min(), Math.min(param.max(), value)) : value;
    }

    /**
     * Returns N for a name like {@code pN}, otherwise -1.
     */
    private static int parseIndexName(String name) {
        if (name.length() == PARAM_NAME_LENGTH && name.charAt(0) == 'p' && Character.isDigit(name.charAt(1))) {
            return name.charAt(1) - '0';
        }
        return -1;
    }

    private void flushAsync() {
        if (!dirty) {
            return;
        }
        dirty = false;
        long current = ++sequence;
        String content = store.serialize(snapshot());
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> store.write(current, content));
    }

    private void flushNow() {
        if (!dirty) {
            return;
        }
        dirty = false;
        long current = ++sequence;
        store.write(current, store.serialize(snapshot()));
    }

    private Map<UUID, List<Applied>> snapshot() {
        Map<UUID, List<Applied>> copy = new HashMap<>();
        data.forEach((uuid, grants) -> copy.put(uuid, List.copyOf(grants.values())));
        return copy;
    }
}
