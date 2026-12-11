package rotp.addons.ger.client.evolution;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;

import rotp.addons.ger.evolution.GerEvolutionTimeline;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * {@code /gerevo preview [from_tick] [speed]} and {@code /gerevo stop} (DESIGN-ger-evo.md 5.10): the evolution's
 * presentation on the local player's summoned Gold Experience, on this client only; nothing is sent to the server.
 * Speed 0 holds one tick for stills.
 */
public final class GerEvolutionPreviewCommand {
    private GerEvolutionPreviewCommand() {}

    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gerevo")
                .then(Commands.literal("preview")
                        .executes(context -> preview(0, 1.0F))
                        .then(Commands.argument("from_tick",
                                        IntegerArgumentType.integer(0, GerEvolutionTimeline.TOTAL - 1))
                                .executes(context -> preview(
                                        IntegerArgumentType.getInteger(context, "from_tick"), 1.0F))
                                .then(Commands.argument("speed", FloatArgumentType.floatArg(0.0F, 4.0F))
                                        .executes(context -> preview(
                                                IntegerArgumentType.getInteger(context, "from_tick"),
                                                FloatArgumentType.getFloat(context, "speed"))))))
                .then(Commands.literal("stop")
                        .executes(context -> stop())));
    }

    private static int preview(int fromTick, float speed) {
        String refusal = GerEvolutionClient.startPreview(fromTick, speed);
        if (refusal != null) {
            message("Cannot preview: " + refusal, ChatFormatting.RED);
            return 0;
        }
        message("Previewing from tick " + fromTick + " at speed " + speed, ChatFormatting.GRAY);
        return 1;
    }

    private static int stop() {
        boolean stopped = GerEvolutionClient.stopPreview();
        message(stopped ? "Preview stopped" : "No preview is running", ChatFormatting.GRAY);
        return stopped ? 1 : 0;
    }

    private static void message(String text, ChatFormatting color) {
        Minecraft.getInstance().gui.getChat().addMessage(
                Component.literal("[GER evolution] " + text).withStyle(color));
    }
}
