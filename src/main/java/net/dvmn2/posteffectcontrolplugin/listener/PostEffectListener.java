package net.dvmn2.posteffectcontrolplugin.listener;

import net.dvmn2.posteffectcontrolplugin.SyncManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;

/**
 * Connects player lifecycle events to {@link SyncManager}.
 */
public final class PostEffectListener implements Listener {

    private final SyncManager syncManager;

    public PostEffectListener(SyncManager syncManager) {
        this.syncManager = syncManager;
    }

    @EventHandler
    public void onRegisterChannel(PlayerRegisterChannelEvent event) {
        if (SyncManager.SYNC_CHANNEL.equals(event.getChannel())) {
            syncManager.onChannelRegistered(event.getPlayer());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        syncManager.scheduleModCheck(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        syncManager.onQuit(event.getPlayer().getUniqueId());
    }
}
