package net.dvmn2.posteffectcontrolplugin;

import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.api.ApplyResult;
import net.dvmn2.posteffectcontrolplugin.api.EffectCause;
import net.dvmn2.posteffectcontrolplugin.api.RemoveResult;
import net.dvmn2.posteffectcontrolplugin.api.event.PlayerPostEffectApplyEvent;
import net.dvmn2.posteffectcontrolplugin.api.event.PlayerPostEffectExpireEvent;
import net.dvmn2.posteffectcontrolplugin.api.event.PlayerPostEffectRemoveEvent;
import net.dvmn2.posteffectcontrolplugin.model.Applied;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef;
import net.dvmn2.posteffectcontrolplugin.storage.EffectStore;
import net.dvmn2.posteffectcontrolplugin.util.Durations;
import net.dvmn2.posteffectcontrolplugin.util.Values;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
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
     * Grants an effect or a preset to an online player. Calls {@link PlayerPostEffectApplyEvent} before the
     * state changes.
     *
     * @param durationMs duration in milliseconds, {@link Durations#INFINITE} for never
     * @param cause      what triggered the grant
     */
    public ApplyResult apply(Player player, String name, long durationMs, ApplyOptions options,
                             EffectCause cause) {
        String key = name.toLowerCase(Locale.ROOT);
        EffectRegistry reg = registry.get();
        EffectRegistry.Preset preset = reg.findPreset(key);
        EffectDef def = reg.findBuiltin(key);
        if (preset == null && def == null && !EffectRegistry.isCustomId(key)) {
            return ApplyResult.UNKNOWN;
        }

        List<Applied.Layer> presetLayers = new ArrayList<>();
        if (preset != null) {
            addPresetLayers(presetLayers, reg, preset);
        }
        int layerCount = preset == null ? 1 : presetLayers.size();
        if (layerCount == 0) {
            return ApplyResult.UNKNOWN;
        }

        UUID uuid = player.getUniqueId();
        LinkedHashMap<String, Applied> existing = data.get(uuid);
        if (exceedsLayerLimit(existing, key, layerCount)) {
            return ApplyResult.LIMIT;
        }

        PlayerPostEffectApplyEvent event = new PlayerPostEffectApplyEvent(player, key, durationMs, options,
                existing != null && existing.containsKey(key), cause);
        if (!event.callEvent()) {
            return ApplyResult.CANCELLED;
        }
        ApplyOptions finalOptions = event.getOptions();
        List<Applied.Layer> layers = preset != null
                ? presetLayers
                : List.of(def != null ? builtinLayer(def, finalOptions) : customLayer(key, finalOptions));
        store(uuid, key, layers, finalOptions, event.getDurationMillis());
        return ApplyResult.OK;
    }

    /**
     * Removes one grant of an online player. Calls {@link PlayerPostEffectRemoveEvent} before the removal.
     *
     * @param cause what triggered the removal
     */
    public RemoveResult remove(Player player, String name, EffectCause cause) {
        String key = name.toLowerCase(Locale.ROOT);
        LinkedHashMap<String, Applied> grants = data.get(player.getUniqueId());
        if (grants == null || !grants.containsKey(key)) {
            return RemoveResult.NOT_FOUND;
        }
        if (!new PlayerPostEffectRemoveEvent(player, key, cause).callEvent()) {
            return RemoveResult.CANCELLED;
        }
        // A handler may have changed the grants, so look the grant up again.
        return removeGrant(player.getUniqueId(), key) ? RemoveResult.OK : RemoveResult.NOT_FOUND;
    }

    /**
     * Removes every grant of an online player, one by one (each removal can be cancelled).
     *
     * @param cause what triggered the removal
     * @return number of grants removed
     */
    public int clear(Player player, EffectCause cause) {
        LinkedHashMap<String, Applied> grants = data.get(player.getUniqueId());
        if (grants == null) {
            return 0;
        }
        int removed = 0;
        for (String key : List.copyOf(grants.keySet())) {
            if (remove(player, key, cause) == RemoveResult.OK) {
                removed++;
            }
        }
        return removed;
    }

    /**
     * Returns the grants of a player in grant order (the last one is on top).
     */
    public List<Applied> get(UUID uuid) {
        LinkedHashMap<String, Applied> grants = data.get(uuid);
        return grants == null ? List.of() : List.copyOf(grants.values());
    }

    /**
     * Removes expired grants and calls {@link PlayerPostEffectExpireEvent} for online players, after all
     * removals are done (handlers may change the grants).
     *
     * @return players that lost something
     */
    public Set<UUID> expire(long now) {
        Set<UUID> changed = new HashSet<>();
        List<ExpiredGrant> expired = new ArrayList<>();
        Iterator<Map.Entry<UUID, LinkedHashMap<String, Applied>>> iterator = data.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, LinkedHashMap<String, Applied>> entry = iterator.next();
            Iterator<Applied> grants = entry.getValue().values().iterator();
            while (grants.hasNext()) {
                Applied applied = grants.next();
                if (applied.isExpired(now)) {
                    grants.remove();
                    expired.add(new ExpiredGrant(entry.getKey(), applied.source()));
                    changed.add(entry.getKey());
                    dirty = true;
                }
            }
            if (entry.getValue().isEmpty()) {
                iterator.remove();
            }
        }
        for (ExpiredGrant grant : expired) {
            Player player = Bukkit.getPlayer(grant.uuid());
            if (player != null) {
                new PlayerPostEffectExpireEvent(player, grant.name()).callEvent();
            }
        }
        return changed;
    }

    private boolean exceedsLayerLimit(@Nullable Map<String, Applied> grants, String key, int adding) {
        int others = 0;
        if (grants != null) {
            for (Applied other : grants.values()) {
                if (!other.source().equals(key)) {
                    others += other.layers().size();
                }
            }
        }
        return others + adding > settings.get().maxLayersPerPlayer();
    }

    private void store(UUID uuid, String key, List<Applied.Layer> layers, ApplyOptions options, long durationMs) {
        PostEffectSettings current = settings.get();
        int fadeIn = options.fadeInMs() != null ? options.fadeInMs() : current.defaultFadeInMs();
        int fadeOut = options.fadeOutMs() != null ? options.fadeOutMs() : current.defaultFadeOutMs();
        float intensity = options.intensity() != null ? options.intensity() : 1f;
        long end = durationMs < 0 ? Durations.INFINITE : System.currentTimeMillis() + durationMs;

        LinkedHashMap<String, Applied> grants = data.computeIfAbsent(uuid, k -> new LinkedHashMap<>());
        // Granting again moves the grant to the end, which is the top layer.
        grants.remove(key);
        grants.put(key, new Applied(key, layers, intensity, end, fadeIn, fadeOut));
        dirty = true;
    }

    private boolean removeGrant(UUID uuid, String key) {
        LinkedHashMap<String, Applied> grants = data.get(uuid);
        if (grants == null || grants.remove(key) == null) {
            return false;
        }
        if (grants.isEmpty()) {
            data.remove(uuid);
        }
        dirty = true;
        return true;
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

    private static Applied.Layer customLayer(String id, ApplyOptions options) {
        Integer color = options.color();
        return rawLayer(id, 1f, color == null ? Applied.COLOR_UNSET : color, options.paramsByIndex(),
                options.paramsByName());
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
        int index = Values.parseParamIndex(lower);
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
            int parsed = Values.parseParamIndex(name);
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

    private record ExpiredGrant(UUID uuid, String name) {
    }
}
