package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.image.SavedImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.journal.SavedDataJournal;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.neoforge.attachment.LevelAttachmentsSavedData;

/**
 * What a whole-world rewind puts back besides chunks, entities and players: each level's day time and weather, its
 * data attachments, and the world saved data of every mod.
 *
 * <p>World saved data is an object its mod fetches from the level's storage by name. It cannot be loaded in place, so
 * the storage's object is replaced by one read from the mark's saved form with the mod's own reader. That reaches a
 * mod that fetches its data each time it uses it. A mod that fetched it once and holds the object would go on with
 * the old one, unsaved; so a name is replaced only if it was fetched again after the mark, and a replaced object that
 * is still changed afterwards is given back to its storage, which takes its name out of every later rewind.</p>
 */
public final class WorldDataWork {
	private static final Logger LOGGER = LogUtils.getLogger();

	private WorldDataWork() {}

	private record Clock(ServerLevel level, ServerLevelData data, long dayBefore, long dayAfter,
			LevelImage.Weather weatherBefore, LevelImage.Weather weatherAfter) {}

	private record Attachments(ServerLevel level, @Nullable CompoundTag before, @Nullable CompoundTag after) {}

	private record Replacement(ServerLevel level, String name, SavedData.Factory<?> factory, @Nullable SavedImage marked,
			@Nullable SavedData fresh, @Nullable SavedData previous) {}

	private record Replaced(ServerLevel level, String name, @Nullable SavedData previous, SavedData installed) {}

	public static final class Plan {
		private final List<Clock> clocks = new ArrayList<>();
		private final List<Attachments> attachments = new ArrayList<>();
		private final List<Replacement> replacements = new ArrayList<>();
		public final List<String> skipped = new ArrayList<>();
		public int restored;

		private int clocksDone;
		private int attachmentsDone;
		private final List<Replaced> replaced = new ArrayList<>();

		public boolean changesTime() {
			return !clocks.isEmpty();
		}
	}

	public static Plan stage(WholeWorldSessionImpl session, MinecraftServer server) {
		Plan plan = new Plan();
		boolean worldData = HistorySettings.rewindSavedData();
		for (ServerLevel level : server.getAllLevels()) {
			LevelImage image = session.levels.get(level.dimension());
			if (image == null) {
				continue;
			}
			if (image.weather != null && level.getLevelData() instanceof ServerLevelData data
					&& !(data instanceof DerivedLevelData)) {
				LevelImage.Weather now = new LevelImage.Weather(data.getClearWeatherTime(), data.getRainTime(),
						data.getThunderTime(), data.isRaining(), data.isThundering());
				if (level.getDayTime() != image.dayTime || !now.equals(image.weather)) {
					plan.clocks.add(new Clock(level, data, level.getDayTime(), image.dayTime, now, image.weather));
				}
			}
			if (worldData) {
				stageAttachments(plan, session, level, image);
				stageSavedData(plan, session, level, image);
			}
		}
		return plan;
	}

	private static void stageAttachments(Plan plan, WholeWorldSessionImpl session, ServerLevel level, LevelImage image) {
		CompoundTag now = Sampler.levelAttachments(level);
		CompoundTag marked = image.attachments != null ? image.attachments.decode() : null;
		CompoundTag before = withoutLeft(now, session);
		CompoundTag after = withoutLeft(marked, session);
		if (before == null ? after != null : !before.equals(after)) {
			plan.attachments.add(new Attachments(level, before, after));
		}
	}

	@Nullable
	private static CompoundTag withoutLeft(@Nullable CompoundTag attachments, WholeWorldSessionImpl session) {
		if (attachments == null) {
			return null;
		}
		for (String id : List.copyOf(attachments.getAllKeys())) {
			if (session.leaves(id)) {
				attachments.remove(id);
			}
		}
		return attachments.isEmpty() ? null : attachments;
	}

	private static void stageSavedData(Plan plan, WholeWorldSessionImpl session, ServerLevel level, LevelImage image) {
		HolderLookup.Provider registries = level.registryAccess();
		SavedDataJournal.Storage storage = (SavedDataJournal.Storage) level.getDataStorage();
		Map<String, SavedData> cache = storage.jojo_ripples$historyCache();
		String where = level.dimension().location() + "/";
		for (Map.Entry<String, SavedImage> entry : image.savedData.entrySet()) {
			String name = entry.getKey();
			SavedImage marked = entry.getValue();
			SavedDataJournal.Entry journal = storage.jojo_ripples$historyEntries().get(name);
			SavedData now = cache.get(name);
			if (now == null || session.leaves(name)) {
				// no object now: nothing has been changed that a fetch would not read from the file again
				continue;
			}
			CompoundTag saved = Sampler.savedData(name, now, registries);
			if (saved == null) {
				plan.skipped.add(where + name + ": cannot be written");
				continue;
			}
			SavedData.Factory<?> factory = journal != null ? journal.factory : null;
			SavedData fresh = null;
			if (marked.data() != null) {
				if (marked.data().sameData(saved)) {
					continue;
				}
			}
			else if (factory != null) {
				// it did not exist at the mark: what it was then is what its mod creates
				try {
					fresh = factory.constructor().get();
				}
				catch (RuntimeException exception) {
					plan.skipped.add(where + name + ": cannot be created");
					continue;
				}
				CompoundTag created = Sampler.savedData(name, fresh, registries);
				if (created == null || created.equals(saved)) {
					continue;
				}
			}
			// the factory is known only for a name fetched while the session was open
			if (factory == null || journal.fetches <= marked.fetchesAtMark()) {
				plan.skipped.add(where + name + ": held by its mod, not fetched since the mark");
				continue;
			}
			plan.replacements.add(new Replacement(level, name, factory, marked, fresh, now));
		}
	}

	public static void apply(Plan plan) {
		for (Clock clock : plan.clocks) {
			plan.clocksDone++;
			set(clock.level(), clock.data(), clock.dayAfter(), clock.weatherAfter());
		}
		for (Attachments step : plan.attachments) {
			plan.attachmentsDone++;
			restore(step.level(), step.before(), step.after());
			plan.restored++;
		}
		for (Replacement step : plan.replacements) {
			ServerLevel level = step.level();
			SavedData target = step.fresh();
			if (target == null) {
				try {
					target = step.factory().deserializer().apply(step.marked().data().decode(), level.registryAccess());
				}
				catch (RuntimeException exception) {
					LOGGER.warn("World history: saved data {} of {} could not be read back and is left as it is",
							step.name(), level.dimension().location(), exception);
					target = null;
				}
				if (target == null) {
					plan.skipped.add(level.dimension().location() + "/" + step.name() + ": cannot be read back");
					continue;
				}
			}
			target.setDirty();
			level.getDataStorage().set(step.name(), target);
			if (step.previous() != null) {
				((SavedDataJournal.Retirable) step.previous()).jojo_ripples$retire(
						new SavedDataJournal.Retired(level.getDataStorage(), step.name()));
			}
			plan.replaced.add(new Replaced(level, step.name(), step.previous(), target));
			plan.restored++;
		}
	}

	public static void undo(Plan plan) {
		for (int index = plan.replaced.size() - 1; index >= 0; index--) {
			Replaced step = plan.replaced.get(index);
			((SavedDataJournal.Storage) step.level().getDataStorage()).jojo_ripples$historyCache()
					.put(step.name(), step.previous());
			if (step.previous() != null) {
				((SavedDataJournal.Retirable) step.previous()).jojo_ripples$retire(null);
				step.previous().setDirty();
			}
		}
		plan.replaced.clear();
		for (int index = plan.attachmentsDone - 1; index >= 0; index--) {
			Attachments step = plan.attachments.get(index);
			restore(step.level(), step.after(), step.before());
		}
		plan.attachmentsDone = 0;
		for (int index = plan.clocksDone - 1; index >= 0; index--) {
			Clock clock = plan.clocks.get(index);
			set(clock.level(), clock.data(), clock.dayBefore(), clock.weatherBefore());
		}
		plan.clocksDone = 0;
	}

	private static void set(ServerLevel level, ServerLevelData data, long dayTime, LevelImage.Weather weather) {
		level.setDayTime(dayTime);
		data.setClearWeatherTime(weather.clearTime());
		data.setRainTime(weather.rainTime());
		data.setThunderTime(weather.thunderTime());
		data.setRaining(weather.raining());
		data.setThundering(weather.thundering());
	}

	private static void restore(ServerLevel level, @Nullable CompoundTag now, @Nullable CompoundTag target) {
		// the level reads its attachments only through this object's constructor
		AttachmentRestore.restore(level, now, target, saved -> new LevelAttachmentsSavedData(level, saved), id -> false);
	}
}
