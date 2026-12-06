package net.dvmn2.posteffectcontrolplugin;

import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.api.ClientState;
import net.dvmn2.posteffectcontrolplugin.api.ClientStatus;
import net.dvmn2.posteffectcontrolplugin.api.event.PlayerPostEffectClientStatusEvent;
import net.dvmn2.posteffectcontrolplugin.api.event.PlayerPostEffectModDetectedEvent;
import net.dvmn2.posteffectcontrolplugin.model.Applied;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef.ParamDef;
import net.dvmn2.posteffectcontrolplugin.util.Values;
import net.dvmn2.posteffectcontrolplugin.util.Wire;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Sends each player's layers to the client mod, keeps what the clients report (status and the effects
 * found in their resource packs) and runs the periodic tasks that depend on them. Main thread only.
 */
public final class SyncManager {

    public static final String SYNC_CHANNEL = "dvmn2:pe_sync";
    public static final String STATUS_CHANNEL = "dvmn2:pe_status";
    public static final String CAPS_CHANNEL = "dvmn2:pe_caps";
    public static final int PROTOCOL = 4;

    private static final long EXPIRE_PERIOD_TICKS = 10L;
    private static final long BRIDGE_PERIOD_TICKS = 100L;
    private static final long TICKS_PER_SECOND = 20L;

    private final PostEffectControlPlugin plugin;
    private final Supplier<PostEffectSettings> settings;
    private final Supplier<EffectRegistry> registry;
    private final EffectManager effects;
    private final ResourceControlBridge bridge;
    private final Map<UUID, String> lastSent = new HashMap<>();
    private final Map<UUID, ClientStatus> statuses = new HashMap<>();
    private final Map<UUID, Map<String, EffectDef>> caps = new HashMap<>();
    private final Map<UUID, BukkitTask> modChecks = new HashMap<>();

    private @Nullable BukkitTask expireTask;
    private @Nullable BukkitTask bridgeTask;

    public SyncManager(PostEffectControlPlugin plugin, Supplier<PostEffectSettings> settings,
                       Supplier<EffectRegistry> registry, EffectManager effects, ResourceControlBridge bridge) {
        this.plugin = plugin;
        this.settings = settings;
        this.registry = registry;
        this.effects = effects;
        this.bridge = bridge;
    }

    /**
     * Starts the periodic tasks: expiry of grants and upkeep of resource pack grants.
     */
    public void start() {
        expireTask = Bukkit.getScheduler().runTaskTimer(plugin, this::expireAndSync,
                EXPIRE_PERIOD_TICKS, EXPIRE_PERIOD_TICKS);
        bridgeTask = Bukkit.getScheduler().runTaskTimer(plugin, this::upkeepBridge,
                BRIDGE_PERIOD_TICKS, BRIDGE_PERIOD_TICKS);
    }

    /**
     * Stops the periodic tasks.
     */
    public void shutdown() {
        if (expireTask != null) {
            expireTask.cancel();
            expireTask = null;
        }
        if (bridgeTask != null) {
            bridgeTask.cancel();
            bridgeTask = null;
        }
        modChecks.values().forEach(BukkitTask::cancel);
        modChecks.clear();
    }

    /**
     * Whether the player's client has registered the mod's channel.
     */
    public static boolean hasMod(Player player) {
        return player.getListeningPluginChannels().contains(SYNC_CHANNEL);
    }

    public @Nullable ClientStatus getStatus(UUID uuid) {
        return statuses.get(uuid);
    }

    /**
     * Returns the pack effects the client reported, or null when it has not reported yet.
     */
    public @Nullable Map<String, EffectDef> getCaps(UUID uuid) {
        return caps.get(uuid);
    }

    /**
     * Finds the description of an effect for a player: built-in, or (for {@code namespace:path}) from
     * the client's own list.
     */
    public @Nullable EffectDef findEffect(UUID uuid, String id) {
        if (EffectRegistry.isCustomId(id)) {
            Map<String, EffectDef> map = caps.get(uuid);
            return map == null ? null : map.get(id);
        }
        return registry.get().findBuiltin(id);
    }

    /**
     * Finds the description of a pack effect reported by any online client.
     */
    public @Nullable EffectDef findAnyCustom(String id) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Map<String, EffectDef> map = caps.get(player.getUniqueId());
            if (map != null && map.containsKey(id)) {
                return map.get(id);
            }
        }
        return null;
    }

    /**
     * Returns the pack effects reported by online clients, sorted.
     */
    public List<String> getKnownCustomIds() {
        Set<String> ids = new TreeSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Map<String, EffectDef> map = caps.get(player.getUniqueId());
            if (map != null) {
                ids.addAll(map.keySet());
            }
        }
        return List.copyOf(ids);
    }

    /**
     * Sends the player's complete layer set when something changed.
     *
     * @param force send even when nothing changed
     */
    public void sync(Player player, boolean force) {
        if (!hasMod(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        bridge.ensure(player, caps.get(uuid));

        long now = System.currentTimeMillis();
        List<Applied> applied = new ArrayList<>(effects.get(uuid));
        applied.removeIf(item -> item.isExpired(now));

        StringBuilder signature = new StringBuilder();
        List<FlatLayer> flat = flatten(uuid, applied, signature);
        // Ascending priority: a higher value is drawn later (on top). The sort is stable, so with equal
        // priority the grant order is kept and the later grant is on top.
        flat.sort(Comparator.comparingInt(FlatLayer::priority));

        String text = signature.toString();
        String previous = lastSent.get(uuid);
        if (!force && text.equals(previous)) {
            return;
        }
        if (flat.isEmpty() && previous == null) {
            return;
        }

        byte[] data = encode(flat, now);
        if (data == null) {
            return;
        }
        try {
            player.sendPluginMessage(plugin, SYNC_CHANNEL, data);
            lastSent.put(uuid, text);
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Could not send the layer set to " + player.getName() + ": "
                    + ex.getMessage());
        }
    }

    /**
     * Runs {@link #sync(Player, boolean)} for every online player.
     */
    public void syncAll(boolean force) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            sync(player, force);
        }
    }

    /**
     * Called when a client registers the mod channel: announces it with {@link PlayerPostEffectModDetectedEvent}
     * and sends everything from scratch.
     */
    public void onChannelRegistered(Player player) {
        lastSent.remove(player.getUniqueId());
        new PlayerPostEffectModDetectedEvent(player).callEvent();
        sync(player, true);
    }

    /**
     * Drops all per-player state and cancels the pending mod check.
     */
    public void onQuit(UUID uuid) {
        lastSent.remove(uuid);
        statuses.remove(uuid);
        caps.remove(uuid);
        bridge.forget(uuid);
        BukkitTask check = modChecks.remove(uuid);
        if (check != null) {
            check.cancel();
        }
    }

    /**
     * Kicks the player after the configured delay when the mod is required and missing.
     */
    public void scheduleModCheck(Player player) {
        PostEffectSettings current = settings.get();
        if (!current.requireClientMod()) {
            return;
        }
        long delay = current.modCheckTimeoutSeconds() * TICKS_PER_SECOND;
        BukkitTask previous = modChecks.put(player.getUniqueId(),
                Bukkit.getScheduler().runTaskLater(plugin, () -> checkMod(player), delay));
        if (previous != null) {
            previous.cancel();
        }
    }

    /**
     * Records a status from the client mod, tells admins about new failures and calls
     * {@link PlayerPostEffectClientStatusEvent} when the state changed.
     */
    public void onClientStatus(Player player, ClientStatus status) {
        if (!player.isOnline()) {
            return;
        }
        ClientStatus previous = statuses.put(player.getUniqueId(), status);
        if (status.state() == ClientState.FAILED) {
            reportFailure(player, previous, status);
        }
        if (previous == null || previous.state() != status.state()) {
            new PlayerPostEffectClientStatusEvent(player, status, previous).callEvent();
        }
    }

    /**
     * Records the pack effects a client reported; layers that were waiting for them are sent right away.
     */
    public void onClientCaps(Player player, Map<String, EffectDef> reported) {
        if (!player.isOnline()) {
            return;
        }
        Map<String, EffectDef> previous = caps.put(player.getUniqueId(), reported);
        if (!reported.equals(previous)) {
            sync(player, true);
        }
    }

    private void checkMod(Player player) {
        modChecks.remove(player.getUniqueId());
        if (!player.isOnline() || player.hasPermission(Permissions.BYPASS) || hasMod(player)) {
            return;
        }
        player.kick(Lang.get(Lang.Key.KICK_NO_MOD, player));
    }

    private void reportFailure(Player player, @Nullable ClientStatus previous, ClientStatus status) {
        if (previous != null && previous.state() == ClientState.FAILED
                && previous.message().equals(status.message())) {
            return;
        }
        plugin.getLogger().warning("Client of " + player.getName() + " failed to apply an effect: "
                + status.message());
        for (Player admin : Bukkit.getOnlinePlayers()) {
            if (admin.hasPermission(Permissions.ADMIN)) {
                admin.sendMessage(Lang.get(Lang.Key.ADMIN_CLIENT_FAILED, admin,
                        Placeholder.unparsed("player", player.getName()),
                        Placeholder.unparsed("text", status.message())));
            }
        }
    }

    private void expireAndSync() {
        for (UUID uuid : effects.expire(System.currentTimeMillis())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                sync(player, false);
            }
        }
    }

    private void upkeepBridge() {
        if (!settings.get().resourceControlIntegration()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            if (hasMod(player) && (bridge.hasGrants(uuid) || !effects.get(uuid).isEmpty())) {
                bridge.ensure(player, caps.get(uuid));
            }
        }
    }

    private List<FlatLayer> flatten(UUID uuid, List<Applied> applied, StringBuilder signature) {
        boolean allowPack = settings.get().allowPackEffects();
        EffectRegistry reg = registry.get();
        List<FlatLayer> flat = new ArrayList<>();
        for (Applied item : applied) {
            signature.append(item.toSignature());
            for (int i = 0; i < item.layers().size(); i++) {
                Applied.Layer layer = item.layers().get(i);
                boolean custom = EffectRegistry.isCustomId(layer.effectId());
                if (custom && !allowPack) {
                    continue;
                }
                // A pack effect is sent only once the client has reported that it has it.
                EffectDef def = findEffect(uuid, layer.effectId());
                if (def == null) {
                    continue;
                }
                float[] params = layer.params();
                if (custom) {
                    resolvePackParams(def, layer, params);
                }
                String key = item.source() + "#" + i;
                int priority = reg.getPriority(layer.effectId());
                signature.append('>').append(key).append('@').append(priority);
                flat.add(new FlatLayer(key, layer, params, item, priority));
            }
        }
        return flat;
    }

    /**
     * Turns parameters given by name into indexes with the client's description and clamps known ones.
     */
    private static void resolvePackParams(EffectDef def, Applied.Layer layer, float[] params) {
        for (Map.Entry<String, Float> entry : layer.named().entrySet()) {
            ParamDef param = def.findParam(entry.getKey());
            if (param != null) {
                params[param.index()] = entry.getValue();
            }
        }
        for (int index = 0; index < params.length; index++) {
            ParamDef param = def.findParamByIndex(index);
            if (param != null && !Float.isNaN(params[index])) {
                params[index] = Math.max(param.min(), Math.min(param.max(), params[index]));
            }
        }
    }

    /** Encodes the layer set; returns null (after logging) when encoding fails. */
    private byte[] encode(List<FlatLayer> flat, long now) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(bytes)) {
            Wire.writeVarInt(out, PROTOCOL);
            Wire.writeVarInt(out, flat.size());
            for (FlatLayer item : flat) {
                Applied owner = item.owner();
                Wire.writeString(out, item.key());
                Wire.writeString(out, item.layer().effectId());
                out.writeInt(item.priority());
                out.writeFloat(Values.clamp01(item.layer().intensity() * owner.intensity()));
                int color = item.layer().color();
                out.writeInt(color < 0 ? Applied.COLOR_UNSET : color & ApplyOptions.RGB_MASK);
                for (int i = 0; i < EffectDef.PARAM_COUNT; i++) {
                    out.writeFloat(item.params()[i]);
                }
                out.writeBoolean(owner.isInfinite());
                Wire.writeVarLong(out, owner.isInfinite() ? 0L : Math.max(0L, owner.endMillis() - now));
                Wire.writeVarInt(out, owner.fadeInMs());
                Wire.writeVarInt(out, owner.fadeOutMs());
            }
            out.flush();
            return bytes.toByteArray();
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not encode the layer set: " + ex.getMessage());
            return null;
        }
    }

    private record FlatLayer(String key, Applied.Layer layer, float[] params, Applied owner, int priority) {
    }
}
