package net.dvmn2.posteffectcontrolplugin;

import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.api.PostEffectApi;
import net.dvmn2.posteffectcontrolplugin.model.ApplyResult;
import net.dvmn2.posteffectcontrolplugin.util.Durations;
import org.bukkit.entity.Player;

/**
 * Implementation of {@link PostEffectApi}.
 */
public final class PostEffectApiImpl implements PostEffectApi {

    private final EffectManager effects;
    private final SyncManager sync;

    public PostEffectApiImpl(EffectManager effects, SyncManager sync) {
        this.effects = effects;
        this.sync = sync;
    }

    @Override
    public boolean apply(Player player, String name, long durationMillis, ApplyOptions options) {
        long normalized = durationMillis < 0 ? Durations.INFINITE : Math.min(durationMillis, MAX_DURATION_MILLIS);
        ApplyResult result = effects.apply(player.getUniqueId(), name, normalized, options);
        if (result != ApplyResult.OK) {
            return false;
        }
        sync.sync(player, false);
        return true;
    }

    @Override
    public boolean remove(Player player, String name) {
        if (!effects.remove(player.getUniqueId(), name)) {
            return false;
        }
        sync.sync(player, false);
        return true;
    }

    @Override
    public void clear(Player player) {
        if (effects.clear(player.getUniqueId())) {
            sync.sync(player, false);
        }
    }

    @Override
    public boolean hasMod(Player player) {
        return SyncManager.hasMod(player);
    }
}
