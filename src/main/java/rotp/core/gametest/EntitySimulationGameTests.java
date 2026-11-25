package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerBlockDestroyTracker;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * EntitySimulations: a copy that an add-on keeps outside the world with its real entity's int id (King Crimson's
 * Epitaph) leaves the core's id-keyed and level-wide state alone. Stopped time keeps holding the real cow where it froze
 * whatever is asked of the copy, and runs no resume work queued on it; a simulated Stand user starts no time stop; block
 * destroy progress a copy deals is not recorded. Every stop is put and removed within the test's first tick, so it holds
 * no neighbour cell of its batch.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EntitySimulationGameTests {
	private static final ResourceLocation OWNER = JojoMod.resLoc("entity_simulation_test");
	// apart from the other time stop tests' ids
	private static int nextStopId = -7_360_000;

	private EntitySimulationGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void stoppedTimeTakesNothingFromACopyWithItsRealEntitysId(GameTestHelper helper) {
		TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
		Cow real = cow(helper, 2);
		Cow copy = copyOf(helper, real);
		int stop = nextStopId--;
		int[] resumed = new int[1];
		EntitySimulations.register(OWNER, entity -> entity == copy);
		try {
			helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(stop, 200, 200,
					new ChunkPos(real.blockPosition()), 2, -1, "entity_simulation_test")), "Could not stop time");
			helper.assertTrue(state.interruptTickEarly(real) && real.isNoAi(), "Setup: the real cow did not freeze");
			Vec3 frozenAt = real.position();
			copy.setPos(frozenAt.add(0, 0, 1.5));
			helper.assertTrue(state.shouldFreeze(copy), "Setup: stopped time would not hold the copy where it stands");

			boolean repinned = state.repinOrRelease(copy);
			state.reconcileFrozenEntity(copy);
			state.freezeEntity(copy);
			boolean interrupted = state.interruptTickEarly(copy);
			state.queueOnTimeResume(copy, () -> resumed[0]++);
			state.unfreezeEntity(copy);
			helper.assertTrue(!repinned && !interrupted && !copy.isNoAi(), "Stopped time took the copy in: re-pinned "
					+ repinned + ", its tick interrupted " + interrupted + ", its AI off " + copy.isNoAi());

			helper.assertTrue(state.interruptTickEarly(real), "The real cow no longer froze after its copy was asked");
			helper.assertTrue(real.position().distanceToSqr(frozenAt) < 1.0E-12 && real.isNoAi(),
					"The freeze did not hold the real cow where it froze: it is at " + real.position() + ", it froze at "
							+ frozenAt + ", its AI off " + real.isNoAi());
			state.removeInstance(stop);
			helper.assertTrue(resumed[0] == 0 && !real.isNoAi(), "Time resuming for the real cow ran " + resumed[0]
					+ " resume work queued on its copy, its AI back " + !real.isNoAi());
		}
		finally {
			EntitySimulations.unregister(OWNER);
			state.removeInstance(stop);
			real.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aSimulatedStandUserStartsNoTimeStop(GameTestHelper helper) {
		TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
		Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
		helper.assertTrue(zombie != null, "Setup: could not create the zombie");
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
		Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		zombie.setNoAi(true);
		zombie.setNoGravity(true);
		zombie.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
		helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "Setup: could not add the zombie");
		StandPower power = PowerClass.STAND.attachGet(zombie);
		EntitySimulations.register(OWNER, entity -> entity == zombie);
		try {
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Setup: could not give the zombie The World");
			power.setResolveLevel(4);
			power.getCurTypeData()._lockedAbilities.remove("time_stop");
			helper.assertTrue(type.summon(zombie, power), "Setup: could not summon the zombie's The World");
			helper.assertTrue(power.getAbility("time_stop") instanceof TimeStopAbility, "Setup: The World's time stop is "
					+ power.getAbility("time_stop"));
			TimeStopAbility timeStop = (TimeStopAbility) power.getAbility("time_stop");
			Method start = TimeStopAbility.class.getDeclaredMethod("startTimeStopAfterHold", LivingEntity.class, boolean.class);
			start.setAccessible(true);
			power.setStamina(power.getMaxStamina());
			float stamina = power.getStamina();
			boolean started = (boolean) start.invoke(timeStop, zombie, true);
			helper.assertTrue(!started && state.getInstance(zombie.getId()).isEmpty() && power.getStamina() == stamina
					&& !zombie.hasEffect(ModStatusEffects.TIME_STOP), "A simulated Stand user stopped time: started " + started
							+ ", its stop " + state.getInstance(zombie.getId()) + ", stamina " + stamina + " -> " + power.getStamina());

			EntitySimulations.unregister(OWNER);
			boolean control = (boolean) start.invoke(timeStop, zombie, true);
			helper.assertTrue(control && state.getInstance(zombie.getId()).isPresent(),
					"Setup: the same zombie, not simulated, did not stop time: started " + control);
		}
		catch (ReflectiveOperationException error) {
			throw new IllegalStateException("Setup: could not start The World's time stop", error);
		}
		finally {
			EntitySimulations.unregister(OWNER);
			state.removeInstance(zombie.getId());
			zombie.removeEffect(ModStatusEffects.TIME_STOP);
			if (power.isSummoned() && type != null) {
				type.forceUnsummon(zombie, power);
			}
			zombie.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void blockDestroyProgressACopyDealsIsNotRecorded(GameTestHelper helper) {
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockPos control = helper.absolutePos(new BlockPos(3, 1, 1));
		helper.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
		helper.getLevel().setBlockAndUpdate(control, Blocks.STONE.defaultBlockState());
		Cow real = cow(helper, 2);
		Cow copy = copyOf(helper, real);
		EntitySimulations.register(OWNER, entity -> entity == copy);
		try {
			ServerBlockDestroyTracker tracker = helper.getLevel().getData(ModDataAttachmentTypes.BLOCK_DESTROY.get());
			float added = ServerBlockDestroyTracker.addBlockDestroyProgress(helper.getLevel(), copy, pos,
					helper.getLevel().getBlockState(pos), 0.2F, false).progressAdded;
			helper.assertTrue(added == 0 && !tracker.blockDestroy.containsKey(pos), "A copy's hit on stone was recorded: "
					+ added + " progress");
			float realAdded = ServerBlockDestroyTracker.addBlockDestroyProgress(helper.getLevel(), real, control,
					helper.getLevel().getBlockState(control), 0.2F, false).progressAdded;
			helper.assertTrue(realAdded > 0 && tracker.blockDestroy.containsKey(control),
					"Setup: the real cow's hit on stone was not recorded: " + realAdded);
			tracker.blockDestroy.remove(control);
		}
		finally {
			EntitySimulations.unregister(OWNER);
			real.discard();
		}
		helper.succeed();
	}

	// a copy never joins and is not ticked by its level: the add-on runs the core's join and tick work for it
	@GameTest(template = "empty")
	public static void theCoresJoinAndTickWorkRunForACopyOutsideTheWorld(GameTestHelper helper) {
		IronGolem golem = EntityType.IRON_GOLEM.create(helper.getLevel());
		Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
		helper.assertTrue(golem != null && zombie != null, "Setup: could not create the copies");
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2)));
		golem.moveTo(at.x, at.y, at.z, 0, 0);
		zombie.moveTo(at.x, at.y, at.z, 0, 0);
		int goals = golem.targetSelector.getAvailableGoals().size();
		EntitySimulations.runJoinWork(golem, false);
		helper.assertTrue(golem.targetSelector.getAvailableGoals().size() == goals + 1,
				"The core's join work did not give an iron golem copy its target goal against vampires: " + goals + " -> "
						+ golem.targetSelector.getAvailableGoals().size());

		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		StandPower power = PowerClass.STAND.attachGet(zombie);
		helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "Setup: could not give the copy Star Platinum");
		power.setStamina(power.getMaxStamina() / 2);
		float stamina = power.getStamina();
		EntitySimulations.runTickStartWork(zombie);
		EntitySimulations.runTickEndWork(zombie);
		helper.assertTrue(power.getStamina() > stamina, "The core's tick work did not tick the copy's Stand power: stamina "
				+ stamina + " -> " + power.getStamina());
		helper.succeed();
	}

	/*
	 * KC-FATE's gap: Epitaph summons the Stand of a user's copy through the core's summon (never added, its real Stand's
	 * id) and puts it in its room only after the summon returns, so its rule names it only then. The core marks it as it
	 * creates it: simulated within the summon already, for as long as its user is; the Stand of a real user is not.
	 */
	@GameTest(template = "empty")
	public static void theStandOfASimulatedUserIsSimulatedFromItsCreation(GameTestHelper helper) {
		ResourceLocation owner = JojoMod.resLoc("entity_simulation_stand_test");
		EntityStandType type = (EntityStandType) JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		Zombie real = standUser(helper, type);
		Zombie copy = standUser(helper, type);
		StandPower realPower = StandPower.get(real);
		StandPower copyPower = StandPower.get(copy);
		boolean[] seenInTheSummon = new boolean[2];
		EntitySimulations.register(owner, entity -> entity == copy);
		try {
			type.summon(copy, copyPower, stand -> seenInTheSummon[0] = EntitySimulations.isSimulated(stand), false);
			type.summon(real, realPower, stand -> seenInTheSummon[1] = EntitySimulations.isSimulated(stand), false);
			StandEntity copysStand = copyPower.getSummonedStandEntity();
			StandEntity realStand = realPower.getSummonedStandEntity();
			helper.assertTrue(copysStand != null && realStand != null, "Setup: a summon made no Stand");
			helper.assertTrue(seenInTheSummon[0] && EntitySimulations.isSimulated(copysStand),
					"The Stand summoned for a simulated user was not simulated within its summon (" + seenInTheSummon[0]
							+ ") or after it (" + EntitySimulations.isSimulated(copysStand) + ")");
			helper.assertTrue(!seenInTheSummon[1] && !EntitySimulations.isSimulated(realStand),
					"The Stand of a real user counted as simulated");
			EntitySimulations.unregister(owner);
			EntitySimulations.register(owner, entity -> false);
			helper.assertTrue(!EntitySimulations.isSimulated(copysStand),
					"The Stand stayed simulated after its user's simulation ended");
		}
		finally {
			EntitySimulations.unregister(owner);
			for (Zombie user : new Zombie[] { real, copy }) {
				StandPower power = StandPower.get(user);
				if (power.isSummoned()) {
					type.forceUnsummon(user, power);
				}
				user.discard();
			}
		}
		helper.succeed();
	}

	/*
	 * What the mark keeps out within the summon: in stopped time with a frozen viewer every entity data change is queued by
	 * id for a resync (TimeStopState.onEntityDataDirty), and Epitaph gives the copy's Stand its real Stand's id in the
	 * summon, before its room knows of it. The queue must not take the real Stand's id from the copy.
	 */
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aCopysStandQueuesNoDataUnderItsRealStandsIdInItsSummon(GameTestHelper helper) {
		ResourceLocation owner = JojoMod.resLoc("entity_simulation_stand_dirty_test");
		EntityStandType type = (EntityStandType) JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
		Zombie copy = standUser(helper, type);
		Zombie control = standUser(helper, type);
		StandPower copyPower = StandPower.get(copy);
		StandPower controlPower = StandPower.get(control);
		int realStandId = -7_361_000;
		UUID viewer = UUID.randomUUID();
		Set<UUID> frozenViewers = field(state, "playersVisionFrozen");
		IntOpenHashSet dirty = field(state, "dirtyEntityData");
		frozenViewers.add(viewer);
		EntitySimulations.register(owner, entity -> entity == copy);
		try {
			// as Epitaph's PhantomStands: the real Stand's id, then its state onto the copy
			type.summon(copy, copyPower, stand -> {
				stand.setId(realStandId);
				stand.setCustomName(Component.literal("copy"));
			}, false);
			helper.assertTrue(!dirty.contains(realStandId),
					"The Stand summoned for a copy queued a resync of the real Stand's id in stopped time");
			type.summon(control, controlPower, stand -> {
				stand.setId(realStandId);
				stand.setCustomName(Component.literal("control"));
			}, false);
			helper.assertTrue(dirty.contains(realStandId),
					"Setup: the same summon for a real user queued no resync in stopped time, so this test shows nothing");
		}
		finally {
			EntitySimulations.unregister(owner);
			frozenViewers.remove(viewer);
			dirty.remove(realStandId);
			for (Zombie user : new Zombie[] { copy, control }) {
				StandPower power = StandPower.get(user);
				if (power.isSummoned()) {
					type.forceUnsummon(user, power);
				}
				user.discard();
			}
		}
		helper.succeed();
	}

	@SuppressWarnings("unchecked")
	private static <T> T field(Object owner, String name) {
		try {
			Field field = owner.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return (T) field.get(owner);
		}
		catch (ReflectiveOperationException error) {
			throw new IllegalStateException("Setup: no field " + name, error);
		}
	}

	// a Stand user as Epitaph's copy of one is: created, never added to the level
	private static Zombie standUser(GameTestHelper helper, EntityStandType type) {
		Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
		helper.assertTrue(zombie != null, "Setup: could not create a zombie");
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		zombie.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
		helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(zombie), new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "Setup: could not give a zombie Star Platinum");
		return zombie;
	}

	private static Cow cow(GameTestHelper helper, int x) {
		Cow cow = EntityType.COW.create(helper.getLevel());
		helper.assertTrue(cow != null, "Setup: could not create a cow");
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, 0, 2)));
		cow.moveTo(pos.x, pos.y, pos.z, 0, 0);
		cow.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Setup: could not add a cow");
		return cow;
	}

	// as Epitaph makes one: from the real entity's saved data, a UUID of its own, the real entity's int id, never added
	private static <T extends Entity> T copyOf(GameTestHelper helper, T real) {
		@SuppressWarnings("unchecked")
		T copy = (T) real.getType().create(helper.getLevel());
		helper.assertTrue(copy != null, "Setup: could not create a copy of " + real);
		copy.load(real.saveWithoutId(new CompoundTag()));
		copy.setUUID(UUID.randomUUID());
		copy.setId(real.getId());
		return copy;
	}
}
