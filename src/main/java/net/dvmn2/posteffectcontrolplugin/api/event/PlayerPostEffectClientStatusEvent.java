package net.dvmn2.posteffectcontrolplugin.api.event;

import net.dvmn2.posteffectcontrolplugin.api.ClientState;
import net.dvmn2.posteffectcontrolplugin.api.ClientStatus;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Called on the main thread when the {@link ClientState} reported by a player's client mod changes (and
 * when the first status arrives). Status messages that keep the same state do not call it. It cannot be
 * cancelled. The text of the status comes from the client: treat it as untrusted and never parse it as
 * markup.
 */
public final class PlayerPostEffectClientStatusEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final ClientStatus status;
    private final @Nullable ClientStatus previous;

    /**
     * Creates the event.
     *
     * @param player   the player whose client reported
     * @param status   the new status
     * @param previous the previous status, or {@code null} for the first report
     */
    public PlayerPostEffectClientStatusEvent(Player player, ClientStatus status, @Nullable ClientStatus previous) {
        super(player);
        this.status = status;
        this.previous = previous;
    }

    /**
     * Returns the new status.
     */
    public ClientStatus getStatus() {
        return status;
    }

    /**
     * Returns the previous status, or {@code null} when this is the first report of the player.
     */
    public @Nullable ClientStatus getPreviousStatus() {
        return previous;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
