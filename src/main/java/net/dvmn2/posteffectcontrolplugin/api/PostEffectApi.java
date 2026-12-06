package net.dvmn2.posteffectcontrolplugin.api;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Public API of PostEffectControlPlugin. Obtain it from the Bukkit services manager:
 * <pre>{@code
 * PostEffectApi api = Bukkit.getServicesManager().load(PostEffectApi.class);
 * }</pre>
 * All methods must be called from the main server thread. Arguments must not be null; a {@code null}
 * argument causes a {@link NullPointerException}. Every method that takes a player requires an online
 * player and throws {@link IllegalArgumentException} for an offline one.
 * <p>
 * Changes made through this API (and through the command) are announced with the events of
 * {@code net.dvmn2.posteffectcontrolplugin.api.event}.
 */
public interface PostEffectApi {

    /**
     * Duration meaning "never expires".
     */
    long DURATION_INFINITE = -1L;

    /**
     * Longest finite duration (31 days); longer values are clamped.
     */
    long MAX_DURATION_MILLIS = 31L * 24L * 60L * 60L * 1000L;

    /**
     * Grants an effect or a preset. Granting the same name again replaces the earlier grant.
     *
     * @param player         online player
     * @param name           built-in effect name, preset name or a resource pack effect id
     *                       ({@code namespace:path}); case is ignored
     * @param durationMillis duration in milliseconds, or {@link #DURATION_INFINITE} (any negative value);
     *                       clamped to {@link #MAX_DURATION_MILLIS}
     * @param options        optional parameters
     * @return {@link ApplyResult#OK} when granted, otherwise the reason why not
     * @throws IllegalArgumentException when the player is not online
     */
    ApplyResult apply(Player player, String name, long durationMillis, ApplyOptions options);

    /**
     * Grants an effect or a preset with default options.
     *
     * @see #apply(Player, String, long, ApplyOptions)
     */
    default ApplyResult apply(Player player, String name, long durationMillis) {
        return apply(player, name, durationMillis, ApplyOptions.defaults());
    }

    /**
     * Removes a grant.
     *
     * @param player online player
     * @param name   effect or preset name the player was given; case is ignored
     * @return {@link RemoveResult#OK} when removed, otherwise the reason why not
     * @throws IllegalArgumentException when the player is not online
     */
    RemoveResult remove(Player player, String name);

    /**
     * Removes every grant of the player. Each grant is removed separately, so each one can be cancelled by
     * a handler of the remove event.
     *
     * @param player online player
     * @return number of grants removed
     * @throws IllegalArgumentException when the player is not online
     */
    int clear(Player player);

    /**
     * Whether the player has an active grant with this name.
     *
     * @param player online player
     * @param name   effect or preset name; case is ignored
     * @throws IllegalArgumentException when the player is not online
     */
    boolean has(Player player, String name);

    /**
     * Returns the player's active grants in grant order (the last one is on top).
     *
     * @param player online player
     * @return an immutable list, empty when the player has no effects
     * @throws IllegalArgumentException when the player is not online
     */
    List<ActiveEffect> getEffects(Player player);

    /**
     * Returns the names of the built-in effects.
     *
     * @return an immutable list
     */
    List<String> getEffectNames();

    /**
     * Returns the names of the presets from {@code config.yml}.
     *
     * @return an immutable list
     */
    List<String> getPresetNames();

    /**
     * Whether the player's client has the PostEffectControl mod.
     *
     * @param player online player
     * @throws IllegalArgumentException when the player is not online
     */
    boolean hasMod(Player player);

    /**
     * Returns the last status the player's client reported.
     *
     * @param player online player
     * @return the status, or {@code null} when the client has not reported yet (or has no mod)
     * @throws IllegalArgumentException when the player is not online
     */
    @Nullable ClientStatus getClientStatus(Player player);

    /**
     * Returns the ids of the resource pack effects the player's client reported.
     *
     * @param player online player
     * @return an immutable list, empty when the client has not reported yet (or has no mod)
     * @throws IllegalArgumentException when the player is not online
     */
    List<String> getPackEffects(Player player);
}
