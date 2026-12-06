package net.dvmn2.posteffectcontrolplugin.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/**
 * Called on the main thread after a grant of an online player ran out and was removed. It cannot be
 * cancelled. Grants that expire while the player is offline do not call it.
 */
public final class PlayerPostEffectExpireEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String name;

    /**
     * Creates the event.
     *
     * @param player the player whose effect expired
     * @param name   effect or preset name (lowercase)
     */
    public PlayerPostEffectExpireEvent(Player player, String name) {
        super(player);
        this.name = name;
    }

    /**
     * Returns the effect or preset name (lowercase).
     */
    public String getName() {
        return name;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
