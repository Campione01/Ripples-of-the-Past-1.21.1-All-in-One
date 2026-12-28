package rotp.addons.anubis.command;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

import com.mojang.brigadier.Command;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.ledger.Arrival;
import rotp.addons.anubis.ledger.Sighting;
import rotp.addons.anubis.ledger.SpiritLedger;

/** For whoever runs the server: where the one spirit of this world is, and a way to let it be found again. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
public final class AnubisCommands {
    private static final String KEY = "command." + AnubisAddon.MOD_ID + ".";
    private static final int OPERATOR_LEVEL = 2;

    private AnubisCommands() {}

    @SubscribeEvent
    static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("anubis")
                .requires(AnubisCommands::runsTheServer)
                .then(Commands.literal("where").executes(context -> where(context.getSource())))
                .then(Commands.literal("send_back").executes(context -> sendBack(context.getSource()))));
    }

    private static boolean runsTheServer(CommandSourceStack source) {
        return source.hasPermission(OPERATOR_LEVEL)
                || source.getEntity() instanceof ServerPlayer player && player.server.isSingleplayerOwner(player.getGameProfile());
    }

    private static int where(CommandSourceStack source) {
        SpiritLedger ledger = SpiritLedger.get(source.getServer());
        source.sendSuccess(() -> presence(ledger), false);
        for (SwordPart part : SwordPart.values()) {
            Sighting sighting = ledger.sighting(part);
            if (sighting != null) {
                source.sendSuccess(() -> seen(sighting), false);
            }
        }
        Long aloneSince = ledger.aloneSinceEpochMs();
        if (aloneSince != null) {
            source.sendSuccess(() -> text("alone", minutesSince(aloneSince)), false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static Component presence(SpiritLedger ledger) {
        Arrival arrival = ledger.arrival();
        return arrival == null ? text(ledger.presence().getSerializedName())
                : text("found", text("way." + arrival.way().getSerializedName()), arrival.gameDay(), place(arrival.place()));
    }

    private static Component seen(Sighting sighting) {
        return sighting.carrier()
                .map(carrier -> text("seen_with", minutesSince(sighting.epochMs()), carrier, place(sighting.place()), sighting.sword()))
                .orElseGet(() -> text("seen_on_the_ground", minutesSince(sighting.epochMs()), place(sighting.place()), sighting.sword()));
    }

    private static int sendBack(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        if (!Dwellings.goBack(server)) {
            source.sendFailure(text("send_back.nowhere"));
            return 0;
        }
        source.sendSuccess(() -> text("send_back.done"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static long minutesSince(long epochMs) {
        return Math.max(0, TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - epochMs));
    }

    private static String place(GlobalPos place) {
        BlockPos pos = place.pos();
        return String.format(Locale.ROOT, "%d %d %d (%s)", pos.getX(), pos.getY(), pos.getZ(), place.dimension().location());
    }

    private static Component text(String what, Object... with) {
        return Component.translatable(KEY + what, with);
    }
}
