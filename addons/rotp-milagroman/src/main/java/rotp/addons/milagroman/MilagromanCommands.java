package rotp.addons.milagroman;

import java.util.Comparator;
import java.util.List;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** The original's commands. They say what is so, also when there was nothing to do. */
final class MilagromanCommands {
    private static final double NEAREST_BLOCKS = 16.0;
    private static final int MAX_INTERVAL_SECONDS = 86400;

    private MilagromanCommands() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> event.getDispatcher().register(
                Commands.literal("milagroman").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("curse").then(Commands.argument("target", EntityArgument.player())
                                .executes(MilagromanCommands::curse)))
                        .then(Commands.literal("lift").then(Commands.argument("target", EntityArgument.player())
                                .executes(MilagromanCommands::lift)))
                        .then(Commands.literal("status").then(Commands.argument("target", EntityArgument.player())
                                .executes(MilagromanCommands::status)))
                        .then(Commands.literal("cursevillager").executes(MilagromanCommands::curseVillager))
                        .then(Commands.literal("forceappear").executes(MilagromanCommands::forceAppear))
                        .then(Commands.literal("interval").then(Commands.argument("seconds",
                                IntegerArgumentType.integer(0, MAX_INTERVAL_SECONDS)).executes(MilagromanCommands::interval)))
                        .then(Commands.literal("forcedupe").executes(MilagromanCommands::forceDupe))));
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("commands.milagroman." + key, arguments);
    }

    private static Component statusOf(ServerPlayer target) {
        Ledger ledger = Ledger.get(target.server);
        return ledger.isHost(target.getUUID())
                ? text("status.cursed", target.getDisplayName(), Curse.localKind(target.level()).item.getDescription(), ledger.transfers,
                        MilagromanConfig.dupeIntervalTicks() / SharedConstants.TICKS_PER_SECOND)
                : text("status.free", target.getDisplayName());
    }

    private static int curse(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(context, "target");
        if (Ledger.get(target.server).isHost(target.getUUID())
                || context.getSource().getEntity() != target && Curse.isProof(target, true)) {
            context.getSource().sendFailure(statusOf(target));
            return 0;
        }
        Curse.begin(target, null, List.of());
        context.getSource().sendSuccess(() -> text("curse", target.getDisplayName()), true);
        return 1;
    }

    private static int lift(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(context, "target");
        if (!Ledger.get(target.server).isHost(target.getUUID())) {
            context.getSource().sendFailure(statusOf(target));
            return 0;
        }
        Curse.release(target.server);
        context.getSource().sendSuccess(() -> text("lift", target.getDisplayName()), true);
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(context, "target");
        context.getSource().sendSuccess(() -> statusOf(target), false);
        return 1;
    }

    private static int curseVillager(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        // With a host about, a villager could give it to nobody.
        String host = Ledger.get(player.server).hostName();
        if (!host.isEmpty()) {
            context.getSource().sendFailure(text("curse", host));
            return 0;
        }
        Villager nearest = player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAREST_BLOCKS),
                Curse::canBeCursed).stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        if (nearest == null) {
            context.getSource().sendFailure(text("cursevillager.none"));
            return 0;
        }
        Curse.curseVillager(player.server, nearest);
        context.getSource().sendSuccess(() -> text("cursevillager", nearest.getDisplayName(), nearest.blockPosition().toShortString()), true);
        return 1;
    }

    private static int forceAppear(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        MilagroSpirit.appearBeside(player);
        context.getSource().sendSuccess(() -> text("forceappear"), true);
        return 1;
    }

    private static int interval(CommandContext<CommandSourceStack> context) {
        int seconds = IntegerArgumentType.getInteger(context, "seconds");
        MilagromanConfig.setCommandInterval(seconds);
        context.getSource().sendSuccess(() -> seconds > 0 ? text("interval", seconds) : text("interval.reset"), true);
        return 1;
    }

    private static int forceDupe(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        Ledger ledger = Ledger.get(player.server);
        if (!ledger.isHost(player.getUUID())) {
            context.getSource().sendFailure(text("forcedupe.free"));
            return 0;
        }
        int stacks = Curse.growNow(player, ledger);
        if (stacks == 0) {
            context.getSource().sendFailure(text("forcedupe.full"));
            return 0;
        }
        context.getSource().sendSuccess(() -> text("forcedupe", stacks), true);
        return stacks;
    }
}
