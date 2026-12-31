package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.vampirism.abilities.VampirismHamonSuicideAbility;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;

/**
 * A vampire who was a Hamon user of strength 10, in the world and ticked by it. The sun does not burn him, so that only his
 * own Hamon does. Whatever a step throws fails the test.
 */
final class SunburstTestVampire implements GameTestListener {
	private static final short KEY = 72;
	/** The conversion settles before anything is measured. */
	private static final int SETTLING_TICKS = 5;

	final Player user;
	@Nullable DamageSource death;
	int deathTick;
	/** How often the game's own cry of a hurt or a dying player was heard from him. */
	int cries;
	int startTick = Integer.MIN_VALUE;

	private final GameTestHelper helper;
	private final PlayerPower power;
	private final List<Object> listeners = new ArrayList<>();
	private Runnable start = () -> {};
	private Runnable eachTick = () -> {};
	@Nullable private Throwable failure;
	private boolean pressed;
	private boolean succeeded;
	private boolean closed;

	SunburstTestVampire(GameTestHelper helper) {
		this(helper, GameType.SURVIVAL);
	}

	SunburstTestVampire(GameTestHelper helper, GameType gameType) {
		this.helper = helper;
		helper.testInfo.addListener(this);
		user = GameTestPlayers.makeServerMockPlayer(helper, gameType);
		gameType.updatePlayerAbilities(user.getAbilities());
		Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 3, 1)));
		user.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
		user.setNoGravity(true);
		check(helper.getLevel().addFreshEntity(user), "could not add the vampire");
		power = PowerClass.PLAYER_POWER.attachGet(user);
		power.setPowerType(ModPlayerPowers.HAMON.get());
		PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow()
				.setHamonStatPoints(HamonData.HamonStat.STRENGTH, HamonData.pointsAtLevel(10), true, true);
		// the vampire of a save of before R778: the mask took the Hamon away, only the memory of it is left
		check(power.replacePower(ModPlayerPowers.HAMON.get(), ModPlayerPowers.VAMPIRISM.get()), "Hamon did not become vampirism");
		check(PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow().isVampireHamonUser(),
				"the vampire forgot his Hamon");
		EntityWeaknesses.setSuppression(user, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL);

		Consumer<EntityTickEvent.Post> tick = event -> {
			if (event.getEntity() == user && failure == null && !succeeded) {
				try {
					onTick();
				}
				catch (RuntimeException | Error error) {
					failure = error;
				}
			}
		};
		Consumer<LivingDeathEvent> dies = event -> {
			if (event.getEntity() == user && death == null) {
				death = event.getSource();
				deathTick = user.tickCount;
			}
		};
		Consumer<PlayLevelSoundEvent.AtPosition> cry = event -> {
			SoundEvent sound = event.getSound() != null ? event.getSound().value() : null;
			if (event.getLevel() == user.level() && (sound == SoundEvents.PLAYER_DEATH || sound == SoundEvents.PLAYER_HURT)
					&& event.getPosition().distanceToSqr(user.position()) < 0.01D) {
				cries++;
			}
		};
		listeners.add(tick);
		listeners.add(dies);
		listeners.add(cry);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityTickEvent.Post.class, tick);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, dies);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayLevelSoundEvent.AtPosition.class, cry);
		helper.onEachTick(this::report);
	}

	/** Runs once, at the end of a tick of the vampire's, with full health. */
	void onStart(Runnable action) {
		start = action;
	}

	/** Runs at the end of every tick of the vampire's after the one of {@link #onStart}. */
	void onEachTick(Runnable action) {
		eachTick = action;
	}

	private void onTick() {
		if (startTick == Integer.MIN_VALUE) {
			if (user.tickCount >= SETTLING_TICKS) {
				user.setHealth(user.getMaxHealth());
				startTick = user.tickCount;
				start.run();
			}
			return;
		}
		eachTick.run();
	}

	private void report() {
		if (failure instanceof Error error) {
			throw error;
		}
		if (failure instanceof RuntimeException exception) {
			throw exception;
		}
		if (succeeded) {
			helper.succeed();
		}
	}

	/** Holds the key of the suicide move. */
	void press() {
		AvailableAbilities available = new AvailableAbilities();
		available.update(power, power.getMoveset());
		var ability = power.getAbility("vampirism_hamon_suicide");
		check(AbilityInput.withConditionCheck(available.getContextVariationContainer(ability), user, InputMethod.HOLD),
				"the held key was refused");
		HeldInputEntry held = AbilityInput.keyPress(KEY, ability, user, null, InputMethod.HOLD, 0.0F,
				BufferingState.clickOnly(), ability.getAbilityId());
		pressed = true;
		check(held != null && held.action instanceof VampirismHamonSuicideAbility.HamonSuicideInstance
				&& held.action == LivingComponentAction.getCurEntityAction(user), "the held key started no breath");
	}

	/** Whether any action of his goes on; one ended in this tick is cleared away in the next. */
	boolean isActing() {
		EntityActionInstance action = LivingComponentAction.getCurEntityAction(user);
		return action != null && !action.isOver();
	}

	void release() {
		AbilityInput.keyRelease(KEY, user);
		pressed = false;
	}

	void succeed() {
		succeeded = true;
	}

	void check(boolean valid, String message) {
		helper.assertTrue(valid, "SUNBURST: " + message);
	}

	void near(float actual, float expected, String what) {
		check(Math.abs(actual - expected) < 0.01F, what + " expected " + expected + ", got " + actual);
	}

	private void close() {
		if (closed) {
			return;
		}
		closed = true;
		listeners.forEach(NeoForge.EVENT_BUS::unregister);
		if (user == null) {
			return;	// failed before it was made
		}
		if (pressed) {
			AbilityInput.keyRelease(KEY, user);
		}
		LivingComponentAction.getComponent(user).setAction(null, user, SyncType.NO_SYNC);
		user.discard();
	}

	@Override
	public void testStructureLoaded(GameTestInfo test) {}

	@Override
	public void testPassed(GameTestInfo test, GameTestRunner runner) {
		close();
	}

	@Override
	public void testFailed(GameTestInfo test, GameTestRunner runner) {
		close();
	}

	@Override
	public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
		close();
	}
}
