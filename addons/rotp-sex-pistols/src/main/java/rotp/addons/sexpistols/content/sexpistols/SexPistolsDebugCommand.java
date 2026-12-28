package rotp.addons.sexpistols.content.sexpistols;

import rotp.core.powersystem.standpower.StandPower;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;

import rotp.addons.sexpistols.registry.SexPistolsAttachments;
import rotp.addons.sexpistols.registry.SexPistolsEffects;
import rotp.addons.sexpistols.registry.SexPistolsStands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;

public final class SexPistolsDebugCommand {
    private SexPistolsDebugCommand() {}

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("spdebug")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("hungry")
                                .executes(context ->
                                        setHungry(
                                                context.getSource(),
                                                true)))
                        .then(Commands.literal("reset_hunger")
                                .executes(context ->
                                        setHungry(
                                                context.getSource(),
                                                false)))
                        .then(Commands.literal("joyful")
                                .then(Commands.argument(
                                                "level",
                                                IntegerArgumentType
                                                        .integer(1, 5))
                                        .executes(context ->
                                                joyful(
                                                        context.getSource(),
                                                        IntegerArgumentType
                                                                .getInteger(
                                                                        context,
                                                                        "level")))))
                        .then(Commands.literal("clear_joyful")
                                .executes(context ->
                                        clearJoyful(
                                                context.getSource())))
                        .then(Commands.literal("status")
                                .executes(context ->
                                        status(
                                                context.getSource()))));
    }

    private static int setHungry(
            CommandSourceStack source, boolean hungry)
            throws com.mojang.brigadier.exceptions
                    .CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SexPistolsCoordinator coordinator = coordinator(player);
        if (coordinator == null) {
            return noStand(source);
        }
        coordinator.debugSetHungry(player, hungry);
        int members = coordinator
                .loadedMembers(player.serverLevel())
                .size();
        source.sendSuccess(
                () -> Component.translatable(
                        "commands.rotp_sex_pistols.spdebug.hungry",
                        onOff(hungry),
                        members,
                        seconds(coordinator.hungerTicks())),
                true);
        return members;
    }

    private static int joyful(
            CommandSourceStack source, int level)
            throws com.mojang.brigadier.exceptions
                    .CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (coordinator(player) == null) {
            return noStand(source);
        }
        player.addEffect(new MobEffectInstance(
                SexPistolsEffects.JOYFUL,
                SexPistolsJoyful.DURATION_TICKS,
                level - 1,
                false,
                false,
                true));
        source.sendSuccess(
                () -> Component.translatable(
                        "commands.rotp_sex_pistols.spdebug.joyful",
                        level),
                true);
        return level;
    }

    private static int clearJoyful(
            CommandSourceStack source)
            throws com.mojang.brigadier.exceptions
                    .CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        player.removeEffect(SexPistolsEffects.JOYFUL);
        source.sendSuccess(
                () -> Component.translatable(
                        "commands.rotp_sex_pistols.spdebug.clear_joyful"),
                true);
        return 1;
    }

    private static int status(CommandSourceStack source)
            throws com.mojang.brigadier.exceptions
                    .CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SexPistolsCoordinator coordinator = coordinator(player);
        if (coordinator == null) {
            return noStand(source);
        }
        var members = coordinator.loadedMembers(
                player.serverLevel());
        long eating = members.stream()
                .filter(member -> member.getEatingTicks() > 0)
                .count();
        source.sendSuccess(
                () -> Component.translatable(
                        "commands.rotp_sex_pistols.spdebug.status",
                        onOff(coordinator.isHungry()),
                        seconds(coordinator.hungerTicks()),
                        members.size(),
                        eating,
                        coordinator.selectedNumber()),
                false);
        return members.size();
    }

    private static SexPistolsCoordinator coordinator(
            ServerPlayer player) {
        StandPower power = StandPower.get(player);
        return power != null
                && power.hasPower()
                && power.getPowerType()
                        == SexPistolsStands.SEX_PISTOLS.get()
                && player.hasData(
                        SexPistolsAttachments
                                .SEX_PISTOLS_COORDINATOR)
                ? SexPistolsAttachments.coordinator(player)
                : null;
    }

    private static int noStand(CommandSourceStack source) {
        source.sendFailure(Component.translatable(
                "commands.rotp_sex_pistols.spdebug.no_stand"));
        return 0;
    }

    private static String seconds(int ticks) {
        return String.format(java.util.Locale.ROOT, "%.1f", ticks / 20.0);
    }

    private static Component onOff(boolean value) {
        return Component.translatable(value
                ? "commands.rotp_sex_pistols.spdebug.on"
                : "commands.rotp_sex_pistols.spdebug.off");
    }
}
