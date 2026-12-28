package rotp.core.gametest;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.config.editor.CommonConfigEditor;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.HistorySettings;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HistorySettingsGameTests {
	private static final String WORLD = "Whole-world rewind.maxMemoryMiB";
	private static final String CHAIN = "Whole-world rewind.chainMaxMemoryMiB";
	private static final String VERSION = "historyConfigVersion";
	private static final long MIB = 1_048_576L;

	private HistorySettingsGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void historyMemoryDefaultsAlsoApplyBeforeLoad(GameTestHelper helper) {
		CommentedConfig fresh = CommentedConfig.inMemory();
		HistorySettings.SPEC.correct(fresh);
		helper.assertTrue(fresh.getInt(WORLD) == 256 && fresh.getInt(CHAIN) == 256,
				"New history limits in MiB were " + fresh.getInt(WORLD) + " and " + fresh.getInt(CHAIN));
		helper.assertTrue(fresh.getInt("Fate ledger.fateMaxMemoryMiB") == 64 && fresh.getInt("Whole-world rewind.pendingMaxMiB") == 32,
				"The fate and pending budgets must stay independent");
		ILoadedConfig original = registeredHistory().getLoadedConfig();
		try {
			HistorySettings.SPEC.acceptConfig(null);
			helper.assertTrue(HistorySettings.maxMemoryBytes() == 256 * MIB && HistorySettings.chainMaxBytes() == 256 * MIB,
					"Before loading, both history limits must be 256 MiB");
		}
		finally {
			HistorySettings.SPEC.acceptConfig(original);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void historyMemoryMigratesEachOldDefaultOnlyOnce(GameTestHelper helper) {
		ModConfig history = registeredHistory();
		ILoadedConfig original = history.getLoadedConfig();
		try {
			checkMigration(helper, history, 64, 64, 256, 256);
			checkMigration(helper, history, 64, 96, 256, 96);
			checkMigration(helper, history, 48, 64, 48, 256);
			checkMigration(helper, history, 48, 96, 48, 96);
		}
		finally {
			HistorySettings.SPEC.acceptConfig(original);
		}
		helper.assertTrue(CommonConfigEditor.entries().stream().noneMatch(entry -> entry.key().equals(VERSION)),
				"The history migration version must stay out of the settings editor");
		helper.succeed();
	}

	private static ModConfig registeredHistory() {
		return ModConfigs.getModConfigs(JojoMod.MOD_ID).stream().filter(config -> config.getSpec() == HistorySettings.SPEC)
				.findFirst().orElseThrow();
	}

	private static void checkMigration(GameTestHelper helper, ModConfig history, int world, int chain, int expectedWorld, int expectedChain) {
		var mod = ModList.get().getModContainerById(JojoMod.MOD_ID).orElseThrow();
		ILoadedConfig file = memoryFile(history);
		file.config().set(WORLD, world);
		file.config().set(CHAIN, chain);
		HistorySettings.SPEC.correct(file.config());
		HistorySettings.SPEC.acceptConfig(file);
		mod.acceptEvent(new ModConfigEvent.Loading(history));
		helper.assertTrue(HistorySettings.maxMemoryBytes() == expectedWorld * MIB && HistorySettings.chainMaxBytes() == expectedChain * MIB,
				"Legacy history limits " + world + "/" + chain + " MiB loaded as " + file.config().getInt(WORLD) + "/" + file.config().getInt(CHAIN));
		helper.assertTrue(file.config().getInt(VERSION) == 1
				&& file.config().getInt(WORLD) == expectedWorld && file.config().getInt(CHAIN) == expectedChain,
				"Save both history limits and the version together exactly once");

		file.config().set(WORLD, 64);
		file.config().set(CHAIN, 64);
		HistorySettings.SPEC.acceptConfig(file);
		mod.acceptEvent(new ModConfigEvent.Reloading(history));
		mod.acceptEvent(new ModConfigEvent.Loading(history));
		helper.assertTrue(HistorySettings.maxMemoryBytes() == 64 * MIB && HistorySettings.chainMaxBytes() == 64 * MIB,
				"User-selected 64 MiB limits must survive reload and restart");
	}

	// Exercise the registered listeners without saving a GameTest's settings to the server config.
	private static ILoadedConfig memoryFile(ModConfig history) {
		try {
			var constructor = history.getLoadedConfig().getClass()
					.getDeclaredConstructor(CommentedConfig.class, java.nio.file.Path.class, ModConfig.class);
			constructor.setAccessible(true);
			return (ILoadedConfig) constructor.newInstance(CommentedConfig.inMemory(), null, history);
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError("Could not create a pathless history config", exception);
		}
	}
}
