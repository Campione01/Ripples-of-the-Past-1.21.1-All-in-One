package rotp.core.command.commands;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;

import rotp.core.command.argument.StandArgument;
import rotp.core.command.configpack.PlayerStandAssignmentConfig;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.datapack.DataDrivenStandsLoader;
import rotp.core.powersystem.standpower.type.StandType;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;

import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelResource;

public final class JojoConfigCommand {
	public static final String LITERAL = "jojoconfig";
	private static final String PACK_NAME = "jojoconfig";
	private static final String STATS_FILE = "stats.json";
	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();
	private static final DynamicCommandExceptionType ERROR_GENERATE =
			new DynamicCommandExceptionType(reason -> Component.translatable(
					"commands.jojoconfig.failed", reason));

	private JojoConfigCommand() {}

	public static void register(
			CommandDispatcher<CommandSourceStack> dispatcher,
			CommandBuildContext context) {
		dispatcher.register(Commands.literal(LITERAL)
				.requires(source -> source.hasPermission(2))
				.then(Commands.literal("stand_stats")
						.executes(command -> generateAll(command.getSource(), false))
						.then(Commands.literal("force")
								.executes(command -> generateAll(command.getSource(), true))
								.then(Commands.argument("stand", StandArgument.stand(context))
										.executes(command -> generateSingle(
												command.getSource(),
												StandArgument.getStand(command, "stand"),
												true))))
						.then(Commands.argument("stand", StandArgument.stand(context))
								.executes(command -> generateSingle(
										command.getSource(),
										StandArgument.getStand(command, "stand"),
										false))))
				.then(Commands.literal("folder_link")
						.executes(command -> showFolder(command.getSource())))
				// 1.16 ConfigPackCommand assign_stand
				.then(Commands.literal("assign_stand")
						.then(Commands.literal("add")
								.then(Commands.argument("player", EntityArgument.player())
										.then(Commands.argument("stand", StandArgument.stand(context))
												.executes(command -> assignStand(command.getSource(),
														EntityArgument.getPlayer(command, "player"),
														StandArgument.getStand(command, "stand"))))))
						.then(Commands.literal("remove")
								.then(Commands.argument("player", EntityArgument.player())
										.then(Commands.argument("stand", StandArgument.stand(context))
												.executes(command -> removeAssignedStand(command.getSource(),
														EntityArgument.getPlayer(command, "player"),
														StandArgument.getStand(command, "stand"))))))
						.then(Commands.literal("clear")
								.then(Commands.argument("player", EntityArgument.player())
										.executes(command -> clearAssignedStands(command.getSource(),
												EntityArgument.getPlayer(command, "player")))))
						.then(Commands.literal("clear_all")
								.executes(command -> clearAllAssignedStands(command.getSource())))));
		JojoCommandsCommand.addCommand(LITERAL);
	}

	private static final Dynamic2CommandExceptionType ASSIGN_FAILED_ADD = new Dynamic2CommandExceptionType(
			(stand, player) -> Component.translatable("commands.jojoconfigpack.stand_assign.failed.add", stand, player));
	private static final Dynamic2CommandExceptionType ASSIGN_FAILED_REMOVE = new Dynamic2CommandExceptionType(
			(stand, player) -> Component.translatable("commands.jojoconfigpack.stand_assign.failed.remove", stand, player));
	private static final DynamicCommandExceptionType ASSIGN_FAILED_CLEAR = new DynamicCommandExceptionType(
			player -> Component.translatable("commands.jojoconfigpack.stand_assign.failed.clear", player));
	private static final DynamicCommandExceptionType ASSIGN_FAILED_SAVE = new DynamicCommandExceptionType(
			reason -> Component.translatable("commands.jojoconfigpack.stand_assign.failed.save", reason));

	private static int assignStand(CommandSourceStack source, ServerPlayer player, StandType stand)
			throws CommandSyntaxException {
		if (!PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), stand.getId())) {
			throw ASSIGN_FAILED_ADD.create(stand.name.get(), player.getDisplayName());
		}
		saveStandAssignments(source);
		source.sendSuccess(() -> assignMessage(source, Component.translatable(
				"commands.jojoconfigpack.stand_assign.added", stand.name.get(), player.getDisplayName())), true);
		PlayerStandAssignmentConfig.syncToClient(player);
		return 1;
	}

	private static int removeAssignedStand(CommandSourceStack source, ServerPlayer player, StandType stand)
			throws CommandSyntaxException {
		if (!PlayerStandAssignmentConfig.removeAssignedStand(player.getGameProfile(), stand.getId())) {
			throw ASSIGN_FAILED_REMOVE.create(stand.name.get(), player.getDisplayName());
		}
		saveStandAssignments(source);
		source.sendSuccess(() -> assignMessage(source, Component.translatable(
				"commands.jojoconfigpack.stand_assign.removed", stand.name.get(), player.getDisplayName())), true);
		PlayerStandAssignmentConfig.syncToClient(player);
		return 1;
	}

	private static int clearAssignedStands(CommandSourceStack source, ServerPlayer player)
			throws CommandSyntaxException {
		if (!PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile())) {
			throw ASSIGN_FAILED_CLEAR.create(player.getDisplayName());
		}
		saveStandAssignments(source);
		source.sendSuccess(() -> assignMessage(source, Component.translatable(
				"commands.jojoconfigpack.stand_assign.cleared", player.getDisplayName())), true);
		PlayerStandAssignmentConfig.syncToClient(player);
		return 1;
	}

	private static int clearAllAssignedStands(CommandSourceStack source)
			throws CommandSyntaxException {
		PlayerStandAssignmentConfig.clearAll();
		// 1.16 only cleared the loaded list; the file is emptied too so /reload keeps it cleared
		saveStandAssignments(source);
		source.sendSuccess(() -> assignMessage(source, Component.translatable(
				"commands.jojoconfigpack.stand_assign.cleared_all")), true);
		PlayerStandAssignmentConfig.syncToClients(source.getServer().getPlayerList().getPlayers());
		return 1;
	}

	private static void saveStandAssignments(CommandSourceStack source)
			throws CommandSyntaxException {
		try {
			Path packRoot = ensurePackBase(source.getServer());
			writeJsonFile(PlayerStandAssignmentConfig.filePath(packRoot),
					PlayerStandAssignmentConfig.toJson());
		}
		catch (Exception exception) {
			JojoMod.getLogger().error("Couldn't save Stand assignments", exception);
			String message = exception.getMessage();
			throw ASSIGN_FAILED_SAVE.create(message != null ? message
					: exception.getClass().getSimpleName());
		}
	}

	private static MutableComponent assignMessage(
			CommandSourceStack source, MutableComponent message) {
		message.withStyle(ChatFormatting.GRAY);
		MinecraftServer server = source.getServer();
		Path file = PlayerStandAssignmentConfig.filePath(packRoot(server));
		if (server.isDedicatedServer()) {
			Path world = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
			String relativePath = world.relativize(file).toString().replace(File.separatorChar, '/');
			return message.append(Component.translatableWithFallback(
					"commands.jojoconfigpack.stand_assign.saved_path", " (Saved to %s)",
					Component.literal(relativePath).withStyle(ChatFormatting.AQUA)));
		}
		// Keep the integrated server's link to the file's folder.
		return message.withStyle(style -> style
				.withClickEvent(new ClickEvent(
						ClickEvent.Action.OPEN_FILE, file.getParent().toString()))
				.withHoverEvent(new HoverEvent(
							HoverEvent.Action.SHOW_TEXT,
							Component.translatable(
								"commands.jojoconfigpack.stand_assign.folder_link",
								Component.literal("datapacks").withStyle(ChatFormatting.ITALIC)))));
	}

	private static int generateAll(CommandSourceStack source, boolean force)
			throws CommandSyntaxException {
		try {
			MinecraftServer server = source.getServer();
			Path packRoot = ensurePackBase(server);
			List<StandType> stands = JojoRegistries.DEFAULT_STANDS_REG
					.entrySet().stream()
					.map(entry -> entry.getValue())
					.filter(StandType::isEnabled)
					.sorted(Comparator.comparing(stand -> stand.getId().toString()))
					.toList();
			int written = 0;
			for (StandType stand : stands) {
				if (writeStandStats(packRoot, stand.getId(),
						stand.getStandStats(), force).written()) {
					written++;
				}
			}
			writeReadme(packRoot);
			int writtenCount = written;
			int skipped = stands.size() - writtenCount;
			source.sendSuccess(() -> Component.translatable(
					"commands.jojoconfig.generated_all",
					writtenCount, skipped, pathComponent(source, packRoot)), true);
			sendReloadHint(source);
			return writtenCount;
		}
		catch (Exception exception) {
			throw generationFailure(exception);
		}
	}

	private static int generateSingle(
			CommandSourceStack source, StandType stand, boolean force)
			throws CommandSyntaxException {
		if (stand == null) {
			throw generationFailure(new IllegalArgumentException("Unknown Stand"));
		}
		try {
			Path packRoot = ensurePackBase(source.getServer());
			WriteResult result = writeStandStats(
					packRoot, stand.getId(), stand.getStandStats(), force);
			writeReadme(packRoot);
			source.sendSuccess(() -> Component.translatable(
					result.written()
							? "commands.jojoconfig.generated_single"
							: "commands.jojoconfig.skipped_single",
					stand.getId().toString(),
					pathComponent(source, result.path())), true);
			sendReloadHint(source);
			return result.written() ? 1 : 0;
		}
		catch (Exception exception) {
			throw generationFailure(exception);
		}
	}

	private static int showFolder(CommandSourceStack source)
			throws CommandSyntaxException {
		try {
			Path packRoot = ensurePackBase(source.getServer());
			source.sendSuccess(() -> Component.translatable(
					"commands.jojoconfig.folder",
					pathComponent(source, packRoot)), false);
			return 1;
		}
		catch (Exception exception) {
			throw generationFailure(exception);
		}
	}

	private static void sendReloadHint(CommandSourceStack source) {
		source.sendSuccess(() -> Component.translatable(
				"commands.jojoconfig.reload_hint").withStyle(ChatFormatting.GRAY),
				false);
	}

	/**
	 * The world's jojoconfig pack with its pack.mcmeta: what the settings screen's Stands page writes into too. Server
	 * thread.
	 */
	public static Path ensurePackBase(MinecraftServer server)
			throws IOException {
		Path packRoot = packRoot(server);
		Files.createDirectories(packRoot);
		int packFormat = SharedConstants.getCurrentVersion()
				.getPackVersion(PackType.SERVER_DATA);
		writeJsonFile(packRoot.resolve("pack.mcmeta"), packMetadata(packFormat));
		switchNewPackOn(server);
		return packRoot;
	}

	/**
	 * A pack the server first finds by a look at the folder (/datapack list) or by a reload that does not name it counts as
	 * one an operator has switched off. So the new one is in use from the start; one that is switched off stays off.
	 */
	private static void switchNewPackOn(MinecraftServer server) {
		PackRepository packs = server.getPackRepository();
		String id = packId(server);
		if (packs.isAvailable(id)
				|| server.getWorldData().getDataConfiguration().dataPacks().getDisabled().contains(id)) {
			return;
		}
		packs.reload();
		packs.addPack(id);
	}

	/** What the server's data pack list calls the pack. */
	public static String packId(MinecraftServer server) {
		return "file/" + packRoot(server).getFileName();
	}

	public static Path packRoot(MinecraftServer server) {
		return server.getWorldPath(LevelResource.DATAPACK_DIR)
				.resolve(PACK_NAME).toAbsolutePath().normalize();
	}

	static JsonObject packMetadata(int packFormat) {
		JsonObject pack = new JsonObject();
		pack.addProperty("pack_format", packFormat);
		pack.addProperty("description",
				"Editable Stand stat overrides generated by Ripples of the Past");
		JsonObject root = new JsonObject();
		root.add("pack", pack);
		return root;
	}

	static JsonObject standStatsTemplate(StandStats stats) {
		return stats.makeConfigTemplate().getAsJsonObject();
	}

	static Path standStatsPath(Path packRoot, ResourceLocation standId) {
		return standFilePath(packRoot, standId, STATS_FILE);
	}

	/** A file of the Stand's own folder, which DataDrivenStandsLoader stitches into its config under the file's name. */
	public static Path standFilePath(Path packRoot, ResourceLocation standId, String fileName) {
		Path normalizedRoot = packRoot.toAbsolutePath().normalize();
		Path statsRoot = normalizedRoot.resolve("data")
				.resolve(standId.getNamespace())
				.resolve(DataDrivenStandsLoader.DIRECTORY)
				.normalize();
		Path standRoot = statsRoot.resolve(standId.getPath()).normalize();
		if (!standRoot.startsWith(statsRoot)) {
			throw new IllegalArgumentException(
					"Stand ID escapes generated data root: " + standId);
		}
		return standRoot.resolve(fileName);
	}

	static WriteResult writeStandStats(
			Path packRoot, ResourceLocation standId, StandStats stats,
			boolean force)
			throws IOException {
		Path statsPath = standStatsPath(packRoot, standId);
		if (!force && Files.exists(statsPath)) {
			return new WriteResult(statsPath, false);
		}
		writeJsonFile(statsPath, standStatsTemplate(stats));
		return new WriteResult(statsPath, true);
	}

	static record WriteResult(Path path, boolean written) {}

	public static void writeJsonFile(Path path, JsonElement json) throws IOException {
		Files.createDirectories(path.getParent());
		Files.writeString(path, GSON.toJson(json), StandardCharsets.UTF_8,
				StandardOpenOption.CREATE,
				StandardOpenOption.TRUNCATE_EXISTING,
				StandardOpenOption.WRITE);
	}

	private static void writeReadme(Path packRoot) throws IOException {
		Path readmePath = packRoot.resolve("data")
				.resolve(JojoMod.MOD_ID)
				.resolve(DataDrivenStandsLoader.DIRECTORY)
				.resolve("README.txt");
		Files.createDirectories(readmePath.getParent());
		try (InputStream source = JojoConfigCommand.class.getResourceAsStream(
				"/assets/jojo_ripples/texts/stand_stats_readme.txt")) {
			if (source == null) {
				throw new IOException("Missing Stand stat data-pack README resource");
			}
			Files.copy(source, readmePath, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static Component pathComponent(
			CommandSourceStack source, Path path) {
		Path normalized = path.toAbsolutePath().normalize();
		MutableComponent component = Component.literal(normalized.toString())
				.withStyle(ChatFormatting.AQUA);
		if (!source.getServer().isDedicatedServer()) {
			component.withStyle(style -> style
					.withUnderlined(true)
					.withClickEvent(new ClickEvent(
							ClickEvent.Action.OPEN_FILE, normalized.toString()))
					.withHoverEvent(new HoverEvent(
							HoverEvent.Action.SHOW_TEXT,
							Component.translatable(
									"commands.jojoconfig.open_folder"))));
		}
		return component;
	}

	private static CommandSyntaxException generationFailure(Exception exception) {
		JojoMod.getLogger().error("Failed to generate /jojoconfig data pack", exception);
		String message = exception.getMessage();
		return ERROR_GENERATE.create(message != null ? message
				: exception.getClass().getSimpleName());
	}
}
