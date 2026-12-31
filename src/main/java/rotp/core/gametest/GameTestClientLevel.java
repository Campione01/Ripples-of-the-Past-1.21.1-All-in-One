package rotp.core.gametest;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.WritableLevelData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.LevelTickAccess;

/**
 * For a game test, the core's and an add-on's alike: a client's level on a dedicated server, with the blocks of the server's
 * level and the entities it was told of, without a renderer or a client.
 */
public final class GameTestClientLevel extends Level {
	private final ServerLevel source;
	private final EntityLookup<Entity> visible = new EntityLookup<>();
	private final EntitySectionStorage<Entity> sections = new EntitySectionStorage<>(Entity.class, key -> Visibility.TRACKED);
	private final LevelEntityGetter<Entity> tracked = new LevelEntityGetterAdapter<>(visible, sections);

	public GameTestClientLevel(ServerLevel source) {
		super((WritableLevelData) source.getLevelData(), source.dimension(), source.registryAccess(),
				source.dimensionTypeRegistration(), source::getProfiler, true, false, 0L, 0);
		this.source = source;
	}

	/** A copy made in this level takes the place of the server's entity. */
	void track(Entity copy, Entity original) {
		copy.setId(original.getId());
		copy.setUUID(original.getUUID());
		copy.setPos(original.position());
		add(copy);
	}

	/** Has entities built in the server's level tick as this client's while {@code scene} runs, and takes them back after it. */
	public void play(Runnable scene, Entity... entities) {
		List<EntitySection<Entity>> places = new ArrayList<>();
		for (Entity entity : entities) {
			setLevel(entity, this);
			places.add(add(entity));
		}
		try {
			scene.run();
		}
		finally {
			for (int i = 0; i < entities.length; i++) {
				places.get(i).remove(entities[i]);
				visible.remove(entities[i]);
				setLevel(entities[i], source);
			}
		}
	}

	private EntitySection<Entity> add(Entity entity) {
		visible.add(entity);
		EntitySection<Entity> section = sections.getOrCreateSection(SectionPos.asLong(entity.blockPosition()));
		section.add(entity);
		return section;
	}

	private static void setLevel(Entity entity, Level level) {
		try {
			Method set = Entity.class.getDeclaredMethod("setLevel", Level.class);
			set.setAccessible(true);
			set.invoke(entity, level);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Fixture: cannot move " + entity + " to the other side", e);
		}
	}

	@Override public Entity getEntity(int id) { return tracked.get(id); }
	@Override public List<? extends Player> players() { return List.of(); }
	@Override public ChunkSource getChunkSource() { return source.getChunkSource(); }
	@Override protected LevelEntityGetter<Entity> getEntities() { return tracked; }
	@Override public LevelTickAccess<Block> getBlockTicks() { throw new UnsupportedOperationException(); }
	@Override public LevelTickAccess<Fluid> getFluidTicks() { throw new UnsupportedOperationException(); }
	@Override public TickRateManager tickRateManager() { return source.tickRateManager(); }
	@Override public FeatureFlagSet enabledFeatures() { return source.enabledFeatures(); }
	@Override public RecipeManager getRecipeManager() { return source.getRecipeManager(); }
	@Override public PotionBrewing potionBrewing() { return source.potionBrewing(); }
	@Override public Scoreboard getScoreboard() { return source.getScoreboard(); }
	@Override public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) { return source.getUncachedNoiseBiome(x, y, z); }
	@Override public float getShade(Direction direction, boolean shade) { return 1.0F; }
	@Override public String gatherChunkSourceStats() { return "tracked entities only"; }
	@Override public MapItemSavedData getMapData(MapId id) { throw new UnsupportedOperationException(); }
	@Override public void setMapData(MapId id, MapItemSavedData data) { throw new UnsupportedOperationException(); }
	@Override public MapId getFreeMapId() { throw new UnsupportedOperationException(); }
	@Override public void setDayTimeFraction(float fraction) { throw new UnsupportedOperationException(); }
	@Override public float getDayTimeFraction() { return 0.0F; }
	@Override public void setDayTimePerTick(float rate) { throw new UnsupportedOperationException(); }
	@Override public float getDayTimePerTick() { return 1.0F; }
	@Override public void sendBlockUpdated(BlockPos pos, BlockState before, BlockState after, int flags) {}
	@Override public void destroyBlockProgress(int breaker, BlockPos pos, int progress) {}
	@Override public void levelEvent(Player player, int type, BlockPos pos, int data) {}
	@Override public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}
	@Override public void playSeededSound(Player player, double x, double y, double z, Holder<SoundEvent> sound,
			SoundSource category, float volume, float pitch, long seed) {}
	@Override public void playSeededSound(Player player, Entity entity, Holder<SoundEvent> sound,
			SoundSource category, float volume, float pitch, long seed) {}
}
