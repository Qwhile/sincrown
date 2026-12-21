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
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.network.SinNetwork;
import com.sincrown.registry.WrathItems;
import net.minecraft.world.item.ItemStack;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinPath;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillTrees;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class SinCommands {
    private SinCommands() {}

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
        event.getDispatcher().register(literal(SinCrown.MODID).requires(s -> s.hasPermission(2))
                .then(literal("track").then(literal("info").executes(c -> track(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player())
                                .executes(c -> track(c.getSource(), EntityArgument.getPlayer(c, "player"))))))
                .then(literal("chaotic").then(literal("grant").then(argument("points", integer(1)).executes(c -> {
                    SinEngine.update(self(c), d -> d.grantChaotic(getInteger(c, "points")));
                    return track(c.getSource(), self(c));
                }))))
                .then(literal("path").then(path))
                .then(literal("boss").then(literal("clear").then(literal("greed")
                        .executes(c -> clearGreed(c, false))
                        .then(literal("sanctum").executes(c -> clearGreed(c, true))))
                        .then(literal("wrath").executes(c -> clearWrath(c, false))
                                .then(literal("sanctum").executes(c -> clearWrath(c, true))))))
                .then(literal("karma").then(karma("add", true)).then(karma("set", false)))
                .then(literal("tier")
                        .then(literal("get").executes(c -> tier(c.getSource(), null, false)))
                        .then(literal("add").then(argument("delta", integer()).executes(c ->
                                tier(c.getSource(), getInteger(c, "delta"), true))))
                        .then(literal("set").then(argument("tier", integer(1, 6)).executes(c ->
                                tier(c.getSource(), getInteger(c, "tier"), false)))))
                .then(literal("guidance").then(literal("reset").executes(c -> guidance(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player()).executes(c ->
                                guidance(c.getSource(), EntityArgument.getPlayer(c, "player"))))))
                .then(literal("stats").executes(c -> stats(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player()).executes(c ->
                                stats(c.getSource(), EntityArgument.getPlayer(c, "player")))))
                .then(literal("mark").then(mark))
                .then(literal("skill").then(reset))
                .then(literal("info").executes(c -> info(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player())
                                .executes(c -> info(c.getSource(), EntityArgument.getPlayer(c, "player"))))));
    }

    private static int tier(CommandSourceStack source, Integer value, boolean add) {
        var server = source.getServer();
        var world = SinWorldData.get(server);
        if (value != null) {
            int next = add ? Math.clamp((long)world.tier() + value, 1, 6) : value;
            if (!add || next != world.tier()) {
                world.setTier(next);
                SinNetwork.worldChanged(server);
            }
        }
        int result = world.tier();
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

    private static int clearWrath(CommandContext<CommandSourceStack> c, boolean sanctum) throws CommandSyntaxException {
        var player = self(c);
        SinEngine.update(player, data -> {
            var cleared = data.defeatWrath();
            var node = SkillTrees.get(SinType.WRATH).get(PathProgress.INCARNATE);
            return !sanctum || node == null ? cleared : cleared.update(SinType.WRATH,
                    cleared.paths().get(SinType.WRATH).grantCapstone(node.id(), node.slot()));
        });
        player.getInventory().placeItemBackInInventory(new ItemStack(WrathItems.CORE.get()));
        player.getInventory().placeItemBackInInventory(new ItemStack(WrathItems.MARK.get()));
        return info(c.getSource(), player);
    }

    private static int clearGreed(CommandContext<CommandSourceStack> c, boolean sanctum) throws CommandSyntaxException {
        var player = self(c);
        SinEngine.update(player, data -> {
            var cleared = data.defeatGreed();
            if (!sanctum) return cleared;
            var node = SkillTrees.get(SinType.GREED).get(PathProgress.SOVEREIGNTY);
            return node == null ? cleared : cleared.update(SinType.GREED,
                    cleared.paths().get(SinType.GREED).grantCapstone(node.id(), node.slot()));
        });
        return info(c.getSource(), player);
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
                .orElse("—") + " | Sin Tier " + world.tier() + " | " + world.cleared().size() + "/6 | " + data.marks());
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
