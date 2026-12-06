package net.dvmn2.posteffectcontrolplugin.api.event;

import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.api.EffectCause;
import net.dvmn2.posteffectcontrolplugin.api.PostEffectApi;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

import java.util.Objects;

/**
 * Called on the main thread before an effect or a preset is granted to a player, after the name and the
 * layer limit were checked and before anything changes. Cancelling it makes the grant fail with
 * {@link net.dvmn2.posteffectcontrolplugin.api.ApplyResult#CANCELLED}.
 * <p>
 * A handler may change the duration and the options; the new values are used as they are set here (and
 * are clamped like the arguments of {@link PostEffectApi#apply}). For a preset the color and the parameters
 * of the options are ignored. A handler must not grant or remove effects of the same player.
 */
public final class PlayerPostEffectApplyEvent extends PlayerEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String name;
    private final boolean replacing;
    private final EffectCause cause;

    private long durationMillis;
    private ApplyOptions options;
    private boolean cancelled;

    /**
     * Creates the event.
     *
     * @param player         the player who receives the effect
     * @param name           effect or preset name (lowercase)
     * @param durationMillis requested duration in milliseconds; normalized like
     *                       {@link #setDurationMillis(long)}
     * @param options        requested options
     * @param replacing      whether the player already has a grant with this name
     * @param cause          what triggered the grant
     */
    public PlayerPostEffectApplyEvent(Player player, String name, long durationMillis, ApplyOptions options,
                                      boolean replacing, EffectCause cause) {
        super(player);
        this.name = name;
        this.durationMillis = normalize(durationMillis);
        this.options = options;
        this.replacing = replacing;
        this.cause = cause;
    }

    /**
     * Returns the effect or preset name (lowercase).
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the duration in milliseconds, or {@link PostEffectApi#DURATION_INFINITE}.
     */
    public long getDurationMillis() {
        return durationMillis;
    }

    /**
     * Sets the duration.
     *
     * @param durationMillis milliseconds; a negative value means {@link PostEffectApi#DURATION_INFINITE},
     *                       values above {@link PostEffectApi#MAX_DURATION_MILLIS} are clamped
     */
    public void setDurationMillis(long durationMillis) {
        this.durationMillis = normalize(durationMillis);
    }

    /**
     * Returns the options that will be used.
     */
    public ApplyOptions getOptions() {
        return options;
    }

    /**
     * Sets the options that will be used.
     *
     * @throws NullPointerException when {@code options} is null
     */
    public void setOptions(ApplyOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    /**
     * Whether the player already has a grant with this name, which this one will replace.
     */
    public boolean isReplacing() {
        return replacing;
    }

    /**
     * Returns what triggered the grant.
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

    private static long normalize(long millis) {
        return millis < 0 ? PostEffectApi.DURATION_INFINITE : Math.min(millis, PostEffectApi.MAX_DURATION_MILLIS);
    }
}
