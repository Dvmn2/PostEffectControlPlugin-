package net.dvmn2.posteffectcontrolplugin;

import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.util.Durations;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Immutable snapshot of config.yml (without presets and priorities, see {@link EffectRegistry}).
 * Rebuilt on every reload.
 *
 * @param language                  "ru", "en" or "auto"
 * @param requireClientMod          kick players without the client mod
 * @param modCheckTimeoutSeconds    delay before the mod check after join
 * @param defaultDurationSeconds    duration used when a command gives none; 0 = infinite
 * @param defaultFadeInMs           default fade-in in milliseconds
 * @param defaultFadeOutMs          default fade-out in milliseconds
 * @param allowPackEffects          allow effects from resource packs
 * @param resourceControlIntegration give packs through ResourceControlPlugin
 * @param maxLayersPerPlayer        maximum simultaneous layers per player
 * @param resourcePacks             effect id or namespace (lowercase) to pack name
 */
public record PostEffectSettings(
        String language,
        boolean requireClientMod,
        int modCheckTimeoutSeconds,
        int defaultDurationSeconds,
        int defaultFadeInMs,
        int defaultFadeOutMs,
        boolean allowPackEffects,
        boolean resourceControlIntegration,
        int maxLayersPerPlayer,
        Map<String, String> resourcePacks
) {

    public static final int MAX_LAYERS_PER_PLAYER = 64;

    private static final String ROOT = "settings.";
    private static final long MILLIS_PER_SECOND = 1000L;

    private static final String DEFAULT_LANGUAGE = "auto";
    private static final boolean DEFAULT_REQUIRE_CLIENT_MOD = false;
    private static final int DEFAULT_MOD_CHECK_TIMEOUT_SECONDS = 10;
    private static final int MAX_MOD_CHECK_TIMEOUT_SECONDS = 600;
    private static final int DEFAULT_DURATION_SECONDS = 30;
    private static final int MAX_DURATION_SECONDS = (int) (Durations.MAX_MILLIS / MILLIS_PER_SECOND);
    private static final int DEFAULT_FADE_IN_MS = 600;
    private static final int DEFAULT_FADE_OUT_MS = 800;
    private static final boolean DEFAULT_ALLOW_PACK_EFFECTS = true;
    private static final boolean DEFAULT_RESOURCECONTROL_INTEGRATION = true;
    private static final int DEFAULT_MAX_LAYERS = 12;
    private static final int MIN_VALUE = 1;

    public PostEffectSettings {
        resourcePacks = Collections.unmodifiableMap(new LinkedHashMap<>(resourcePacks));
    }

    /**
     * Reads settings from the config. Invalid values are replaced with defaults and reported once.
     */
    public static PostEffectSettings parse(ConfigurationSection config, Logger logger) {
        return new PostEffectSettings(
                parseLanguage(config, logger),
                config.getBoolean(ROOT + "require-client-mod", DEFAULT_REQUIRE_CLIENT_MOD),
                intInRange(config, "mod-check-timeout-seconds", DEFAULT_MOD_CHECK_TIMEOUT_SECONDS,
                        MIN_VALUE, MAX_MOD_CHECK_TIMEOUT_SECONDS, logger),
                intInRange(config, "default-duration-seconds", DEFAULT_DURATION_SECONDS,
                        0, MAX_DURATION_SECONDS, logger),
                intInRange(config, "default-fade-in-ms", DEFAULT_FADE_IN_MS, 0, ApplyOptions.MAX_FADE_MS, logger),
                intInRange(config, "default-fade-out-ms", DEFAULT_FADE_OUT_MS, 0, ApplyOptions.MAX_FADE_MS, logger),
                config.getBoolean(ROOT + "allow-pack-effects", DEFAULT_ALLOW_PACK_EFFECTS),
                config.getBoolean(ROOT + "resourcecontrol-integration", DEFAULT_RESOURCECONTROL_INTEGRATION),
                intInRange(config, "max-layers-per-player", DEFAULT_MAX_LAYERS, MIN_VALUE,
                        MAX_LAYERS_PER_PLAYER, logger),
                parseResourcePacks(config, logger));
    }

    /**
     * Returns the default duration in milliseconds, or {@link Durations#INFINITE}.
     */
    public long getDefaultDurationMillis() {
        return defaultDurationSeconds <= 0 ? Durations.INFINITE : defaultDurationSeconds * MILLIS_PER_SECOND;
    }

    /**
     * Finds the pack bound to an effect: an exact id match wins over the namespace.
     */
    public @Nullable String findPack(String effectId) {
        String exact = resourcePacks.get(effectId);
        if (exact != null) {
            return exact;
        }
        int colon = effectId.indexOf(':');
        return colon > 0 ? resourcePacks.get(effectId.substring(0, colon)) : null;
    }

    private static String parseLanguage(ConfigurationSection config, Logger logger) {
        String value = config.getString(ROOT + "language", DEFAULT_LANGUAGE).toLowerCase(Locale.ROOT);
        if (value.equals("ru") || value.equals("en") || value.equals("auto")) {
            return value;
        }
        logger.warning("Setting " + ROOT + "language must be ru, en or auto, got '" + value
                + "'. Using " + DEFAULT_LANGUAGE + ".");
        return DEFAULT_LANGUAGE;
    }

    private static int intInRange(ConfigurationSection config, String key, int fallback, int min, int max,
                                  Logger logger) {
        int value = config.getInt(ROOT + key, fallback);
        if (value < min || value > max) {
            logger.warning("Setting " + ROOT + key + " must be in " + min + ".." + max + ", got " + value
                    + ". Using " + fallback + ".");
            return fallback;
        }
        return value;
    }

    private static Map<String, String> parseResourcePacks(ConfigurationSection config, Logger logger) {
        Map<String, String> result = new LinkedHashMap<>();
        List<Map<?, ?>> entries = config.getMapList("resource-packs");
        for (Map<?, ?> entry : entries) {
            Object id = entry.get("id");
            Object pack = entry.get("pack");
            if (id == null || pack == null || id.toString().isBlank() || pack.toString().isBlank()) {
                logger.warning("An entry of resource-packs needs both 'id' and 'pack'; skipped.");
                continue;
            }
            String key = id.toString().trim().toLowerCase(Locale.ROOT);
            if (!EffectRegistry.isValidBindingId(key)) {
                logger.warning("resource-packs: '" + key + "' is neither a namespace nor an effect id; skipped.");
                continue;
            }
            result.put(key, pack.toString().trim());
        }
        return result;
    }
}
