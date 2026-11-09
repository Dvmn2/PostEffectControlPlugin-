package net.dvmn2.posteffectcontrolplugin;

import net.dvmn2.posteffectcontrolplugin.model.Applied;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Optional integration with ResourceControlPlugin 2.0.0 or newer (softdepend).
 * <p>
 * If a pack is bound to a resource pack effect in {@code resource-packs} and the player does not have the
 * effect, the pack is given to the player temporarily through the ResourceControlPlugin API and taken away
 * when the effect is no longer needed. If the player already has the effect (the pack was installed by
 * hand or given through ResourceControlPlugin), nothing is done.
 * <p>
 * The API is called by reflection, so neither plugin needs the other at compile time and
 * PostEffectControlPlugin works without ResourceControlPlugin. Main thread only.
 */
public final class ResourceControlBridge {

    private static final String PLUGIN_NAME = "ResourceControlPlugin";
    private static final String API_CLASS = "net.dvmn2.resourcecontrolplugin.api.ResourceControlApi";

    /**
     * Duration of one temporary pack grant, milliseconds; while the effect is needed it is renewed early.
     */
    private static final long GRANT_MILLIS = 3_600_000L;
    private static final long REGRANT_BEFORE_MILLIS = 600_000L;

    private final PostEffectControlPlugin plugin;
    private final Supplier<PostEffectSettings> settings;
    private final EffectManager effects;
    private final Map<UUID, Map<String, Long>> granted = new HashMap<>();
    private final Set<String> warnedPacks = new HashSet<>();

    private @Nullable Object api;
    private @Nullable Method hasPack;
    private @Nullable Method packExists;
    private @Nullable Method grantTemporary;
    private @Nullable Method revokeTemporary;
    private boolean warnedBroken;

    public ResourceControlBridge(PostEffectControlPlugin plugin, Supplier<PostEffectSettings> settings,
                                 EffectManager effects) {
        this.plugin = plugin;
        this.settings = settings;
        this.effects = effects;
    }

    /**
     * Called after the settings were reloaded: pack warnings may be shown again.
     */
    public void onSettingsReloaded() {
        warnedPacks.clear();
    }

    /**
     * Returns the pack bound to an effect, or null when there is no binding or the integration is off.
     */
    public @Nullable String findPack(String effectId) {
        PostEffectSettings current = settings.get();
        return current.resourceControlIntegration() ? current.findPack(effectId) : null;
    }

    /**
     * Whether this bridge currently has packs given to the player.
     */
    public boolean hasGrants(UUID uuid) {
        return granted.containsKey(uuid);
    }

    /**
     * Brings the packs temporarily given to a player in line with their effects. Cheap; call often.
     *
     * @param clientCaps the effects the client reported, or null when it has not reported yet
     */
    public void ensure(Player player, @Nullable Map<String, EffectDef> clientCaps) {
        UUID uuid = player.getUniqueId();
        PostEffectSettings current = settings.get();
        Map<String, Long> mine = granted.get(uuid);
        if ((!current.resourceControlIntegration() || current.resourcePacks().isEmpty()) && mine == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Set<String> needed = findNeededPacks(uuid, clientCaps, mine, now);
        if ((!needed.isEmpty() || mine != null) && !connect()) {
            return;
        }
        if (!needed.isEmpty()) {
            if (mine == null) {
                mine = granted.computeIfAbsent(uuid, key -> new HashMap<>());
            }
            grantNeeded(player, needed, mine, now);
        }
        if (mine != null) {
            revokeUnneeded(player, needed, mine);
            if (mine.isEmpty()) {
                granted.remove(uuid);
            }
        }
    }

    /**
     * Forgets a player who left: ResourceControlPlugin drops temporary grants by itself.
     */
    public void forget(UUID uuid) {
        granted.remove(uuid);
    }

    /**
     * A pack is needed when the effect is granted and the client either does not have it yet or the pack was
     * given by us (otherwise it would be taken back right after it loaded).
     */
    private Set<String> findNeededPacks(UUID uuid, @Nullable Map<String, EffectDef> clientCaps,
                                        @Nullable Map<String, Long> mine, long now) {
        Set<String> needed = new LinkedHashSet<>();
        if (!settings.get().resourceControlIntegration()) {
            return needed;
        }
        for (Applied applied : effects.get(uuid)) {
            if (applied.isExpired(now)) {
                continue;
            }
            for (Applied.Layer layer : applied.layers()) {
                if (!EffectRegistry.isCustomId(layer.effectId())) {
                    continue;
                }
                String pack = findPack(layer.effectId());
                if (pack == null) {
                    continue;
                }
                boolean clientHas = clientCaps != null && clientCaps.containsKey(layer.effectId());
                if (!clientHas || (mine != null && mine.containsKey(pack))) {
                    needed.add(pack);
                }
            }
        }
        return needed;
    }

    private void grantNeeded(Player player, Set<String> needed, Map<String, Long> mine, long now) {
        for (String pack : needed) {
            if (!call(packExists, pack)) {
                if (warnedPacks.add(pack)) {
                    plugin.getLogger().warning("ResourceControlPlugin has no pack '" + pack
                            + "' (config.yml: resource-packs).");
                }
                continue;
            }
            Long expiry = mine.get(pack);
            boolean has = call(hasPack, player, pack);
            if (!has || (expiry != null && expiry - now < REGRANT_BEFORE_MILLIS)) {
                if (call(grantTemporary, player, pack, GRANT_MILLIS)) {
                    mine.put(pack, now + GRANT_MILLIS);
                }
            }
        }
    }

    private void revokeUnneeded(Player player, Set<String> needed, Map<String, Long> mine) {
        Iterator<String> iterator = mine.keySet().iterator();
        while (iterator.hasNext()) {
            String pack = iterator.next();
            if (!needed.contains(pack)) {
                call(revokeTemporary, player, pack);
                iterator.remove();
            }
        }
    }

    @SuppressWarnings("unchecked")
    private boolean connect() {
        Plugin resourceControl = Bukkit.getPluginManager().getPlugin(PLUGIN_NAME);
        if (resourceControl == null || !resourceControl.isEnabled()) {
            api = null;
            return false;
        }
        if (api != null) {
            return true;
        }
        try {
            Class<?> type = Class.forName(API_CLASS, true, resourceControl.getClass().getClassLoader());
            RegisteredServiceProvider<?> registration =
                    Bukkit.getServicesManager().getRegistration((Class<Object>) type);
            if (registration == null) {
                return false;
            }
            Object provider = registration.getProvider();
            hasPack = type.getMethod("hasPack", Player.class, String.class);
            packExists = type.getMethod("packExists", String.class);
            grantTemporary = type.getMethod("grantTemporary", Player.class, String.class, long.class);
            revokeTemporary = type.getMethod("revokeTemporary", Player.class, String.class);
            api = provider;
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            if (!warnedBroken) {
                warnedBroken = true;
                plugin.getLogger().warning("Could not connect to the ResourceControlPlugin API "
                        + "(version 2.0.0 or newer is required): " + ex);
            }
            api = null;
            return false;
        }
    }

    private boolean call(@Nullable Method method, Object... args) {
        if (method == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(method.invoke(api, args));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().warning("ResourceControlPlugin API call failed: " + ex);
            return false;
        }
    }
}
