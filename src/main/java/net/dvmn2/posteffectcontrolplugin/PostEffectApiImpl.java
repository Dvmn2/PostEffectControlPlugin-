package net.dvmn2.posteffectcontrolplugin;

import net.dvmn2.posteffectcontrolplugin.api.ActiveEffect;
import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.api.ApplyResult;
import net.dvmn2.posteffectcontrolplugin.api.ClientStatus;
import net.dvmn2.posteffectcontrolplugin.api.EffectCause;
import net.dvmn2.posteffectcontrolplugin.api.PostEffectApi;
import net.dvmn2.posteffectcontrolplugin.api.RemoveResult;
import net.dvmn2.posteffectcontrolplugin.model.Applied;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Implementation of {@link PostEffectApi}. Main thread only; the grants are owned by {@link EffectManager}, which
 * also calls the events.
 */
public final class PostEffectApiImpl implements PostEffectApi {

    private final EffectManager effects;
    private final SyncManager sync;
    private final Supplier<EffectRegistry> registry;

    public PostEffectApiImpl(EffectManager effects, SyncManager sync, Supplier<EffectRegistry> registry) {
        this.effects = effects;
        this.sync = sync;
        this.registry = registry;
    }

    @Override
    public ApplyResult apply(Player player, String name, long durationMillis, ApplyOptions options) {
        requireOnline(player);
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(options, "options");
        ApplyResult result = effects.apply(player, name, durationMillis, options, EffectCause.API);
        if (result == ApplyResult.OK) {
            sync.sync(player, false);
        }
        return result;
    }

    @Override
    public RemoveResult remove(Player player, String name) {
        requireOnline(player);
        Objects.requireNonNull(name, "name");
        RemoveResult result = effects.remove(player, name, EffectCause.API);
        if (result == RemoveResult.OK) {
            sync.sync(player, false);
        }
        return result;
    }

    @Override
    public int clear(Player player) {
        requireOnline(player);
        int removed = effects.clear(player, EffectCause.API);
        if (removed > 0) {
            sync.sync(player, false);
        }
        return removed;
    }

    @Override
    public boolean has(Player player, String name) {
        requireOnline(player);
        Objects.requireNonNull(name, "name");
        String key = name.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        for (Applied applied : effects.get(player.getUniqueId())) {
            if (applied.source().equals(key) && !applied.isExpired(now)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<ActiveEffect> getEffects(Player player) {
        requireOnline(player);
        long now = System.currentTimeMillis();
        List<ActiveEffect> result = new ArrayList<>();
        for (Applied applied : effects.get(player.getUniqueId())) {
            if (applied.isExpired(now)) {
                continue;
            }
            long remaining = applied.isInfinite() ? DURATION_INFINITE : applied.endMillis() - now;
            result.add(new ActiveEffect(applied.source(), remaining, applied.intensity(), applied.fadeInMs(),
                    applied.fadeOutMs(), applied.layers().size()));
        }
        return List.copyOf(result);
    }

    @Override
    public List<String> getEffectNames() {
        return List.copyOf(registry.get().getBuiltinIds());
    }

    @Override
    public List<String> getPresetNames() {
        return List.copyOf(registry.get().getPresetIds());
    }

    @Override
    public boolean hasMod(Player player) {
        requireOnline(player);
        return SyncManager.hasMod(player);
    }

    @Override
    public @Nullable ClientStatus getClientStatus(Player player) {
        requireOnline(player);
        return sync.getStatus(player.getUniqueId());
    }

    @Override
    public List<String> getPackEffects(Player player) {
        requireOnline(player);
        Map<String, EffectDef> reported = sync.getCaps(player.getUniqueId());
        return reported == null ? List.of() : List.copyOf(reported.keySet());
    }

    private static void requireOnline(Player player) {
        Objects.requireNonNull(player, "player");
        if (!player.isOnline()) {
            throw new IllegalArgumentException("Player is not online: " + player.getName());
        }
    }
}
