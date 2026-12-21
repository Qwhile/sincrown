package com.sincrown.command;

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
                .then(literal("path").then(path))
                .then(literal("boss").then(literal("clear").then(literal("greed")
                        .executes(c -> clearGreed(c, false))
                        .then(literal("sanctum").executes(c -> clearGreed(c, true))))
                        .then(literal("wrath").executes(c -> clearWrath(c, false))
                                .then(literal("sanctum").executes(c -> clearWrath(c, true))))))
                .then(literal("karma").then(karma("add", true)).then(karma("set", false)))
                .then(literal("tier").then(literal("set").then(argument("tier", integer(1, 6)).executes(c -> {
                    int tier = getInteger(c, "tier");
                    var server = c.getSource().getServer();
                    SinWorldData.get(server).setTier(tier);
                    SinNetwork.worldChanged(server);
                    c.getSource().sendSuccess(() -> Component.literal("Sin Tier " + tier), true);
                    return tier;
                }))))
                .then(literal("mark").then(mark))
                .then(literal("skill").then(reset))
                .then(literal("info").executes(c -> info(c.getSource(), self(c)))
                        .then(argument("player", EntityArgument.player())
                                .executes(c -> info(c.getSource(), EntityArgument.getPlayer(c, "player"))))));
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
