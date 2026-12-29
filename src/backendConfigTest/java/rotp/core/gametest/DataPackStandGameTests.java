package rotp.core.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.datapack.DataDrivenStandsLoader;
import rotp.core.powersystem.standpower.datapack.UsualControls;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * A data pack in the world's datapacks folder, read by the reload /reload makes. One Stand in it that cannot be made is
 * named in the log with what is wrong, and every other Stand of the pack is there.
 */
@GameTestHolder(CommonConfigEditorGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class DataPackStandGameTests {
	private static final String NAMESPACE = CommonConfigEditorGameTests.NAMESPACE;
	private static final String PACK = "rotp_data_pack_stands";
	// read after the broken one: the Stands are made in the order of their ids
	private static final ResourceLocation SOUND = id("z_sound_stand");
	private static final String SOUND_JSON = "{\"baseStand\": \"jojo_ripples:star_platinum\"}";

	private DataPackStandGameTests() {}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 1200, batch = "datapack_stand_class")
	public static void aMisspelledStandClassIsNamedInTheLog(GameTestHelper helper) throws IOException {
		brokenStand(helper, "a_misspelled_class", "{\"standClassUnconfigurable\": \"rotp.core.NoSuchStandType\"}",
				"rotp.core.NoSuchStandType");
	}

	/** Boy II Man's class takes more than a data pack has, so no Stand can be built on him. */
	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 1200, batch = "datapack_stand_base")
	public static void aBaseThatCannotBeCopiedCostsOnlyItsOwnStand(GameTestHelper helper) throws IOException {
		brokenStand(helper, "a_uncopyable_base", "{\"baseStand\": \"jojo_ripples:boy_ii_man\"}", "jojo_ripples:boy_ii_man");
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 1200, batch = "datapack_stand_base_missing")
	public static void aStandOnABaseThatDoesNotExistIsNotMade(GameTestHelper helper) throws IOException {
		brokenStand(helper, "a_missing_base", "{\"baseStand\": \"jojo_ripples:no_such_stand\"}", "jojo_ripples:no_such_stand");
	}

	/** Its power is read before the value that cannot be: the Stand must not keep half of its file. */
	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 1200, batch = "datapack_stand_bad_value")
	public static void aBadValueForAStandOfTheModLeavesItItsBuiltInSettings(GameTestHelper helper) throws IOException {
		StandType stand = ModStands.SILVER_CHARIOT.get();
		double builtIn = stand.getStandStats().getBasePower();
		try (var pack = new Pack(helper)) {
			pack.write(ModStands.SILVER_CHARIOT.getId(),
					"{\"stats\": {\"power\": " + (builtIn + 1) + "}, \"standControlType\": \"SIDEWAYS\"}");
			pack.write(SOUND, SOUND_JSON);
			try (var log = new ErrorLog()) {
				pack.reload();
				helper.assertTrue(log.names(ModStands.SILVER_CHARIOT.getId().toString(), "SIDEWAYS"),
						"the log names the Stand and the value: " + log.lines());
			}
			helper.assertTrue(stand.getStandStats().getBasePower() == builtIn,
					"the Stand took half of its file: power " + stand.getStandStats().getBasePower() + ", built in " + builtIn);
			helper.assertTrue(DataDrivenStandsLoader.isKnownStandId(SOUND), "the pack's other Stand is there");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 1200, batch = "datapack_stand_controls")
	public static void aStandOnABaseHasItsControlsAndSkillsButForWhatItsFileDisables(GameTestHelper helper) throws IOException {
		StandType base = ModStands.STAR_PLATINUM.get();
		ControlSchemeTemplate usual = base.makeDefaultControlSchemeTemplate();
		String disabled = barMoves(usual).iterator().next();
		try (var pack = new Pack(helper)) {
			pack.write(SOUND, "{\"baseStand\": \"jojo_ripples:star_platinum\", \"moveset\": {\"disable\": [\"" + disabled + "\"]}}");
			pack.reload();
			StandType stand = DataDrivenStandsLoader.getDatapackStand(SOUND);
			ControlSchemeTemplate controls = UsualControls.addMissing(stand.makeDefaultControlSchemeTemplate(), stand);
			helper.assertTrue(!usual.defaultGroup.separateBinds.isEmpty()
							&& controls.defaultGroup.separateBinds.keySet().equals(usual.defaultGroup.separateBinds.keySet())
							&& barMoves(controls).equals(barMoves(usual)),
					"the Stand has not its base's controls: " + controls.defaultGroup.separateBinds.keySet() + " " + barMoves(controls));
			helper.assertTrue(stand.getUnlockableSkills().keySet().equals(base.getUnlockableSkills().keySet()),
					"the Stand has not its base's skills: " + stand.getUnlockableSkills().keySet());
			Set<String> moves = new HashSet<>(base.getBaseMoveset().abilities.keySet());
			moves.remove(disabled);
			helper.assertTrue(stand.getBaseMoveset().abilities.keySet().equals(moves),
					"the file disables " + disabled + " alone: " + stand.getBaseMoveset().abilities.keySet());
			helper.assertTrue(stand.getBaseMoveset().abilities.values().stream()
							.allMatch(move -> move.getResourceNamespace().equals(JojoMod.MOD_ID)),
					"a move has not the name and icon it has on the base");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 1200, batch = "datapack_stand_another_base")
	public static void whoeverHasAStandKeepsItWhenItsFileNamesAnotherBase(GameTestHelper helper) throws IOException {
		try (var pack = new Pack(helper)) {
			pack.write(SOUND, "{\"baseStand\": \"jojo_ripples:star_platinum\"}");
			pack.reload();
			StandInstance had = StandInstance.fromExistingStandId(SOUND);
			StandType before = had.getStandType();
			pack.write(SOUND, "{\"baseStand\": \"jojo_ripples:the_world\"}");
			pack.reload();
			helper.assertTrue(DataDrivenStandsLoader.getDatapackStand(SOUND) != before, "setup: the type is the one of before");
			helper.assertTrue(had.standExists() && had.getStandType() == DataDrivenStandsLoader.getDatapackStand(SOUND),
					"the Stand is gone from whoever had it: " + had.getStandType());
		}
		helper.succeed();
	}

	/** Such a file has no controls to give: its moves get those that moves of their kind have on the mod's own Stands. */
	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 1200, batch = "datapack_stand_usual_controls")
	public static void aStandWithoutABaseGetsTheUsualControls(GameTestHelper helper) throws IOException {
		StandType known = ModStands.STAR_PLATINUM.get();
		ControlSchemeTemplate usual = known.makeDefaultControlSchemeTemplate();
		String struck = usual.defaultGroup.separateBinds.entrySet().stream()
				.filter(bind -> bind.getValue().getSecond() == InputKey.LMB).findFirst().orElseThrow().getKey();
		String fromBar = barMoves(usual).iterator().next();
		try (var pack = new Pack(helper)) {
			pack.write(SOUND, "{\"standClassUnconfigurable\": \"" + EntityStandType.class.getName() + "\", \"moveset\": {\"abilities\": {"
					+ "\"mine\": {\"type\": \"" + typeOf(known, struck) + "\"}, \"other\": {\"type\": \"" + typeOf(known, fromBar) + "\"}}}}");
			pack.reload();
			StandType stand = DataDrivenStandsLoader.getDatapackStand(SOUND);
			ControlSchemeTemplate controls = UsualControls.addMissing(stand.makeDefaultControlSchemeTemplate(), stand);
			var mine = controls.defaultGroup.separateBinds.get("mine");
			helper.assertTrue(mine != null && mine.getSecond() == InputKey.LMB && barMoves(controls).contains("other"),
					"the moves have not the usual controls: " + controls.defaultGroup.separateBinds.keySet() + " " + barMoves(controls));
		}
		helper.succeed();
	}

	/** Most add-ons' Stand types are made with the type of their entity as well. */
	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 1200, batch = "datapack_stand_entity_constructor")
	public static void aStandTypeThatAsksForItsEntityCanBeMade(GameTestHelper helper) throws IOException {
		try (var pack = new Pack(helper)) {
			pack.write(SOUND, "{\"standClassUnconfigurable\": \"" + AddonStandType.class.getName()
					+ "\", \"entityType\": \"jojo_ripples:star_platinum\"}");
			pack.reload();
			StandType stand = DataDrivenStandsLoader.getDatapackStand(SOUND);
			helper.assertTrue(stand instanceof AddonStandType, "the Stand was not made of its class: " + stand);
			helper.assertTrue(stand.makeConfigTemplate().get("standClassUnconfigurable").getAsString().equals(AddonStandType.class.getName()),
					"the class cannot be written into a file again");
		}
		helper.succeed();
	}

	/** Made as an add-on makes its own. */
	public static final class AddonStandType extends EntityStandType {
		public AddonStandType(StandStats stats, MovesetBuilder moveset, EntityType<? extends StandEntity> entity, ResourceLocation id) {
			super(stats, moveset, entity, id);
		}
	}

	private static ResourceLocation typeOf(StandType stand, String move) {
		return JojoRegistries.ABILITY_TYPES_REG.getKey(stand.getBaseMoveset().abilities.get(move).abilityType);
	}

	private static Set<String> barMoves(ControlSchemeTemplate controls) {
		Set<String> moves = new LinkedHashSet<>();
		controls.defaultGroup.hotbars.forEach(bar -> bar.slots.forEach(slot -> slot.get(null).values().forEach(moves::add)));
		return moves;
	}

	private static void brokenStand(GameTestHelper helper, String name, String json, String culprit) throws IOException {
		ResourceLocation broken = id(name);
		try (var pack = new Pack(helper)) {
			pack.write(broken, json);
			pack.write(SOUND, SOUND_JSON);
			try (var log = new ErrorLog()) {
				pack.reload();
				helper.assertTrue(log.names(broken.toString(), culprit), "the log names " + broken + " and " + culprit + ": " + log.lines());
			}
			helper.assertTrue(!DataDrivenStandsLoader.isKnownStandId(broken), "a Stand that cannot be made is not there");
			StandType sound = DataDrivenStandsLoader.getDatapackStand(SOUND);
			helper.assertTrue(sound != null && sound.isEnabled(), "the pack's other Stand is there");
		}
		helper.succeed();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
	}

	/** The test's own pack, selected beside the world's; closing it deletes it and reads the world's packs alone again. */
	private static final class Pack implements AutoCloseable {
		private final GameTestHelper helper;
		private final MinecraftServer server;
		private final Path root;
		private final List<String> selectedBefore;

		Pack(GameTestHelper helper) throws IOException {
			this.helper = helper;
			server = helper.getLevel().getServer();
			root = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve(PACK).toAbsolutePath().normalize();
			selectedBefore = List.copyOf(server.getPackRepository().getSelectedIds());
			write(root.resolve("pack.mcmeta"), "{\"pack\": {\"pack_format\": 48, \"description\": \"data pack Stands\"}}");
		}

		void write(ResourceLocation stand, String json) throws IOException {
			write(root.resolve("data").resolve(stand.getNamespace()).resolve(DataDrivenStandsLoader.DIRECTORY)
					.resolve(stand.getPath()).resolve("stand.json"), json);
		}

		private static void write(Path file, String text) throws IOException {
			Files.createDirectories(file.getParent());
			Files.writeString(file, text, StandardCharsets.UTF_8);
		}

		void reload() {
			List<String> selected = new ArrayList<>(selectedBefore);
			selected.add("file/" + PACK);
			Throwable failure = load(selected);
			helper.assertTrue(failure == null, "one Stand must not stop the reload of all data: " + failure);
			helper.assertTrue(server.getPackRepository().getSelectedIds().contains("file/" + PACK), "setup: the pack is not in use");
		}

		private Throwable load(Collection<String> selected) {
			server.getPackRepository().reload();
			CompletableFuture<Void> done = server.reloadResources(selected);
			helper.assertTrue(done.isDone(), "setup: the reload did not finish on the server thread");
			return done.handle((result, failure) -> failure).join();
		}

		@Override
		public void close() throws IOException {
			try (Stream<Path> files = Files.walk(root)) {
				for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
					Files.delete(file);
				}
			}
			Throwable failure = load(selectedBefore);
			helper.assertTrue(failure == null, "the world's own packs must load again: " + failure);
		}
	}

	/** The errors the mod logs while it is open. */
	private static final class ErrorLog implements AutoCloseable {
		private final List<LogEvent> events = Collections.synchronizedList(new ArrayList<>());
		private final LoggerContext context = (LoggerContext) LogManager.getContext(JojoMod.class.getClassLoader(), false);
		private final AbstractAppender appender = new AbstractAppender("data-pack-stand-capture", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				events.add(event.toImmutable());
			}
		};

		ErrorLog() {
			appender.start();
			context.getConfiguration().getRootLogger().addAppender(appender, Level.ERROR, null);
			context.updateLoggers();
		}

		/** One line, with its exception, that names both. */
		boolean names(String stand, String culprit) {
			return lines().stream().anyMatch(line -> line.contains(stand) && line.contains(culprit));
		}

		List<String> lines() {
			synchronized (events) {
				return events.stream().map(event -> event.getMessage().getFormattedMessage()
						+ (event.getThrown() != null ? " / " + event.getThrown() : "")).toList();
			}
		}

		@Override
		public void close() {
			context.getConfiguration().getRootLogger().removeAppender(appender.getName());
			appender.stop();
			context.updateLoggers();
		}
	}
}
