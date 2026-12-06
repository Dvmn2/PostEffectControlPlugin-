package net.dvmn2.posteffectcontrolplugin.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/**
 * Called on the main thread when a player's client registers the channel of the PostEffectControl mod,
 * before the plugin sends the player's current layers. It cannot be cancelled. Effects granted by a handler
 * are included in that first message.
 */
public final class PlayerPostEffectModDetectedEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    /**
     * Creates the event.
     *
     * @param player the player whose client has the mod
     */
    public PlayerPostEffectModDetectedEvent(Player player) {
        super(player);
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
