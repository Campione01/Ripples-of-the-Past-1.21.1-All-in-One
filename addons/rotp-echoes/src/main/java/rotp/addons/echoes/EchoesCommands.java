package rotp.addons.echoes;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.echoes.init.EchoesAttachments;
import rotp.addons.echoes.state.EchoesAct0Awakening;
import rotp.addons.echoes.state.EchoesChatService;
import rotp.addons.echoes.state.EchoesForms;
import rotp.addons.echoes.state.EchoesGravityService;
import rotp.addons.echoes.state.EchoesSoundService;
import rotp.addons.echoes.state.EchoesUserState;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class EchoesCommands {
    // 092 ChatCommand: "/echo \u6e05\u9664\u51bb\u7ed3" releases stuck freezes
    public static final String CLEAR_FREEZE = "\u6e05\u9664\u51bb\u7ed3";
    private static final Set<String> CLEAR_FREEZE_ALIASES =
            Set.of(CLEAR_FREEZE, "clear_freeze", "\u6e05\u9664\u51cd\u7d50");
    // 092 cleared every freeze for anyone; clearing others' needs op 2
    public static final int CLEAR_ALL_PERMISSION = 2;
    private static final int DEV_PERMISSION = 2;
    // the author's own sentence, which he has in no language file
    private static final String PLAYER_ONLY_LITERAL = "This command can only be run by a player";

    private EchoesCommands() {}

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                literal("echo")
                        // the author's ChatCommand.toggleEvolve
                        .then(literal("evolve").executes(EchoesCommands::toggleEvolve))
                        .then(argument(
                                "message",
                                StringArgumentType.greedyString())
                                .executes(context -> {
                                    if (!(context.getSource().getEntity()
                                            instanceof ServerPlayer player)) {
                                        context.getSource().sendFailure(
                                                Component.translatable(
                                                        "rotp_echoes.command"
                                                                + ".player_only"));
                                        return 0;
                                    }
                                    String message =
                                            StringArgumentType.getString(
                                                    context,
                                                    "message");
                                    // 092 checked this before the Stand
                                    if (CLEAR_FREEZE_ALIASES.contains(
                                            message.trim().toLowerCase(Locale.ROOT))) {
                                        boolean all = context.getSource()
                                                .hasPermission(
                                                        CLEAR_ALL_PERMISSION);
                                        int released =
                                                clearFreezes(player, all);
                                        player.displayClientMessage(
                                                Component.translatable(
                                                        all
                                                                ? "rotp_echoes.command"
                                                                        + ".clear_freeze.all"
                                                                : "rotp_echoes.command"
                                                                        + ".clear_freeze.own",
                                                        released)
                                                        .withStyle(
                                                                ChatFormatting.GREEN),
                                                false);
                                        return 1;
                                    }
                                    // 092 talked to ACT3 only
                                    if (!EchoesChatService.isAct3User(player)) {
                                        player.displayClientMessage(
                                                Component.translatable(
                                                        "rotp_echoes.command"
                                                                + ".requires_echoes"),
                                                false);
                                        return 0;
                                    }
                                    EchoesChatService.handleChat(
                                            player, message);
                                    return 1;
                                })));
        event.getDispatcher().register(literal("echoprobability").executes(EchoesCommands::showProbability));
        event.getDispatcher().register(literal("echosoundclear").executes(EchoesCommands::clearSounds));
        event.getDispatcher().register(literal("echodev")
                .requires(source -> source.hasPermission(DEV_PERMISSION))
                .then(literal("infinite_marks").executes(EchoesCommands::toggleInfiniteMarks)));
    }

    private static int toggleEvolve(CommandContext<CommandSourceStack> context) {
        if (!(context.getSource().getEntity() instanceof ServerPlayer player)) {
            context.getSource().sendFailure(Component.translatable("rotp_echoes.command.player_only"));
            return 0;
        }
        EchoesUserState state = RotpEchoes.userState(player);
        state.setAct0AwakeningDisabled(!state.act0AwakeningDisabled());
        player.displayClientMessage(Component.translatable(state.act0AwakeningDisabled()
                ? "rotp_echoes.message.echo0_evolve_off"
                : "rotp_echoes.message.echo0_evolve_on"), true);
        return 1;
    }

    // the author's EchoProbabilityCommand
    private static int showProbability(CommandContext<CommandSourceStack> context) {
        if (!(context.getSource().getEntity() instanceof ServerPlayer player)) {
            context.getSource().sendFailure(Component.translatable("rotp_echoes.message.echo_prob_player_only"));
            return 0;
        }
        StandPower power = StandPower.get(player);
        if (power == null || EchoesForms.actOf(power.getPowerType()) != 0) {
            player.displayClientMessage(Component.translatable("rotp_echoes.message.echo_prob_no_stand"), false);
            return 0;
        }
        EchoesAct0Awakening.sendProbabilityInfo(player);
        return 1;
    }

    // the author's SoundClearCommand; his emptied two lists nothing ever filled, this does what his sentence says
    private static int clearSounds(CommandContext<CommandSourceStack> context) {
        if (!(context.getSource().getEntity() instanceof ServerPlayer player)) {
            context.getSource().sendFailure(Component.literal(PLAYER_ONLY_LITERAL));
            return 0;
        }
        EchoesSoundService.clearMarks(player);
        EchoesSoundService.cancelAllGives(player);
        player.displayClientMessage(Component.literal("Cleared your sound marks and attachments"), true);
        return 1;
    }

    // the author's EchoDevCommand
    private static int toggleInfiniteMarks(CommandContext<CommandSourceStack> context) {
        if (!(context.getSource().getEntity() instanceof ServerPlayer player)) {
            context.getSource().sendFailure(Component.literal(PLAYER_ONLY_LITERAL));
            return 0;
        }
        EchoesUserState state = RotpEchoes.userState(player);
        state.setInfiniteSoundMarks(!state.infiniteSoundMarks());
        player.displayClientMessage(Component.translatable(state.infiniteSoundMarks()
                ? "rotp_echoes.message.echodev_infinite_marks_on"
                : "rotp_echoes.message.echodev_infinite_marks_off"), false);
        return 1;
    }

    // caller's own hand and target freezes; every one with op level 2
    public static int clearFreezes(ServerPlayer caller, boolean all) {
        List<LivingEntity> frozen = new ArrayList<>();
        for (ServerLevel level : caller.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity living
                        && living.hasData(EchoesAttachments.FREEZE_STATE)
                        && RotpEchoes.freezeState(living).active()
                        && (all || caller.getUUID().equals(
                                RotpEchoes.freezeState(living).owner()))) {
                    frozen.add(living);
                }
            }
        }
        frozen.forEach(EchoesGravityService::releaseFrozenTarget);
        return frozen.size();
    }
}
