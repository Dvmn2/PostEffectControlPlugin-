package net.dvmn2.posteffectcontrolplugin.listener;

import net.dvmn2.posteffectcontrolplugin.EffectRegistry;
import net.dvmn2.posteffectcontrolplugin.PostEffectControlPlugin;
import net.dvmn2.posteffectcontrolplugin.SyncManager;
import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.api.ClientState;
import net.dvmn2.posteffectcontrolplugin.api.ClientStatus;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef.ParamDef;
import net.dvmn2.posteffectcontrolplugin.util.Values;
import net.dvmn2.posteffectcontrolplugin.util.Wire;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.regex.Pattern;

/**
 * Receives status and effect-list messages from the client mod. Everything is untrusted: it is validated,
 * length-limited and stripped of control characters before use, and applied on the main thread.
 */
public final class ClientMessageListener implements PluginMessageListener {

    private static final int MAX_CAPS = 48;
    private static final int MAX_MESSAGE_BYTES = 1024;
    private static final int MAX_MESSAGE_CHARS = 200;
    private static final int MAX_ID_BYTES = 256;
    private static final int MAX_NAME_BYTES = 512;
    private static final int MAX_PARAM_NAME_BYTES = 128;
    private static final int MAX_DISPLAY_NAME_CHARS = 48;
    private static final Pattern CONTROL_CHARS = Pattern.compile("\\p{Cntrl}");

    private final PostEffectControlPlugin plugin;
    private final SyncManager syncManager;

    public ClientMessageListener(PostEffectControlPlugin plugin, SyncManager syncManager) {
        this.plugin = plugin;
        this.syncManager = syncManager;
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            if (SyncManager.STATUS_CHANNEL.equals(channel)) {
                ClientStatus status = readStatus(in);
                if (status != null) {
                    Bukkit.getScheduler().runTask(plugin, () -> syncManager.onClientStatus(player, status));
                }
            } else if (SyncManager.CAPS_CHANNEL.equals(channel)) {
                Map<String, EffectDef> caps = readCaps(in);
                if (caps != null) {
                    Bukkit.getScheduler().runTask(plugin, () -> syncManager.onClientCaps(player, caps));
                }
            }
        } catch (IOException ex) {
            plugin.getLogger().log(Level.FINE, "Malformed " + channel + " message from " + player.getName(), ex);
        }
    }

    private static @Nullable ClientStatus readStatus(DataInputStream in) throws IOException {
        if (Wire.readVarInt(in) != SyncManager.PROTOCOL) {
            return null;
        }
        ClientState state = ClientState.fromId(Wire.readVarInt(in));
        String text = Wire.readString(in, MAX_MESSAGE_BYTES);
        boolean iris = in.readBoolean();
        boolean rendering = in.readBoolean();
        int layers = Math.max(0, Wire.readVarInt(in));
        if (state == null) {
            return null;
        }
        return new ClientStatus(state, sanitize(text, MAX_MESSAGE_CHARS), iris, rendering, layers);
    }

    private static @Nullable Map<String, EffectDef> readCaps(DataInputStream in) throws IOException {
        if (Wire.readVarInt(in) != SyncManager.PROTOCOL) {
            return null;
        }
        int count = Wire.readVarInt(in);
        if (count < 0 || count > MAX_CAPS) {
            return null;
        }
        Map<String, EffectDef> map = new LinkedHashMap<>();
        for (int n = 0; n < count; n++) {
            String id = Wire.readString(in, MAX_ID_BYTES);
            String displayName = Wire.readString(in, MAX_NAME_BYTES);
            boolean flashing = in.readBoolean();
            boolean overHud = in.readBoolean();
            float intensity = in.readFloat();
            int color = in.readInt();
            int paramCount = Wire.readVarInt(in);
            if (paramCount < 0 || paramCount > EffectDef.PARAM_COUNT) {
                return null;
            }
            List<ParamDef> params = readParams(in, paramCount);
            if (!EffectRegistry.isCustomId(id) || map.containsKey(id)) {
                continue;
            }
            map.put(id, new EffectDef(id, true, sanitize(displayName, MAX_DISPLAY_NAME_CHARS), flashing, overHud,
                    Float.isFinite(intensity) ? Values.clamp01(intensity) : 1f, color & ApplyOptions.RGB_MASK, params));
        }
        return map;
    }

    private static List<ParamDef> readParams(DataInputStream in, int paramCount) throws IOException {
        List<ParamDef> params = new ArrayList<>();
        Set<Integer> usedIndexes = new HashSet<>();
        Set<String> usedNames = new HashSet<>();
        for (int i = 0; i < paramCount; i++) {
            String name = Wire.readString(in, MAX_PARAM_NAME_BYTES).toLowerCase(Locale.ROOT);
            int index = Wire.readVarInt(in);
            float def = in.readFloat();
            float min = in.readFloat();
            float max = in.readFloat();
            if (ApplyOptions.PARAM_NAME.matcher(name).matches() && index >= 0 && index < EffectDef.PARAM_COUNT
                    && Float.isFinite(def) && Float.isFinite(min) && Float.isFinite(max)
                    && usedIndexes.add(index) && usedNames.add(name)) {
                params.add(new ParamDef(name, index, def, Math.min(min, max), Math.max(min, max)));
            }
        }
        return params;
    }

    private static String sanitize(String text, int maxChars) {
        String cleaned = CONTROL_CHARS.matcher(text).replaceAll(" ").trim();
        return cleaned.length() > maxChars ? cleaned.substring(0, maxChars) : cleaned;
    }
}
