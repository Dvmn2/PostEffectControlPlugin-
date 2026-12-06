package net.dvmn2.posteffectcontrolplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Player-visible texts in Russian and English. Templates use MiniMessage; dynamic values are always
 * passed as placeholders (never concatenated) so user-controlled text cannot inject markup.
 */
public final class Lang {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private static final Map<Key, String> RU = new EnumMap<>(Key.class);
    private static final Map<Key, String> EN = new EnumMap<>(Key.class);

    /**
     * Message keys.
     */
    public enum Key {
        PLAYER_NOT_FOUND,
        EFFECT_NOT_FOUND,
        EFFECT_UNAVAILABLE,
        BAD_DURATION,
        BAD_OPTION,
        LAYER_LIMIT,
        GIVE_CANCELLED,
        GIVE_OK,
        GIVE_NO_MOD,
        GIVE_PENDING,
        REMOVE_OK,
        REMOVE_NONE,
        REMOVE_CANCELLED,
        CLEAR_OK,
        CLEAR_NONE,
        GET_HEADER,
        GET_ENTRY,
        GET_NONE,
        GET_STATUS,
        GET_NO_MOD,
        GET_PENDING,
        STATUS_UNKNOWN,
        STATUS_WORKING,
        STATUS_READY,
        STATUS_FAILED,
        LIST_HEADER,
        LIST_BUILTIN,
        LIST_CUSTOM,
        LIST_PRESET,
        INFO_HEADER,
        INFO_FLAGS,
        INFO_PRIORITY,
        INFO_PARAM,
        INFO_PRESET,
        KIND_BUILTIN,
        KIND_PACK,
        KIND_PRESET,
        RELOADED,
        KICK_NO_MOD,
        ADMIN_CLIENT_FAILED,
        YES,
        NO
    }

    private static volatile String language = "auto";

    static {
        put(Key.PLAYER_NOT_FOUND,
                "<red>Не удалось найти игрока.",
                "<red>Player not found.");
        put(Key.EFFECT_NOT_FOUND,
                "<red>Эффект или пресет '<effect>' не найден. Список: /posteffect list",
                "<red>Effect or preset '<effect>' was not found. List: /posteffect list");
        put(Key.EFFECT_UNAVAILABLE,
                "<red>У игрока <player> нет эффекта '<effect>' в ресурспаках "
                        + "(и пак для него не настроен в resource-packs).",
                "<red>Player <player> does not have effect '<effect>' in their resource packs "
                        + "(and no pack is bound in resource-packs).");
        put(Key.BAD_DURATION,
                "<red>Неверная длительность '<value>'. Примеры: 30, 30s, 5m, 1h30m, inf",
                "<red>Invalid duration '<value>'. Examples: 30, 30s, 5m, 1h30m, inf");
        put(Key.BAD_OPTION,
                "<red>Неверный параметр: <value>",
                "<red>Invalid option: <value>");
        put(Key.LAYER_LIMIT,
                "<red>У игрока <player> слишком много слоёв (лимит <max>). Сначала снимите что-нибудь.",
                "<red>Player <player> has too many layers (limit <max>). Remove something first.");
        put(Key.GIVE_CANCELLED,
                "<yellow>Выдача эффекта '<effect>' игроку <player> отменена другим плагином.",
                "<yellow>Giving effect '<effect>' to <player> was cancelled by another plugin.");
        put(Key.GIVE_OK,
                "<green>Эффект '<effect>' выдан: игроков <count>, длительность <duration>.",
                "<green>Effect '<effect>' applied to <count> player(s), duration <duration>.");
        put(Key.GIVE_NO_MOD,
                "<yellow>У <player> нет мода PostEffectControl: эффект применится, когда он зайдёт с модом.",
                "<yellow><player> has no PostEffectControl mod: the effect will apply once they join with it.");
        put(Key.GIVE_PENDING,
                "<yellow>У <player> пока нет эффекта '<effect>': ждём, пока загрузится ресурспак, "
                        + "эффект появится сам.",
                "<yellow><player> does not have effect '<effect>' yet: waiting for the resource pack to load, "
                        + "it will appear automatically.");
        put(Key.REMOVE_OK,
                "<green>Эффект '<effect>' снят у игроков: <count>.",
                "<green>Effect '<effect>' removed from <count> player(s).");
        put(Key.REMOVE_NONE,
                "<yellow>Ни у кого из выбранных игроков нет эффекта '<effect>'.",
                "<yellow>None of the selected players has effect '<effect>'.");
        put(Key.REMOVE_CANCELLED,
                "<yellow>Снятие эффекта '<effect>' у игрока <player> отменено другим плагином.",
                "<yellow>Removing effect '<effect>' from <player> was cancelled by another plugin.");
        put(Key.CLEAR_OK,
                "<green>Все эффекты сняты у игроков: <count>.",
                "<green>All effects cleared for <count> player(s).");
        put(Key.CLEAR_NONE,
                "<yellow>Эффекты не сняты: у выбранных игроков их нет или снятие отменено другим плагином.",
                "<yellow>Nothing was cleared: the selected players have no effects or removal was cancelled "
                        + "by another plugin.");
        put(Key.GET_HEADER,
                "<green>Эффекты игрока <player>:",
                "<green>Effects of <player>:");
        put(Key.GET_ENTRY,
                "<gray> • <white><effect></white> — осталось <remaining>, интенсивность <intensity>, слоёв <layers>",
                "<gray> • <white><effect></white> — remaining <remaining>, intensity <intensity>, layers <layers>");
        put(Key.GET_NONE,
                "<gray> (нет активных эффектов)",
                "<gray> (no active effects)");
        put(Key.GET_STATUS,
                "<gray>Клиент: <state>",
                "<gray>Client: <state>");
        put(Key.GET_NO_MOD,
                "<yellow>Клиентский мод PostEffectControl не обнаружен.",
                "<yellow>The PostEffectControl client mod was not detected.");
        put(Key.GET_PENDING,
                "<yellow> ! <effect> ожидает ресурс у клиента (пак: <pack>)",
                "<yellow> ! <effect> is waiting for a resource on the client (pack: <pack>)");
        put(Key.STATUS_UNKNOWN,
                "<gray>статус пока не получен",
                "<gray>no status yet");
        put(Key.STATUS_WORKING,
                "<yellow>обновляет ресурсы (<text>)",
                "<yellow>reloading resources (<text>)");
        put(Key.STATUS_READY,
                "<green>всё применено (активных слоёв: <layers>, Iris: <iris>, рендер включён: <rendering>)",
                "<green>all applied (active layers: <layers>, Iris: <iris>, rendering enabled: <rendering>)");
        put(Key.STATUS_FAILED,
                "<red>ОШИБКА: <text> (Iris: <iris>)",
                "<red>FAILED: <text> (Iris: <iris>)");
        put(Key.LIST_HEADER,
                "<green>Доступные эффекты:",
                "<green>Available effects:");
        put(Key.LIST_BUILTIN,
                "<gray> Встроенные: <white><list>",
                "<gray> Built-in: <white><list>");
        put(Key.LIST_CUSTOM,
                "<gray> Из ресурспаков (по данным клиентов онлайн): <white><list>",
                "<gray> From resource packs (reported by online clients): <white><list>");
        put(Key.LIST_PRESET,
                "<gray> Пресеты: <white><list>",
                "<gray> Presets: <white><list>");
        put(Key.INFO_HEADER,
                "<green>Эффект <effect> (<kind>):",
                "<green>Effect <effect> (<kind>):");
        put(Key.INFO_FLAGS,
                "<gray> мигающий: <flashing>, поверх HUD: <overhud>, интенсивность по умолчанию: <intensity>",
                "<gray> flashing: <flashing>, over HUD: <overhud>, default intensity: <intensity>");
        put(Key.INFO_PRIORITY,
                "<gray> приоритет слоя: <value> (больше — выше; задаётся в config.yml: priorities)",
                "<gray> layer priority: <value> (higher = drawn on top; set in config.yml: priorities)");
        put(Key.INFO_PARAM,
                "<gray> параметр <name> (p<index>): по умолчанию <def>, диапазон <min>..<max>",
                "<gray> param <name> (p<index>): default <def>, range <min>..<max>");
        put(Key.INFO_PRESET,
                "<gray> слой: <effect>, интенсивность <intensity>",
                "<gray> layer: <effect>, intensity <intensity>");
        put(Key.KIND_BUILTIN, "встроенный", "built-in");
        put(Key.KIND_PACK, "из ресурспака", "from a resource pack");
        put(Key.KIND_PRESET, "пресет", "preset");
        put(Key.RELOADED,
                "<green>Перезагружено: встроенных <builtin>, привязок к ресурспакам <bindings>, "
                        + "пресетов <presets>. Предупреждения смотрите в консоли.",
                "<green>Reloaded: <builtin> built-in, <bindings> resource pack bindings, <presets> presets. "
                        + "See the console for warnings.");
        put(Key.KICK_NO_MOD,
                "<red>Для игры на этом сервере нужен клиентский мод PostEffectControl.",
                "<red>The PostEffectControl client mod is required to play on this server.");
        put(Key.ADMIN_CLIENT_FAILED,
                "<red>[PostEffectControl] У <player> не применился эффект: <text>",
                "<red>[PostEffectControl] <player> failed to apply an effect: <text>");
        put(Key.YES, "да", "yes");
        put(Key.NO, "нет", "no");
        verify();
    }

    private Lang() {
    }

    /**
     * Sets the configured language: "ru", "en" or "auto" (blank means "auto").
     */
    public static void setLanguage(String value) {
        language = value == null || value.isBlank() ? "auto" : value.toLowerCase(Locale.ROOT);
    }

    /**
     * Builds a message for a recipient in the appropriate language.
     */
    public static Component get(Key key, CommandSender sender, TagResolver... resolvers) {
        return MM.deserialize(table(sender).get(key), TagResolver.resolver(resolvers));
    }

    /**
     * Returns "yes" or "no" as a component.
     */
    public static Component yesNo(boolean value, CommandSender sender) {
        return get(value ? Key.YES : Key.NO, sender);
    }

    private static Map<Key, String> table(CommandSender sender) {
        return switch (language) {
            case "ru" -> RU;
            case "en" -> EN;
            default -> sender instanceof Player player
                    && "ru".equalsIgnoreCase(player.locale().getLanguage()) ? RU : EN;
        };
    }

    private static void verify() {
        for (Key key : Key.values()) {
            if (!RU.containsKey(key) || !EN.containsKey(key)) {
                throw new IllegalStateException("Missing translation for " + key);
            }
        }
    }

    private static void put(Key key, String ru, String en) {
        RU.put(key, ru);
        EN.put(key, en);
    }
}
