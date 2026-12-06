package net.dvmn2.posteffectcontrolplugin.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import net.dvmn2.posteffectcontrolplugin.EffectManager;
import net.dvmn2.posteffectcontrolplugin.EffectRegistry;
import net.dvmn2.posteffectcontrolplugin.Lang;
import net.dvmn2.posteffectcontrolplugin.Permissions;
import net.dvmn2.posteffectcontrolplugin.PostEffectControlPlugin;
import net.dvmn2.posteffectcontrolplugin.PostEffectSettings;
import net.dvmn2.posteffectcontrolplugin.ResourceControlBridge;
import net.dvmn2.posteffectcontrolplugin.SyncManager;
import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import net.dvmn2.posteffectcontrolplugin.api.ApplyResult;
import net.dvmn2.posteffectcontrolplugin.api.ClientStatus;
import net.dvmn2.posteffectcontrolplugin.api.EffectCause;
import net.dvmn2.posteffectcontrolplugin.model.Applied;
import net.dvmn2.posteffectcontrolplugin.model.EffectDef;
import net.dvmn2.posteffectcontrolplugin.util.Durations;
import net.dvmn2.posteffectcontrolplugin.util.Format;
import net.dvmn2.posteffectcontrolplugin.util.Values;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The /posteffect command.
 *
 * <pre>
 * /posteffect give &lt;players&gt; &lt;effect|preset&gt; [duration] [options]
 * /posteffect remove &lt;players&gt; &lt;effect|preset&gt;
 * /posteffect clear &lt;players&gt;
 * /posteffect get &lt;player&gt;
 * /posteffect list
 * /posteffect info &lt;effect&gt;
 * /posteffect reload
 * </pre>
 * An effect is the short name of a built-in effect or preset ({@code freeze}) or an effect from the
 * client's resource packs as {@code namespace:path}. Options: {@code intensity=0.8 color=#66ccff fadein=1s
 * fadeout=2s fade=1s p0..p7=number name=number}.
 */
public final class PostEffectCommand {

    private static final String ARG_PLAYERS = "players";
    private static final String ARG_PLAYER = "player";
    private static final String ARG_EFFECT = "effect";
    private static final String ARG_DURATION = "duration";
    private static final String ARG_OPTIONS = "options";

    private static final List<String> DURATION_SUGGESTIONS = List.of("10s", "30s", "1m", "5m", "inf");
    private static final List<String> OPTION_KEYS = List.of("intensity=", "color=", "fadein=", "fadeout=");
    private static final int DECIMALS = 2;
    private static final int PARAM_DECIMALS = 3;

    private final PostEffectControlPlugin plugin;
    private final Supplier<PostEffectSettings> settings;
    private final Supplier<EffectRegistry> registry;
    private final EffectManager effects;
    private final SyncManager sync;
    private final ResourceControlBridge bridge;

    public PostEffectCommand(PostEffectControlPlugin plugin, Supplier<PostEffectSettings> settings,
                             Supplier<EffectRegistry> registry, EffectManager effects, SyncManager sync,
                             ResourceControlBridge bridge) {
        this.plugin = plugin;
        this.settings = settings;
        this.registry = registry;
        this.effects = effects;
        this.sync = sync;
        this.bridge = bridge;
    }

    /**
     * Builds the command tree for registration.
     */
    public LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("posteffect")
                .requires(this::hasAnyPermission)
                .then(Commands.literal("give")
                        .requires(has(Permissions.GIVE))
                        .then(playersArgument()
                                .then(effectArgument()
                                        .executes(ctx -> give(ctx, null, ""))
                                        .then(Commands.argument(ARG_DURATION, StringArgumentType.word())
                                                .suggests(this::suggestDurations)
                                                .executes(ctx -> give(ctx,
                                                        StringArgumentType.getString(ctx, ARG_DURATION), ""))
                                                .then(Commands.argument(ARG_OPTIONS, StringArgumentType.greedyString())
                                                        .suggests(this::suggestOptions)
                                                        .executes(ctx -> give(ctx,
                                                                StringArgumentType.getString(ctx, ARG_DURATION),
                                                                StringArgumentType.getString(ctx, ARG_OPTIONS))))))))
                .then(Commands.literal("remove")
                        .requires(has(Permissions.GIVE))
                        .then(playersArgument().then(effectArgument().executes(this::remove))))
                .then(Commands.literal("clear")
                        .requires(has(Permissions.GIVE))
                        .then(playersArgument().executes(this::clear)))
                .then(Commands.literal("get")
                        .requires(has(Permissions.VIEW))
                        .then(Commands.argument(ARG_PLAYER, ArgumentTypes.player()).executes(this::get)))
                .then(Commands.literal("list")
                        .requires(has(Permissions.VIEW))
                        .executes(this::list))
                .then(Commands.literal("info")
                        .requires(has(Permissions.VIEW))
                        .then(effectArgument().executes(this::info)))
                .then(Commands.literal("reload")
                        .requires(has(Permissions.RELOAD))
                        .executes(this::reload))
                .build();
    }

    // ---------- Commands ----------

    private int give(CommandContext<CommandSourceStack> ctx, @Nullable String durationText, String optionsText) {
        CommandSender sender = ctx.getSource().getSender();
        String name = effectName(ctx).toLowerCase(Locale.ROOT);
        boolean packEffects = settings.get().allowPackEffects();
        if (!isKnownName(name) || (EffectRegistry.isCustomId(name) && !packEffects)) {
            send(sender, Lang.Key.EFFECT_NOT_FOUND, Placeholder.unparsed("effect", name));
            return 0;
        }

        long durationMs;
        if (durationText == null) {
            durationMs = settings.get().getDefaultDurationMillis();
        } else {
            try {
                durationMs = Durations.parse(durationText);
            } catch (IllegalArgumentException ex) {
                send(sender, Lang.Key.BAD_DURATION, Placeholder.unparsed("value", durationText));
                return 0;
            }
        }

        ParsedOptions parsed = parseOptions(optionsText);
        ApplyOptions options = parsed.options();
        if (options == null) {
            send(sender, Lang.Key.BAD_OPTION, Placeholder.unparsed("value", String.valueOf(parsed.badToken())));
            return 0;
        }

        List<Player> targets = resolvePlayers(ctx, ARG_PLAYERS);
        int applied = 0;
        for (Player player : targets) {
            GiveOutcome outcome = giveTo(sender, player, name, durationMs, options);
            if (outcome == GiveOutcome.ABORT) {
                return 0;
            }
            if (outcome == GiveOutcome.GRANTED) {
                applied++;
            }
        }
        if (applied > 0) {
            send(sender, Lang.Key.GIVE_OK,
                    Placeholder.unparsed("effect", name),
                    Placeholder.unparsed("count", Integer.toString(applied)),
                    Placeholder.unparsed("duration", Durations.format(durationMs)));
        }
        return applied > 0 ? Command.SINGLE_SUCCESS : 0;
    }

    /**
     * Grants the effect to one player.
     */
    private GiveOutcome giveTo(CommandSender sender, Player player, String name, long durationMs,
                               ApplyOptions options) {
        GiveOutcome checked = checkOptions(sender, player, name, options);
        if (checked != GiveOutcome.CONTINUE) {
            return checked;
        }
        ApplyResult result = effects.apply(player, name, durationMs, options, EffectCause.COMMAND);
        return switch (result) {
            case OK -> onGranted(sender, player, name);
            case LIMIT -> {
                send(sender, Lang.Key.LAYER_LIMIT,
                        Placeholder.unparsed("player", player.getName()),
                        Placeholder.unparsed("max", Integer.toString(settings.get().maxLayersPerPlayer())));
                yield GiveOutcome.SKIPPED;
            }
            case CANCELLED -> {
                send(sender, Lang.Key.GIVE_CANCELLED,
                        Placeholder.unparsed("player", player.getName()), Placeholder.unparsed("effect", name));
                yield GiveOutcome.SKIPPED;
            }
            case UNKNOWN -> {
                send(sender, Lang.Key.EFFECT_NOT_FOUND, Placeholder.unparsed("effect", name));
                yield GiveOutcome.ABORT;
            }
        };
    }

    /**
     * Checks the effect and the options against what is known about the player's client.
     *
     * @return {@link GiveOutcome#CONTINUE} when the effect can be given
     */
    private GiveOutcome checkOptions(CommandSender sender, Player player, String name, ApplyOptions options) {
        if (!EffectRegistry.isCustomId(name)) {
            String badParam = findUnknownParam(registry.get().findBuiltin(name), options);
            if (badParam == null) {
                return GiveOutcome.CONTINUE;
            }
            send(sender, Lang.Key.BAD_OPTION, Placeholder.unparsed("value", badParam));
            return GiveOutcome.ABORT;
        }
        // A pack effect is checked against the list the client reported.
        UUID uuid = player.getUniqueId();
        EffectDef def = sync.findEffect(uuid, name);
        boolean capsKnown = sync.getCaps(uuid) != null;
        boolean packBound = bridge.findPack(name) != null;
        if (SyncManager.hasMod(player) && capsKnown && def == null && !packBound) {
            send(sender, Lang.Key.EFFECT_UNAVAILABLE,
                    Placeholder.unparsed("player", player.getName()), Placeholder.unparsed("effect", name));
            return GiveOutcome.SKIPPED;
        }
        String badParam = findUnknownParam(def, options);
        if (badParam != null) {
            send(sender, Lang.Key.BAD_OPTION,
                    Placeholder.unparsed("value", badParam + " (" + player.getName() + ")"));
            return GiveOutcome.SKIPPED;
        }
        return GiveOutcome.CONTINUE;
    }

    private GiveOutcome onGranted(CommandSender sender, Player player, String name) {
        sync.sync(player, false);
        if (!SyncManager.hasMod(player)) {
            send(sender, Lang.Key.GIVE_NO_MOD, Placeholder.unparsed("player", player.getName()));
        } else if (EffectRegistry.isCustomId(name) && sync.findEffect(player.getUniqueId(), name) == null) {
            send(sender, Lang.Key.GIVE_PENDING,
                    Placeholder.unparsed("player", player.getName()), Placeholder.unparsed("effect", name));
        }
        return GiveOutcome.GRANTED;
    }

    private int remove(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        String name = effectName(ctx).toLowerCase(Locale.ROOT);
        int removed = 0;
        int cancelled = 0;
        for (Player player : resolvePlayers(ctx, ARG_PLAYERS)) {
            switch (effects.remove(player, name, EffectCause.COMMAND)) {
                case OK -> {
                    removed++;
                    sync.sync(player, false);
                }
                case CANCELLED -> {
                    cancelled++;
                    send(sender, Lang.Key.REMOVE_CANCELLED,
                            Placeholder.unparsed("player", player.getName()), Placeholder.unparsed("effect", name));
                }
                case NOT_FOUND -> {
                    // Nothing to report for this player; the summary below covers the case of nobody.
                }
            }
        }
        if (removed > 0) {
            send(sender, Lang.Key.REMOVE_OK,
                    Placeholder.unparsed("effect", name), Placeholder.unparsed("count", Integer.toString(removed)));
        } else if (cancelled == 0) {
            send(sender, Lang.Key.REMOVE_NONE, Placeholder.unparsed("effect", name));
        }
        return removed;
    }

    private int clear(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        int count = 0;
        for (Player player : resolvePlayers(ctx, ARG_PLAYERS)) {
            if (effects.clear(player, EffectCause.COMMAND) > 0) {
                sync.sync(player, false);
                count++;
            }
        }
        if (count > 0) {
            send(sender, Lang.Key.CLEAR_OK, Placeholder.unparsed("count", Integer.toString(count)));
        } else {
            send(sender, Lang.Key.CLEAR_NONE);
        }
        return count;
    }

    private int get(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        List<Player> targets = resolvePlayers(ctx, ARG_PLAYER);
        if (targets.isEmpty()) {
            return 0;
        }
        Player player = targets.get(0);
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        send(sender, Lang.Key.GET_HEADER, Placeholder.unparsed("player", player.getName()));
        List<Applied> applied = effects.get(uuid);
        if (applied.isEmpty()) {
            send(sender, Lang.Key.GET_NONE);
        }
        for (Applied item : applied) {
            long remaining = item.isInfinite() ? Durations.INFINITE : Math.max(0L, item.endMillis() - now);
            send(sender, Lang.Key.GET_ENTRY,
                    Placeholder.unparsed("effect", item.source()),
                    Placeholder.unparsed("remaining", Durations.format(remaining)),
                    Placeholder.unparsed("intensity", Format.fixed(item.intensity(), DECIMALS)),
                    Placeholder.unparsed("layers", Integer.toString(item.layers().size())));
        }
        if (!SyncManager.hasMod(player)) {
            send(sender, Lang.Key.GET_NO_MOD);
            return Command.SINGLE_SUCCESS;
        }
        for (Applied item : applied) {
            for (Applied.Layer layer : item.layers()) {
                if (EffectRegistry.isCustomId(layer.effectId()) && sync.findEffect(uuid, layer.effectId()) == null) {
                    String pack = bridge.findPack(layer.effectId());
                    send(sender, Lang.Key.GET_PENDING,
                            Placeholder.unparsed("effect", layer.effectId()),
                            Placeholder.unparsed("pack", pack == null ? "-" : pack));
                }
            }
        }
        send(sender, Lang.Key.GET_STATUS, Placeholder.component("state", statusText(sync.getStatus(uuid), sender)));
        return Command.SINGLE_SUCCESS;
    }

    private int list(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        EffectRegistry reg = registry.get();
        send(sender, Lang.Key.LIST_HEADER);
        send(sender, Lang.Key.LIST_BUILTIN, Placeholder.unparsed("list", String.join(", ", reg.getBuiltinIds())));
        List<String> custom = sync.getKnownCustomIds();
        if (!custom.isEmpty()) {
            send(sender, Lang.Key.LIST_CUSTOM, Placeholder.unparsed("list", String.join(", ", custom)));
        }
        if (reg.getPresetCount() > 0) {
            send(sender, Lang.Key.LIST_PRESET, Placeholder.unparsed("list", String.join(", ", reg.getPresetIds())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int info(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        String name = effectName(ctx).toLowerCase(Locale.ROOT);
        EffectDef def = lookup(name);
        EffectRegistry.Preset preset = registry.get().findPreset(name);
        if (def != null) {
            send(sender, Lang.Key.INFO_HEADER,
                    Placeholder.unparsed("effect", def.id()),
                    Placeholder.component("kind", Lang.get(def.custom() ? Lang.Key.KIND_PACK : Lang.Key.KIND_BUILTIN,
                            sender)));
            send(sender, Lang.Key.INFO_FLAGS,
                    Placeholder.component("flashing", Lang.yesNo(def.flashing(), sender)),
                    Placeholder.component("overhud", Lang.yesNo(def.overHud(), sender)),
                    Placeholder.unparsed("intensity", Format.fixed(def.defaultIntensity(), DECIMALS)));
            send(sender, Lang.Key.INFO_PRIORITY,
                    Placeholder.unparsed("value", Integer.toString(registry.get().getPriority(def.id()))));
            for (EffectDef.ParamDef param : def.params()) {
                send(sender, Lang.Key.INFO_PARAM,
                        Placeholder.unparsed("name", param.name()),
                        Placeholder.unparsed("index", Integer.toString(param.index())),
                        Placeholder.unparsed("def", Format.fixed(param.def(), PARAM_DECIMALS)),
                        Placeholder.unparsed("min", Format.fixed(param.min(), PARAM_DECIMALS)),
                        Placeholder.unparsed("max", Format.fixed(param.max(), PARAM_DECIMALS)));
            }
            return Command.SINGLE_SUCCESS;
        }
        if (preset != null) {
            send(sender, Lang.Key.INFO_HEADER,
                    Placeholder.unparsed("effect", preset.id()),
                    Placeholder.component("kind", Lang.get(Lang.Key.KIND_PRESET, sender)));
            for (EffectRegistry.PresetLayer layer : preset.layers()) {
                send(sender, Lang.Key.INFO_PRESET,
                        Placeholder.unparsed("effect", layer.effectId()),
                        Placeholder.unparsed("intensity", Format.fixed(layer.intensity(), DECIMALS)));
            }
            return Command.SINGLE_SUCCESS;
        }
        send(sender, Lang.Key.EFFECT_NOT_FOUND, Placeholder.unparsed("effect", name));
        return 0;
    }

    private int reload(CommandContext<CommandSourceStack> ctx) {
        plugin.reloadAll();
        EffectRegistry reg = registry.get();
        send(ctx.getSource().getSender(), Lang.Key.RELOADED,
                Placeholder.unparsed("builtin", Integer.toString(reg.getBuiltinCount())),
                Placeholder.unparsed("bindings", Integer.toString(settings.get().resourcePacks().size())),
                Placeholder.unparsed("presets", Integer.toString(reg.getPresetCount())));
        return Command.SINGLE_SUCCESS;
    }

    // ---------- Arguments ----------

    private boolean hasAnyPermission(CommandSourceStack source) {
        CommandSender sender = source.getSender();
        return sender.hasPermission(Permissions.GIVE)
                || sender.hasPermission(Permissions.VIEW)
                || sender.hasPermission(Permissions.RELOAD);
    }

    private static Predicate<CommandSourceStack> has(String permission) {
        return source -> source.getSender().hasPermission(permission);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> playersArgument() {
        return Commands.argument(ARG_PLAYERS, ArgumentTypes.players());
    }

    /**
     * An effect is a resource id: without a namespace ({@code freeze}) it is a built-in effect or preset
     * (Paper adds {@code minecraft:}), with a namespace ({@code mypack:fx/glitch}) it is an effect from the
     * client's resource packs.
     */
    private RequiredArgumentBuilder<CommandSourceStack, Key> effectArgument() {
        return Commands.argument(ARG_EFFECT, ArgumentTypes.key()).suggests((ctx, builder) -> {
            String typed = builder.getRemainingLowerCase();
            Set<String> names = new LinkedHashSet<>(registry.get().getGivableNames());
            names.addAll(sync.getKnownCustomIds());
            for (String name : names) {
                if (name.startsWith(typed)) {
                    builder.suggest(name);
                }
            }
            return builder.buildFuture();
        });
    }

    /**
     * Returns the name from the argument: {@code minecraft:freeze} becomes {@code freeze}, while
     * {@code mypack:fx/glitch} stays as it is.
     */
    private static String effectName(CommandContext<CommandSourceStack> ctx) {
        Key key = ctx.getArgument(ARG_EFFECT, Key.class);
        return key.namespace().equals("minecraft") ? key.value() : key.asString();
    }

    private CompletableFuture<Suggestions> suggestDurations(CommandContext<CommandSourceStack> ctx,
                                                            SuggestionsBuilder builder) {
        for (String suggestion : DURATION_SUGGESTIONS) {
            if (suggestion.startsWith(builder.getRemainingLowerCase())) {
                builder.suggest(suggestion);
            }
        }
        return builder.buildFuture();
    }

    /**
     * Suggests option keys for the last word of the greedy options argument.
     */
    private CompletableFuture<Suggestions> suggestOptions(CommandContext<CommandSourceStack> ctx,
                                                          SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        int wordStart = remaining.lastIndexOf(' ') + 1;
        String word = remaining.substring(wordStart).toLowerCase(Locale.ROOT);
        if (word.contains("=")) {
            return builder.buildFuture();
        }
        SuggestionsBuilder sub = builder.createOffset(builder.getStart() + wordStart);
        List<String> keys = new ArrayList<>(OPTION_KEYS);
        EffectDef def = lookup(effectName(ctx));
        if (def != null) {
            for (EffectDef.ParamDef param : def.params()) {
                keys.add(param.name() + "=");
            }
        }
        for (String key : keys) {
            if (key.startsWith(word)) {
                sub.suggest(key);
            }
        }
        return sub.buildFuture();
    }

    private List<Player> resolvePlayers(CommandContext<CommandSourceStack> ctx, String argument) {
        try {
            List<Player> players = ctx.getArgument(argument, PlayerSelectorArgumentResolver.class)
                    .resolve(ctx.getSource());
            if (!players.isEmpty()) {
                return players;
            }
        } catch (CommandSyntaxException ex) {
            // An unresolvable selector is reported the same way as an empty result.
        }
        send(ctx.getSource().getSender(), Lang.Key.PLAYER_NOT_FOUND);
        return List.of();
    }

    // ---------- Helpers ----------

    /**
     * Describes an effect without a player: built-in, or from the resource pack list of any online client.
     */
    private @Nullable EffectDef lookup(String name) {
        EffectDef def = registry.get().findBuiltin(name);
        return def != null ? def : sync.findAnyCustom(name);
    }

    private boolean isKnownName(String name) {
        EffectRegistry reg = registry.get();
        return reg.findBuiltin(name) != null || reg.findPreset(name) != null || EffectRegistry.isCustomId(name);
    }

    /**
     * Returns a parameter name from the options that the effect description does not have, or null.
     */
    private static @Nullable String findUnknownParam(@Nullable EffectDef def, ApplyOptions options) {
        if (def == null) {
            return null;
        }
        for (String key : options.paramsByName().keySet()) {
            if (def.findParam(key) == null) {
                return key;
            }
        }
        return null;
    }

    /**
     * Parses {@code intensity=0.8 color=#66ccff fadein=1s fadeout=2s fade=1s p0=1 radius=8}.
     */
    private static ParsedOptions parseOptions(@Nullable String text) {
        ApplyOptions options = ApplyOptions.defaults();
        if (text == null || text.isBlank()) {
            return new ParsedOptions(options, null);
        }
        for (String token : text.trim().split("\\s+")) {
            int eq = token.indexOf('=');
            if (eq <= 0 || eq == token.length() - 1) {
                return new ParsedOptions(null, token);
            }
            String key = token.substring(0, eq).toLowerCase(Locale.ROOT);
            String value = token.substring(eq + 1);
            ApplyOptions next = applyOption(options, key, value);
            if (next == null) {
                return new ParsedOptions(null, token);
            }
            options = next;
        }
        return new ParsedOptions(options, null);
    }

    private static @Nullable ApplyOptions applyOption(ApplyOptions options, String key, String value) {
        try {
            switch (key) {
                case "intensity", "i" -> {
                    return options.withIntensity(Values.clamp01(Float.parseFloat(value)));
                }
                case "color", "c" -> {
                    return options.withColor(Values.parseColor(value));
                }
                case "fadein", "fi" -> {
                    return options.withFadeInMs(fadeMillis(value));
                }
                case "fadeout", "fo" -> {
                    return options.withFadeOutMs(fadeMillis(value));
                }
                case "fade" -> {
                    return options.withFadeInMs(fadeMillis(value)).withFadeOutMs(fadeMillis(value));
                }
                default -> {
                    return applyParam(options, key, Float.parseFloat(value));
                }
            }
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static @Nullable ApplyOptions applyParam(ApplyOptions options, String key, float number) {
        if (!Float.isFinite(number)) {
            return null;
        }
        int index = Values.parseParamIndex(key);
        if (index >= 0) {
            return index < ApplyOptions.PARAM_COUNT ? options.withParam(index, number) : null;
        }
        // Whether the name exists is checked for each player separately.
        return ApplyOptions.PARAM_NAME.matcher(key).matches() ? options.withParam(key, number) : null;
    }

    private static int fadeMillis(String value) {
        return (int) Math.min(ApplyOptions.MAX_FADE_MS, Math.max(0L, Durations.parse(value)));
    }

    private static Component statusText(@Nullable ClientStatus status, CommandSender sender) {
        if (status == null) {
            return Lang.get(Lang.Key.STATUS_UNKNOWN, sender);
        }
        Component iris = Lang.yesNo(status.iris(), sender);
        return switch (status.state()) {
            case WORKING -> Lang.get(Lang.Key.STATUS_WORKING, sender, Placeholder.unparsed("text", status.message()));
            case FAILED -> Lang.get(Lang.Key.STATUS_FAILED, sender,
                    Placeholder.unparsed("text", status.message()), Placeholder.component("iris", iris));
            case READY -> Lang.get(Lang.Key.STATUS_READY, sender,
                    Placeholder.unparsed("layers", Integer.toString(status.layers())),
                    Placeholder.component("iris", iris),
                    Placeholder.component("rendering", Lang.yesNo(status.rendering(), sender)));
        };
    }

    private static void send(CommandSender sender, Lang.Key key, TagResolver... resolvers) {
        sender.sendMessage(Lang.get(key, sender, resolvers));
    }

    /**
     * Result of giving an effect to one player. {@code CONTINUE} is internal: the checks passed.
     */
    private enum GiveOutcome { GRANTED, SKIPPED, ABORT, CONTINUE }

    private record ParsedOptions(@Nullable ApplyOptions options, @Nullable String badToken) {
    }
}
