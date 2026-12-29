package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.event.RipplesAbilityKeyPressEvent;
import rotp.core.impl.stands.silverchariot.SilverChariotState;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.powerimmunity.PowerAbilitySources;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a held key leaves behind when a stop keeps its release from taking effect, and what a queued press does when it
 * replays. The absolute stops here cover only a chunk far from every test cell, where their off-level user stands.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeldInputStopGameTests {
	private static final Map<Entity, Float> FROZEN = new WeakHashMap<>();

	static {
		EntityTimeRates.registerPersonalClock(JojoMod.resLoc("gametest_held_input_freeze"),
				entity -> FROZEN.getOrDefault(entity, EntityTimeRates.NO_RATE));
	}

	private HeldInputStopGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void aHoldAStopKeepsFromReleasingIsCancelledInstead(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ArmorStand owner = new ArmorStand(level, 0, 0, 0);
		ChunkPos far = farChunk(owner);
		FakePlayer user = offLevelUser(helper, far, "BlockedRelease");
		TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		List<String> calls = new ArrayList<>();
		try {
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			hold(input, (short) 1, calls, "released");
			hold(input, (short) 2, calls, "interrupted");
			helper.assertTrue(state.tryPutInstance(absoluteStop(owner, far)) && TimeStopRestrictions.isHeldByAbsoluteStop(user),
					"Fixture: the absolute stop did not hold the user");
			AbilityInput.keyRelease((short) 1, user);
			AbilityInput.interruptHeldInputs(user, PowerClass.PLAYER_POWER);
			helper.assertTrue(calls.equals(List.of("released blocked", "interrupted blocked")) && input.heldKeys.isEmpty(),
					"A hold whose release the stop kept from taking effect was not told to undo its press: " + calls);
		}
		finally {
			state.endAbsoluteStopForDepartingOwner(owner);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aFrozenUsersReleaseDropsItsQueuedPressAndFiresNothing(GameTestHelper helper)
			throws ReflectiveOperationException {
		FakePlayer user = addedUser(helper, "FrozenRelease");
		List<String> calls = new ArrayList<>();
		try {
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			short queuedKey = 3;
			long generation = input.nextInputGeneration(queuedKey);
			HeldInput queued = input.inputBuffer.bufferHeldInput(
					new AbilityId(PowerClass.STAND, JojoMod.resLoc("star_platinum"), "held_input_queued_test"), null,
					queuedKey, generation);
			input.heldKeys.put(queuedKey, new HeldInputEntry(queuedKey, generation, PowerClass.STAND, queued));
			hold(input, (short) 4, calls, "released");
			FROZEN.put(user, 0.0F);
			helper.assertTrue(EntityTimeRates.isPersonallyFrozen(user), "Fixture: the user's own clock did not stop");
			AbilityInput.keyRelease(queuedKey, user);
			AbilityInput.keyRelease((short) 4, user);
			boolean dropped = buffered(input.inputBuffer) == null && input.heldKeys.isEmpty();
			helper.assertTrue(dropped && calls.equals(List.of("released blocked")),
					"A hold let go of while its user's own clock stood still: queued press dropped " + dropped
							+ ", the custom hold told " + calls + " (expected [released blocked])");
		}
		finally {
			FROZEN.remove(user);
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void anInterruptedHoldReleasesUnderItsAbility(GameTestHelper helper) {
		FakePlayer user = addedUser(helper, "InterruptedScope");
		try {
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			ResourceLocation source = JojoMod.resLoc("held_input_gametest/interrupted");
			List<ResourceLocation> scopes = new ArrayList<>();
			short key = 5;
			HeldInputEntry entry = new HeldInputEntry(key, input.nextInputGeneration(key), PowerClass.PLAYER_POWER,
					released -> scopes.add(currentSource()));
			entry.abilitySource = source;
			input.heldKeys.put(key, entry);
			AbilityInput.interruptHeldInputs(user, PowerClass.PLAYER_POWER);
			helper.assertTrue(scopes.equals(List.of(source)),
					"An interrupted hold released outside its ability's scope: " + scopes);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	// the player's client has a new player there, who lets go of nothing
	@GameTest(template = "empty")
	public static void aHeldPowerEndsWithTheChangeOfDimension(GameTestHelper helper) {
		FakePlayer user = addedUser(helper, "HeldThroughAPortal");
		List<String> calls = new ArrayList<>();
		try {
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			hold(input, (short) 11, calls, "breath");
			short standKey = 12;
			input.heldKeys.put(standKey, new HeldInputEntry(standKey, input.nextInputGeneration(standKey), PowerClass.STAND,
					released -> calls.add("Stand")));
			NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(user, Level.NETHER, Level.OVERWORLD));
			helper.assertTrue(calls.equals(List.of("breath fired")) && input.heldKeys.size() == 1 && input.heldKeys.containsKey(standKey),
					"The change of dimension told the holds " + calls + " and left the keys " + input.heldKeys.keySet());
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	// one hold of an add-on that takes an interruption for a release, and one that tells them apart
	@GameTest(template = "empty")
	public static void aHoldCanTellAnInterruptionFromItsUsersRelease(GameTestHelper helper) {
		FakePlayer user = addedUser(helper, "Interrupted");
		List<String> calls = new ArrayList<>();
		HeldInput ownDoing = new HeldInput() {
			@Override
			public void onKeyRelease(LivingEntity released) {
				calls.add("own fired");
			}

			@Override
			public void onKeyInterrupted(LivingEntity interrupted) {
				calls.add("own interrupted");
			}
		};
		try {
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			short key = 10;
			hold(input, (short) 9, calls, "plain");
			input.heldKeys.put(key, new HeldInputEntry(key, input.nextInputGeneration(key), PowerClass.PLAYER_POWER, ownDoing));
			AbilityInput.interruptHeldInputs(user, PowerClass.PLAYER_POWER);
			helper.assertTrue(calls.stream().sorted().toList().equals(List.of("own interrupted", "plain fired"))
					&& input.heldKeys.isEmpty(), "Two interrupted holds were told " + calls);
			input.heldKeys.put(key, new HeldInputEntry(key, input.nextInputGeneration(key), PowerClass.PLAYER_POWER, ownDoing));
			AbilityInput.keyRelease(key, user);
			helper.assertTrue(calls.size() == 3 && calls.getLast().equals("own fired"),
					"A hold its user let go of was told " + calls);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aReplayedHoldIsKeptUnderTheAbilityItReplayedAs(GameTestHelper helper) {
		FakePlayer user = addedUser(helper, "ReplayedHold");
		Consumer<RipplesAbilityKeyPressEvent> listener = null;
		try {
			StandPower power = PowerClass.STAND.attachGet(user);
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Could not summon Star Platinum");
			StandEntity stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			String pressed = power.updateAvailableMoves().inMovesetAndCanBeUsed.entrySet().stream()
					.filter(entry -> !(entry.getValue() instanceof EntityActionAbility action && action.wouldBufferInput(user)))
					.map(Map.Entry::getKey).findFirst().orElse(null);
			helper.assertTrue(pressed != null, "Fixture: Star Platinum has no ability to press");
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			ResourceLocation standId = power.getPowerType().getId();
			List<String> failures = new ArrayList<>();

			short refusedKey = 6;
			queueHold(input, new AbilityId(PowerClass.STAND, standId, pressed), refusedKey);
			listener = event -> {
				if (event.getEntity() == user) {
					event.setCanceled(true);
					event.newHeldInput = null;
				}
			};
			replayWith(input, listener);
			if (input.heldKeys.containsKey(refusedKey)) {
				failures.add("a replay refused with nothing held left its key holding nothing");
			}

			short lostKey = 7;
			queueHold(input, new AbilityId(PowerClass.STAND, JojoMod.resLoc("magicians_red"), pressed), lostKey);
			input.inputBuffer.tickInputBuffer(input);
			if (input.heldKeys.containsKey(lostKey)) {
				failures.add("a queued hold of a Stand its user no longer has left its key holding nothing");
			}

			short replacedKey = 8;
			queueHold(input, new AbilityId(PowerClass.STAND, standId, pressed), replacedKey);
			ScopeProbe probe = new ScopeProbe();
			listener = event -> {
				if (event.getEntity() == user) {
					event.ability = probe;
				}
			};
			replayWith(input, listener);
			HeldInputEntry entry = input.heldKeys.get(replacedKey);
			ResourceLocation probeSource = PowerAbilitySources.id(probe.abilityId);
			if (!probe.scopes.equals(List.of(probeSource))) {
				failures.add("a replayed press went off outside its ability's scope: " + probe.scopes);
			}
			if (entry == null || entry.action != probe.held || entry.ability != probe
					|| !probeSource.equals(entry.abilitySource)) {
				failures.add("a replayed hold kept the source of the ability it was pressed as: "
						+ (entry != null ? entry.abilitySource : null));
			}
			input.heldKeys.remove(replacedKey);
			helper.assertTrue(failures.isEmpty(), String.join("; ", failures));
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(user);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void aQueuedPressOfAVariationTheStopForbidsIsDropped(GameTestHelper helper)
			throws ReflectiveOperationException {
		ServerLevel level = helper.getLevel();
		ArmorStand owner = new ArmorStand(level, 0, 0, 0);
		ChunkPos far = farChunk(owner);
		FakePlayer user = offLevelUser(helper, far, "ForbiddenVariation");
		TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		ResourceLocation chariot = JojoMod.resLoc("silver_chariot");
		// the stop lets a zeroing ability through, as Requiem's Return to Zero, but none of its variations
		ZeroingAbilities.register(chariot, "light_attack");
		try {
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(chariot);
			StandPower power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Silver Chariot");
			Ability armed = power.getAbility("light_attack");
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			helper.assertTrue(state.tryPutInstance(absoluteStop(owner, far)) && TimeStopRestrictions.isHeldByAbsoluteStop(user),
					"Fixture: the absolute stop did not hold the user");
			input.inputBuffer.bufferClickInput(armed.abilityId);
			input.discardBlockedBuffers();
			helper.assertTrue(buffered(input.inputBuffer) != null,
					"Fixture: the stop dropped a queued press of the zeroing ability it lets through");
			SilverChariotState.get(user).setHasRapier(false);
			helper.assertTrue(power.recomputeAvailableMoves().getContextVariation("light_attack")
					== power.getAbility("no_rapier_light_attack"), "Fixture: the rapierless light attack is not pressed");
			input.discardBlockedBuffers();
			helper.assertTrue(buffered(input.inputBuffer) == null,
					"A queued press whose variation the stop forbids stayed queued to go off once time resumed");
		}
		finally {
			ZeroingAbilities.unregister(chariot, "light_attack");
			state.endAbsoluteStopForDepartingOwner(owner);
		}
		helper.succeed();
	}

	// the owner is never added to the level, so ending its stop never ends a neighbouring test's
	private static TimeStopState.Instance absoluteStop(ArmorStand owner, ChunkPos chunk) {
		return new TimeStopState.Instance(owner.getId(), 40, 40, chunk, 1, owner.getId(), "held_input_gametest")
				.withAbsolute(true);
	}

	private static ChunkPos farChunk(Entity owner) {
		return new ChunkPos(51700 + (owner.getId() & 0xFFF) * 4, 51900);
	}

	private static FakePlayer offLevelUser(GameTestHelper helper, ChunkPos chunk, String name) {
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
		user.setPos(chunk.getMiddleBlockX() + 0.5, helper.absolutePos(new BlockPos(2, 2, 2)).getY(),
				chunk.getMiddleBlockZ() + 0.5);
		return user;
	}

	private static FakePlayer addedUser(GameTestHelper helper, String name) {
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
		user.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the user");
		return user;
	}

	// a custom hold of the user's non-Stand power, as an add-on's onKeyPress returns one
	private static void hold(EntityActionInputState input, short key, List<String> calls, String name) {
		input.heldKeys.put(key, new HeldInputEntry(key, input.nextInputGeneration(key), PowerClass.PLAYER_POWER,
				new HeldInput() {
					@Override
					public void onKeyRelease(LivingEntity user) {
						calls.add(name + " fired");
					}

					@Override
					public void onKeyReleaseBlocked(LivingEntity user) {
						calls.add(name + " blocked");
					}
				}));
	}

	// a hold pressed while the Stand was busy, as AbilityInput.keyPress queues it; a later press of the same key keeps the
	// replay from reaching tracking players, which these tests do not need
	private static void queueHold(EntityActionInputState input, AbilityId base, short key) {
		long generation = input.nextInputGeneration(key);
		HeldInput queued = input.inputBuffer.bufferHeldInput(base, null, key, generation);
		input.heldKeys.put(key, new HeldInputEntry(key, generation, PowerClass.STAND, queued));
		input.nextInputGeneration(key);
	}

	private static void replayWith(EntityActionInputState input, Consumer<RipplesAbilityKeyPressEvent> listener) {
		NeoForge.EVENT_BUS.addListener(RipplesAbilityKeyPressEvent.class, listener);
		try {
			input.inputBuffer.tickInputBuffer(input);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(listener);
		}
	}

	@Nullable
	private static ResourceLocation currentSource() {
		PowerAbilityScope.Scope scope = PowerAbilityScope.current();
		return scope != null ? scope.sourceId() : null;
	}

	@Nullable
	private static Object buffered(ActionInputBuffer buffer) throws ReflectiveOperationException {
		Field field = ActionInputBuffer.class.getDeclaredField("buffered");
		field.setAccessible(true);
		return field.get(buffer);
	}

	// an ability a key press listener puts in place of the replayed one: it notes the scope its press goes off in
	private static final class ScopeProbe extends Ability {
		final List<ResourceLocation> scopes = new ArrayList<>();
		final HeldInput held = released -> {};

		ScopeProbe() {
			super(ModStandAbilities.PUNCH.get(),
					new AbilityId(PowerClass.STAND, JojoMod.resLoc("star_platinum"), "held_input_scope_probe"));
		}

		@Override
		public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput,
				InputMethod inputMethod, float clickHoldResolveTime, BufferingState bufferingState) {
			scopes.add(currentSource());
			bufferingState.isActionSuccess = true;
			return held;
		}

		@Override
		public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
			return false;
		}
	}
}
