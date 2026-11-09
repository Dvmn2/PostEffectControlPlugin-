package net.dvmn2.posteffectcontrolplugin.api;

import org.bukkit.entity.Player;

/**
 * Public API of PostEffectControlPlugin. Obtain it from the Bukkit services manager:
 * <pre>{@code
 * PostEffectApi api = Bukkit.getServicesManager().load(PostEffectApi.class);
 * }</pre>
 * All methods must be called from the main server thread. Arguments must not be null.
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
     * @param name           built-in effect name, preset name or a resource pack effect id ({@code namespace:path})
     * @param durationMillis duration in milliseconds, or {@link #DURATION_INFINITE}; clamped to
     *                       {@link #MAX_DURATION_MILLIS}
     * @param options        optional parameters
     * @return false when the name is unknown or the player's layer limit would be exceeded
     */
    boolean apply(Player player, String name, long durationMillis, ApplyOptions options);

    /**
     * Grants an effect or a preset with default options.
     *
     * @see #apply(Player, String, long, ApplyOptions)
     */
    default boolean apply(Player player, String name, long durationMillis) {
        return apply(player, name, durationMillis, ApplyOptions.defaults());
    }

    /**
     * Removes a grant.
     *
     * @return false when the player had no such grant
     */
    boolean remove(Player player, String name);

    /**
     * Removes every grant of the player.
     */
    void clear(Player player);

    /**
     * Whether the player's client has the PostEffectControl mod.
     */
    boolean hasMod(Player player);
}
