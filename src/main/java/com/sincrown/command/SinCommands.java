package com.sincrown.command;

import com.sincrown.sin.Guidance;
import com.sincrown.sin.CombatHud;
import com.sincrown.network.PlayerStatsHudPayload.Field;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.network.SinNetwork;
import com.sincrown.network.SoundDebugPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import com.sincrown.registry.WrathItems;
import com.sincrown.registry.GluttonyItems;
import com.sincrown.registry.SlothItems;
import com.sincrown.registry.LustItems;
import com.sincrown.registry.GreedItems;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.Milestones;
import net.minecraft.world.item.ItemStack;
import com.sincrown.sin.SinEngine;
import com.sincrown.seed.SinSeed;
import com.sincrown.seed.SinSeeds;
import com.sincrown.sin.SinPath;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillTrees;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class SinCommands {
    private static final java.util.Set<java.util.UUID> SOUND_DEBUG = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Set<java.util.UUID> NO_COOLDOWN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private SinCommands() {}

    private static LiteralArgumentBuilder<CommandSourceStack> seedCommands() {
        var set = argument("host", EntityArgument.entity());
        for (var grade : SinSeed.Grade.values()) if (grade != SinSeed.Grade.NONE)
            set.then(literal(grade.getSerializedName()).executes(c -> seed(c, grade, false)));
        return literal("seed")
                .then(literal("inspect").then(argument("host", EntityArgument.entity()).executes(c -> seed(c, null, false))))
                .then(literal("set").then(set))
                .then(literal("awaken").then(argument("host", EntityArgument.entity()).executes(c -> seed(c, null, true))));
    }

    private static int seed(CommandContext<CommandSourceStack> c, SinSeed.Grade grade, boolean awaken) throws CommandSyntaxException {
        var source = c.getSource();
        if (!(EntityArgument.getEntity(c, "host") instanceof net.minecraft.world.entity.LivingEntity host)
                || !SinSeeds.eligible(host) || (grade != null && host.getData(SinData.SEED).hatch().isPresent())
                || (awaken && !SinSeeds.awaken(host, source.getEntity() instanceof ServerPlayer p
                        ? p.getData(SinData.PLAYER).main() : java.util.Optional.empty()))) {
            source.sendFailure(Component.translatable("message.sincrown.sin_seed_invalid"));
            return 0;
        }
        if (grade != null) host.setData(SinData.SEED, SinSeed.dormant(grade));
        var state = host.getData(SinData.SEED);
        source.sendSuccess(() -> Component.literal(host.getScoreboardName() + ": rolled=" + state.rolled()
                + ", grade=" + state.grade() + ", awakened=" + state.awakened() + ", pending=" + state.hatch().isPresent()), false);
        return 1;
    }

    public static void register(RegisterCommandsEvent event) {
        var path = literal("set");
        var mark = literal("grant");
        var reset = literal("reset").executes(c -> reset(c, current(c)));
        for (var type : SinType.values()) {
            var id = type.getSerializedName();
            if (SinPath.get(type).implemented()) path.then(literal(id).executes(c -> {
                SinEngine.select(self(c), type);
                return info(c.getSource(), self(c));
            }));
            mark.then(literal(id).executes(c -> {
                SinEngine.update(self(c), d -> d.grant(type));
                return info(c.getSource(), self(c));
            }));
            reset.then(literal(id).executes(c -> reset(c, type)));
        }
        var victory = literal("clear");
        victory.then(literal("pride").executes(c -> {
            var p = self(c);
            SinEngine.update(p, d -> d.update(SinType.PRIDE,
                    d.paths().get(SinType.PRIDE).grantCapstone("eclipse_throne", 4)));
            return info(c.getSource(), p);
        }));
        for (var type : java.util.List.of(SinType.ENVY, SinType.GREED, SinType.WRATH, SinType.GLUTTONY, SinType.SLOTH, SinType.LUST)) {
            victory.then(literal(type.getSerializedName()).executes(c -> clear(self(c), type, false, c.getSource()))
                    .then(literal("sanctum").executes(c -> clear(self(c), type, true, c.getSource()))));
        }
        event.getDispatcher().register(literal(SinCrown.MODID).requires(s -> s.hasPermission(2))
                .then(seedCommands())
                .then(literal("track").then(literal("info").executes(c -> track(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player())
                                .executes(c -> track(c.getSource(), EntityArgument.getPlayer(c, "player"))))))
                .then(literal("chaotic").then(literal("grant").then(argument("points", integer(1)).executes(c -> {
                    SinEngine.update(self(c), d -> d.grantChaotic(getInteger(c, "points")));
                    return track(c.getSource(), self(c));
                }))))
                .then(literal("path").then(path))
                .then(literal("boss").then(victory))
                .then(literal("karma").then(karma("add", true)).then(karma("set", false)))
                .then(literal("tier")
                        .then(literal("get").executes(c -> tier(c.getSource(), null, false)))
                        .then(literal("add").then(argument("delta", integer()).executes(c ->
                                tier(c.getSource(), getInteger(c, "delta"), true))))
                        .then(literal("set").then(argument("tier", integer(1, SinWorldData.MAX_TIER)).executes(c ->
                                tier(c.getSource(), getInteger(c, "tier"), false)))))
                .then(literal("guidance").then(literal("reset").executes(c -> guidance(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player()).executes(c ->
                                guidance(c.getSource(), EntityArgument.getPlayer(c, "player"))))))
                .then(literal("stats").executes(c -> stats(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player()).executes(c ->
                                stats(c.getSource(), EntityArgument.getPlayer(c, "player")))))
                .then(literal("mark").then(mark))
                .then(literal("skill").then(reset))
                .then(literal("debug")
                        .then(literal("sound")
                                .executes(c -> soundDebug(c.getSource(), self(c), null))
                                .then(literal("on").executes(c -> soundDebug(c.getSource(), self(c), true)))
                                .then(literal("off").executes(c -> soundDebug(c.getSource(), self(c), false))))
                        .then(literal("cooldown")
                                .executes(c -> cooldownDebug(c.getSource(), self(c), null))
                                .then(literal("on").executes(c -> cooldownDebug(c.getSource(), self(c), true)))
                                .then(literal("off").executes(c -> cooldownDebug(c.getSource(), self(c), false)))))
                .then(literal("info").executes(c -> info(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player())
                                .executes(c -> info(c.getSource(), EntityArgument.getPlayer(c, "player"))))));
    }

    private static int soundDebug(CommandSourceStack source, ServerPlayer player, Boolean enabled) {
        boolean next = enabled != null ? enabled : !SOUND_DEBUG.contains(player.getUUID());
        if (next) SOUND_DEBUG.add(player.getUUID());
        else SOUND_DEBUG.remove(player.getUUID());
        PacketDistributor.sendToPlayer(player, new SoundDebugPayload(next));
        source.sendSuccess(() -> Component.translatable("command.sincrown.sound_debug." + (next ? "on" : "off")), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int cooldownDebug(CommandSourceStack source, ServerPlayer player, Boolean enabled) {
        boolean next = enabled != null ? enabled : !NO_COOLDOWN.contains(player.getUUID());
        if (next) NO_COOLDOWN.add(player.getUUID());
        else NO_COOLDOWN.remove(player.getUUID());
        source.sendSuccess(() -> Component.translatable("command.sincrown.cooldown_debug." + (next ? "on" : "off")), false);
        return Command.SINGLE_SUCCESS;
    }

    /** Debug no-cooldown mode: skill casts skip their cooldown gate and never start a timer. */
    public static boolean noCooldown(java.util.UUID player) {
        return NO_COOLDOWN.contains(player);
    }

    public static void logout(ServerPlayer player) {
        SOUND_DEBUG.remove(player.getUUID());
        NO_COOLDOWN.remove(player.getUUID());
    }

    private static int tier(CommandSourceStack source, Integer value, boolean add) {
        var server = source.getServer();
        var world = SinWorldData.get(server);
        if (value != null) {
            int next = add ? Math.clamp((long)world.tier() + value, 1, SinWorldData.MAX_TIER) : value;
            if (!add || next != world.tier()) {
                world.setTier(next);
                SinNetwork.worldChanged(server);
            }
        }
        int result = source.getEntity() instanceof ServerPlayer p ? world.tier(p) : world.tier();
        source.sendSuccess(() -> Component.literal("Sin Tier " + result), value != null);
        return result;
    }

    private static int guidance(CommandSourceStack source, ServerPlayer player) {
        Guidance.restart(player);
        source.sendSuccess(() -> Component.translatable("command.sincrown.guidance_reset", player.getDisplayName()), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int stats(CommandSourceStack source, ServerPlayer player) {
        var data = player.getData(SinData.PLAYER);
        var stats = CombatHud.snapshot(player);
        var cleared = Component.empty();
        for (var sin : SinType.values()) if (data.cleared(sin)) {
            if (!cleared.getSiblings().isEmpty()) cleared.append(" / ");
            cleared.append(Component.translatable(SinPath.get(sin).translationKey()));
        }
        if (cleared.getSiblings().isEmpty()) cleared.append("—");
        var path = data.main().map(s -> Component.translatable(SinPath.get(s).translationKey())).orElse(Component.literal("—"));
        int karma = data.main().map(s -> data.paths().get(s).karma()).orElse(0);
        source.sendSuccess(() -> Component.translatable("command.sincrown.stats", player.getDisplayName(), path, karma,
                stats.get(Field.ATTACK), stats.get(Field.ARMOR), stats.get(Field.TOUGHNESS), stats.get(Field.GUARD),
                stats.get(Field.SHIELD), cleared), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int clear(ServerPlayer player, SinType type, boolean sanctum, CommandSourceStack source) {
        SinEngine.completeDimension(player.server, type, java.util.Set.of(player.getUUID()));
        SinEngine.update(player, data -> {
            var cleared = switch (type) {
                case ENVY -> data.defeatEnvy();
                case GREED -> data.defeatGreed();
                case WRATH -> data.defeatWrath();
                case GLUTTONY -> data.defeatGluttony();
                case SLOTH -> data.defeatSloth();
                case LUST -> data.defeatLust();
                default -> throw new IllegalArgumentException(type.toString());
            };
            if (sanctum && (type == SinType.SLOTH || type == SinType.LUST))
                return cleared.update(type, cleared.paths().get(type).grantCapstone(SinData.capstoneId(type), 4));
            var node = SkillTrees.get(type).get(SinData.capstoneId(type));
            return !sanctum || node == null ? cleared : cleared.update(type,
                    cleared.paths().get(type).grantCapstone(node.id(), node.slot()));
        });
        var rewards = switch (type) {
            case ENVY -> java.util.List.of(EnvyItems.CORE.get(), EnvyItems.MARK.get());
            case GREED -> java.util.List.of(GreedItems.CORE.get(), GreedItems.MARK.get());
            case GLUTTONY -> java.util.List.of(GluttonyItems.CORE.get(), GluttonyItems.MARK.get());
            case WRATH -> java.util.List.of(WrathItems.CORE.get(), WrathItems.MARK.get());
            case SLOTH -> java.util.List.of(SlothItems.CORE.get(), SlothItems.MARK.get());
            case LUST -> java.util.List.of(LustItems.CORE.get(), LustItems.MARK.get());
            default -> throw new IllegalArgumentException(type.toString());
        };
        for (var item : rewards) player.getInventory().placeItemBackInInventory(new ItemStack(item));
        Milestones.refresh(player);
        return info(source, player);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> karma(String verb, boolean add) {
        var root = literal(verb);
        var value = integer(add ? Integer.MIN_VALUE : 0);
        root.then(argument("amount", value).executes(c -> modifyKarma(c, current(c), add)));
        for (var type : SinType.values()) {
            root.then(literal(type.getSerializedName()).then(argument("amount", value)
                    .executes(c -> modifyKarma(c, type, add))));
        }
        return root;
    }

    private static ServerPlayer self(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getSource().getPlayerOrException();
    }

    private static SinType current(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return self(c).getData(SinData.PLAYER).main().orElseThrow(() ->
                new SimpleCommandExceptionType(Component.translatable("command.sincrown.no_path")).create());
    }

    private static int modifyKarma(CommandContext<CommandSourceStack> c, SinType sin, boolean add)
            throws CommandSyntaxException {
        SinEngine.karma(self(c), sin, getInteger(c, "amount"), add);
        return info(c.getSource(), self(c));
    }

    private static int reset(CommandContext<CommandSourceStack> c, SinType sin) throws CommandSyntaxException {
        SinEngine.update(self(c), d -> d.update(sin, d.paths().get(sin).reset()));
        return info(c.getSource(), self(c));
    }

    private static int track(CommandSourceStack source, ServerPlayer player) {
        var d = player.getData(SinData.PLAYER);
        var msg = Component.literal(player.getScoreboardName() + " · ")
                .append(Component.translatable("track.sincrown.pool", d.chaoticKarma(), d.chaoticPoints()));
        for (var type : SinType.values()) if (SinPath.get(type).implemented()) {
            String state = type == d.main().orElse(null) ? "main" : d.mastered() ? "restored" : "sealed";
            msg.append("\n").append(Component.translatable(SinPath.get(type).translationKey()))
                    .append(" · " + d.paths().get(type).karma() + " · ")
                    .append(Component.translatable(d.isMastered(type) ? "track.sincrown.mastered" : "track.sincrown.incomplete"))
                    .append(" · ").append(Component.translatable("track.sincrown." + state));
        }
        source.sendSuccess(() -> msg, false);
        return Command.SINGLE_SUCCESS;
    }

    private static int info(CommandSourceStack source, ServerPlayer player) {
        var data = player.getData(SinData.PLAYER);
        var world = SinWorldData.get(player.server);
        var message = Component.literal(player.getScoreboardName() + " | " + data.main().map(SinType::getSerializedName)
                .orElse("—") + " | Sin Tier " + world.tier(player) + " | " + world.personalClears(player) + "/6 | " + data.marks());
        for (var sin : SinType.values()) {
            var path = data.paths().get(sin);
            message.append("\n").append(Component.translatable("command.sincrown.progress",
                    Component.translatable(SinPath.get(sin).translationKey()), path.karma(), data.rank(sin),
                    path.points(), path.unlocked().size()));
        }
        source.sendSuccess(() -> message, false);
        return Command.SINGLE_SUCCESS;
    }
}
