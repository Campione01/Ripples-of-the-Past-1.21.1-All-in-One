package rotp.core.command.commands;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.copy.HistorySurvey;
import rotp.core.subsystems.history.copy.HistorySurvey.Row;
import rotp.core.subsystems.history.copy.HistorySurvey.Way;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * "/jojo_ripples history_survey": for whoever puts a pack together, a table of every block entity and entity type with the
 * way a world rewind brings it back and what it loses. The game stands still while it makes one of each.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class HistorySurveyCommand {
	private static final String NAME = "history_survey";
	private static final String TABLE = "logs/jojo-history-survey.tsv";

	private HistorySurveyCommand() {}

	@SubscribeEvent
	public static void onRegisterCommands(RegisterCommandsEvent event) {
		register(event.getDispatcher());
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal(JojoMod.MOD_ID).then(Commands.literal(NAME)
				.requires(source -> source.hasPermission(2))
				.executes(context -> survey(context.getSource()))));
		JojoCommandsCommand.addCommand(NAME);
	}

	private static int survey(CommandSourceStack source) {
		BlockPos at = BlockPos.containing(source.getPosition());
		while (source.getLevel().getBlockEntity(at) != null) {
			at = at.above();
		}
		List<Row> rows = HistorySurvey.run(source.getLevel(), at);
		List<String> lines = new ArrayList<>();
		lines.add(HistorySurvey.HEADER);
		rows.forEach(row -> lines.add(row.line()));
		try {
			Path table = Path.of(TABLE);
			Files.createDirectories(table.getParent());
			Files.write(table, lines);
		}
		catch (IOException failure) {
			JojoMod.getLogger().warn("Could not write the world history table", failure);
			source.sendFailure(Component.translatable("rotp.commands.history_survey.failed"));
			return 0;
		}
		source.sendSuccess(() -> Component.translatable("rotp.commands.history_survey.success", rows.size(), count(rows, Way.OWN_DATA),
				count(rows, Way.OUTSIDE), count(rows, Way.OBJECT), count(rows, Way.LEFT), TABLE), false);
		return rows.size();
	}

	private static long count(List<Row> rows, Way way) {
		return rows.stream().filter(row -> row.way() == way).count();
	}
}
