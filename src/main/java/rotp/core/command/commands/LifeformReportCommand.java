package rotp.core.command.commands;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.creature.LifeClassification;

public final class LifeformReportCommand {
	private static final Path REPORT = Path.of("logs", "jojo-lifeforms.txt");

	private LifeformReportCommand() {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("jojo").then(Commands.literal("lifeforms")
				.requires(source -> source.hasPermission(2))
				.then(Commands.literal("report").executes(context -> report(context.getSource())))));
	}

	private static int report(CommandSourceStack source) {
		try {
			Files.createDirectories(REPORT.getParent());
			Files.writeString(REPORT, LifeClassification.report(source.getLevel()));
			source.sendSuccess(() -> Component.translatable("jojo.command.lifeforms.report.success", "logs/jojo-lifeforms.txt"), false);
			return Command.SINGLE_SUCCESS;
		}
		catch (IOException e) {
			JojoMod.getLogger().warn("Could not write the life classification report", e);
			source.sendFailure(Component.translatable("jojo.command.lifeforms.report.failed"));
			return 0;
		}
	}
}
