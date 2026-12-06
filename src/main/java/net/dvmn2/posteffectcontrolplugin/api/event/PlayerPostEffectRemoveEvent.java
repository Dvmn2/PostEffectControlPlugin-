package net.dvmn2.posteffectcontrolplugin.api.event;

import net.dvmn2.posteffectcontrolplugin.api.EffectCause;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/**
 * Called on the main thread before a grant is removed from a player by the API or the command. Clearing all
 * effects of a player calls it once per grant. Cancelling it keeps the grant. Not called when a grant is
 * replaced by a new one (see {@link PlayerPostEffectApplyEvent#isReplacing()}) or when it expires (see
 * {@link PlayerPostEffectExpireEvent}). A handler must not grant or remove effects of the same player.
 */
public final class PlayerPostEffectRemoveEvent extends PlayerEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String name;
    private final EffectCause cause;

    private boolean cancelled;

    /**
     * Creates the event.
     *
     * @param player the player who loses the effect
     * @param name   effect or preset name (lowercase)
     * @param cause  what triggered the removal
     */
    public PlayerPostEffectRemoveEvent(Player player, String name, EffectCause cause) {
        super(player);
        this.name = name;
        this.cause = cause;
    }

    /**
     * Returns the effect or preset name (lowercase).
     */
    public String getName() {
        return name;
    }

    /**
     * Returns what triggered the removal.
     */
    public EffectCause getCause() {
        return cause;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
