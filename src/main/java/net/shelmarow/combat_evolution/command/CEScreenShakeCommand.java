package net.shelmarow.combat_evolution.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.shelmarow.combat_evolution.api.camera.CEScreenShake;
import net.shelmarow.combat_evolution.api.camera.ScreenShakeEffect;
import net.shelmarow.combat_evolution.api.camera.ScreenShakeMode;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** 使用服务端接口测试晃动，支持自身、指定玩家和执行位置周围的玩家。 */
public final class CEScreenShakeCommand {
    private static final DynamicCommandExceptionType INVALID_MODE = new DynamicCommandExceptionType(
            value -> Component.translatable("command.combat_evolution.shake.invalid_mode", value));
    private static final DynamicCommandExceptionType INVALID_EFFECT = new DynamicCommandExceptionType(
            value -> Component.translatable("command.combat_evolution.shake.invalid_effect", value));

    private CEScreenShakeCommand() { }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("combat_evolution")
                .then(Commands.literal("shake")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> Component.translatable(
                                    "command.combat_evolution.shake.usage"), false);
                            return 1;
                        })
                        .then(effectArguments(Scope.SELF))
                        .then(Commands.literal("play")
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .then(effectArguments(Scope.TARGETS))))
                        .then(Commands.literal("around")
                                .then(Commands.argument("radius", DoubleArgumentType.doubleArg(0.01D))
                                        .then(effectArguments(Scope.AROUND))))
                        .then(Commands.literal("stop")
                                .executes(context -> stop(context, List.of(context.getSource().getPlayerOrException())))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(context -> stop(context, EntityArgument.getPlayers(context, "targets")))))));
    }

    /** 各入口共用参数，后续参数可省略；默认强度二度、持续十刻、每秒八次。 */
    private static RequiredArgumentBuilder<CommandSourceStack, String> effectArguments(Scope scope) {
        return Commands.argument("mode", StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(ScreenShakeMode.values())
                        .map(mode -> mode.name().toLowerCase(Locale.ROOT)), builder))
                .executes(context -> play(context, scope))
                .then(Commands.argument("strength", FloatArgumentType.floatArg(0.0F, ScreenShakeEffect.MAX_STRENGTH))
                        .executes(context -> play(context, scope))
                        .then(Commands.argument("duration", IntegerArgumentType.integer(1, ScreenShakeEffect.MAX_DURATION_TICKS))
                                .executes(context -> play(context, scope))
                                .then(Commands.argument("frequency", FloatArgumentType.floatArg(0.01F, ScreenShakeEffect.MAX_FREQUENCY))
                                        .executes(context -> play(context, scope))
                                        .then(Commands.argument("fade_in", IntegerArgumentType.integer(0, ScreenShakeEffect.MAX_DURATION_TICKS))
                                                .executes(context -> play(context, scope))
                                                .then(Commands.argument("fade_out", IntegerArgumentType.integer(0, ScreenShakeEffect.MAX_DURATION_TICKS))
                                                        .executes(context -> play(context, scope)))))));
    }

    private static int play(CommandContext<CommandSourceStack> context, Scope scope) throws CommandSyntaxException {
        String modeName = StringArgumentType.getString(context, "mode");
        ScreenShakeMode mode;
        try {
            mode = ScreenShakeMode.valueOf(modeName.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw INVALID_MODE.create(modeName);
        }
        int duration = optional(context, "duration", Integer.class, 10);
        ScreenShakeEffect effect;
        try {
            effect = new ScreenShakeEffect(mode, duration,
                    optional(context, "strength", Float.class, 2.0F),
                    optional(context, "frequency", Float.class, 8.0F),
                    optional(context, "fade_in", Integer.class, 0),
                    optional(context, "fade_out", Integer.class, duration));
        } catch (IllegalArgumentException exception) {
            throw INVALID_EFFECT.create(exception.getMessage());
        }

        CommandSourceStack source = context.getSource();
        int recipients;
        if (scope == Scope.AROUND) {
            recipients = CEScreenShake.shakeAround(source.getLevel(), source.getPosition(),
                    DoubleArgumentType.getDouble(context, "radius"), effect);
        } else {
            Collection<ServerPlayer> players = scope == Scope.SELF
                    ? List.of(source.getPlayerOrException()) : EntityArgument.getPlayers(context, "targets");
            players.forEach(player -> CEScreenShake.shake(player, effect));
            recipients = effect.strength() == 0.0F ? 0 : players.size();
        }
        int count = recipients;
        source.sendSuccess(() -> Component.translatable("command.combat_evolution.shake.sent", count,
                mode.name().toLowerCase(Locale.ROOT), effect.strength(), effect.durationTicks(), effect.frequency()), false);
        return recipients;
    }

    private static int stop(CommandContext<CommandSourceStack> context, Collection<ServerPlayer> players) {
        players.forEach(CEScreenShake::stop);
        context.getSource().sendSuccess(() -> Component.translatable("command.combat_evolution.shake.stopped", players.size()), false);
        return players.size();
    }

    private static <T> T optional(CommandContext<CommandSourceStack> context, String name, Class<T> type, T defaultValue) {
        try {
            return context.getArgument(name, type);
        } catch (IllegalArgumentException exception) {
            return defaultValue;
        }
    }

    private enum Scope {
        SELF, TARGETS, AROUND
    }
}
