package rotp.core.client;

import rotp.core.client.shader.StandDrainProfile;
import rotp.core.client.shader.StandSurfaceComparison;
import rotp.core.core.JojoMod;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * /rotp_stand_drawing optimized|earlier: compares the cheaper translucent Stand drawing with the earlier one in one scene.
 * Registered only on a client started with the Stand drain profile on (-Drotp.standDrainProfile=true); players never
 * see it.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class StandSurfaceComparisonCommand {
	static final String NAME = "rotp_stand_drawing";

	private StandSurfaceComparisonCommand() {}

	@SubscribeEvent
	public static void register(RegisterClientCommandsEvent event) {
		if (!StandDrainProfile.ENABLED) {
			return;
		}
		event.getDispatcher().register(Commands.literal(NAME)
				.then(Commands.literal("optimized").executes(context -> switchTo(context.getSource(), false)))
				.then(Commands.literal("earlier").executes(context -> switchTo(context.getSource(), true))));
	}

	private static int switchTo(CommandSourceStack source, boolean earlier) {
		if (!StandSurfaceComparison.setEarlierDrawing(earlier)) {
			return 0;
		}
		source.sendSuccess(() -> Component.translatable(earlier ? "commands.jojo_ripples.stand_surface.earlier"
				: "commands.jojo_ripples.stand_surface.optimized"), false);
		return 1;
	}
}
