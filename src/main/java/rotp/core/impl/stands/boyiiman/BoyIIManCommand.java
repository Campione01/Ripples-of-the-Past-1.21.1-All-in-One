package rotp.core.impl.stands.boyiiman;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** The donor's /b2m accept and /b2m decline, which the challenge's chat buttons run. */
public final class BoyIIManCommand {
	private BoyIIManCommand() {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("b2m")
				.then(Commands.literal("accept").executes(ctx -> {
					BoyIIManMatches.accept(ctx.getSource().getPlayerOrException());
					return 1;
				}))
				.then(Commands.literal("decline").executes(ctx -> {
					BoyIIManMatches.decline(ctx.getSource().getPlayerOrException());
					return 1;
				})));
	}
}
