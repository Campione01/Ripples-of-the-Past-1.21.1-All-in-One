package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.authlib.GameProfile;

import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.entity.PlayerVessels.Anchor;
import rotp.core.api.entity.PlayerVessels.Options;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.abilities.VampirismBloodGiftAbility;
import rotp.core.impl.powers.zombie.abilities.ZombieDevourAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.netcode.TrEntityActionInstancePacket;
import rotp.core.powersystem.entityaction.netcode.TrEntityActionPhaseTimePacket;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R775 ACTION-SYNC: a server-side stop (EntityActionInstance#forceStop) with no phase sync left the clients' copies of the
 * action running, as the server then drops an over action from its slot without a sync: the user's client refused its
 * other abilities, drew them unavailable and kept add-on poses off, and watchers kept the copy too. The clients must
 * hear the end once the server has dropped the action, once, and a natural end needs no word.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ActionStopSyncGameTests {
	private static final short KEY = 73;

	private ActionStopSyncGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void releasedZombieDevourTellsItsClientsItEnded(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "DevourRelease")) {
			helper.assertTrue(helper.getLevel().getDifficulty() != Difficulty.PEACEFUL, "setup: a peaceful world");
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(s.user);
			power.setPowerType(ModPlayerPowers.ZOMBIE.get());
			Ability devour = power.getAbility("zombie_devour");
			helper.assertTrue(devour instanceof ZombieDevourAbility, "setup: the registered zombie_devour is missing");
			Cow cow = s.cow();
			LivingComponentAction slot = LivingComponentAction.getComponent(s.user);
			slot.entityAim.setTarget(new ActionTarget(cow));
			AvailableAbilities available = new AvailableAbilities();
			available.update(power, power.getMoveset());
			helper.assertTrue(AbilityInput.withConditionCheck(available.getContextVariationContainer(devour), s.user,
					InputMethod.HOLD), "setup: the HOLD of zombie_devour on a near cow was refused");
			HeldInputEntry held = AbilityInput.keyPress(KEY, devour, s.user, null, InputMethod.HOLD, 0.0F,
					BufferingState.clickOnly(), devour.getAbilityId());
			EntityActionInstance action = slot.getAction();
			helper.assertTrue(held != null && action != null && held.action == action
					&& action.getPhase() == ActionPhase.PERFORM, "setup: the HOLD did not install its PERFORM hold");
			s.requireStarted(action);

			AbilityInput.keyRelease(KEY, s.user);
			helper.assertTrue(action.isOver(), "setup: the release did not stop the hold");
			slot.tick();
			s.requireToldEndOnce(action, "The released Zombie Devour");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void bloodGiftReleasedInItsWindupTellsItsClientsItEnded(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "GiftWindupRelease")) {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(s.user);
			power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			Ability gift = power.getAbility("vampirism_blood_gift");
			helper.assertTrue(gift instanceof VampirismBloodGiftAbility, "setup: the registered vampirism_blood_gift is missing");
			EntityActionInstance action = s.install(LivingComponentAction.getComponent(s.user), (EntityActionAbility) gift);
			helper.assertTrue(action.getPhase() == ActionPhase.WINDUP, "setup: the gift is not in its windup: " + action.getPhase());

			action.onKeyRelease(s.user);
			helper.assertTrue(action.isOver(), "setup: the release in the windup did not stop the gift");
			LivingComponentAction.getComponent(s.user).tick();
			s.requireToldEndOnce(action, "The Blood Gift released in its windup");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void enteringAVesselTellsTheClientsTheActionItStoppedEnded(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "VesselEnter")) {
			LivingComponentAction slot = LivingComponentAction.getComponent(s.user);
			EntityActionInstance action = s.install(slot, new StopHoldAbility(PowerClass.PLAYER_POWER, true, false));
			UUID token = UUID.randomUUID();
			try {
				helper.assertTrue(PlayerVessels.bind(s.user, token, JojoMod.resLoc("action_stop_sync_test"), null,
						Anchor.item(helper.getLevel(), s.user.position()), Options.PINNED), "setup: the vessel binding failed");
				helper.assertTrue(action.isOver(), "setup: entering the vessel did not stop the user's action");
				slot.tick();
				s.requireToldEndOnce(action, "The action entering a vessel stopped");
			}
			finally {
				PlayerVessels.release(s.user, token, null);
			}
		}
		helper.succeed();
	}

	// an add-on's hold whose release only stops it (EntityActionInstance#onButtonStopHold), in the user's Stand-power slot
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anAddOnStyleReleaseIsToldOnceAndANaturalEndStaysQuiet(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "AddOnStyleRelease")) {
			PowerClass.STAND.attachGet(s.user);
			LivingComponentAction slot = LivingComponentAction.getComponent(s.user, PowerClass.STAND);

			EntityActionInstance released = s.install(slot, new StopHoldAbility(PowerClass.STAND, true, false));
			released.onKeyRelease(s.user);
			helper.assertTrue(released.isOver(), "setup: the release did not stop the add-on style hold");
			slot.tick();
			s.requireToldEndOnce(released, "The add-on style hold its release stopped");

			// as Vampire Climb's release does: its own sync, which the stop must not repeat, nor a second stop of the
			// action that is over already (a vessel entered before the slot drops it)
			EntityActionInstance toldItself = s.install(slot, new StopHoldAbility(PowerClass.STAND, true, true));
			toldItself.onKeyRelease(s.user);
			toldItself.forceStop();
			slot.tick();
			helper.assertTrue(s.ends(toldItself).size() == 1 && slot.getAction() == null,
					"A release that synced its own stop was told " + s.ends(toldItself).size() + " times");

			// a drop the slot syncs itself sends the new state, so its clients need no end on top
			EntityActionInstance dropSynced = s.install(slot, new StopHoldAbility(PowerClass.STAND, true, false));
			dropSynced.forceStop();
			slot.setAction(null, SyncType.TRACKING_AND_SELF);
			helper.assertTrue(s.ends(dropSynced).isEmpty(),
					"A stop whose drop the slot synced was told its end on top: " + s.ends(dropSynced).size());

			EntityActionInstance natural = s.install(slot, new StopHoldAbility(PowerClass.STAND, false, false));
			for (int tick = 0; tick < 10 && slot.getAction() == natural; tick++) {
				slot.tick();
			}
			helper.assertTrue(natural.isOver() && slot.getAction() == null && s.ends(natural).isEmpty(),
					"An action that ran its course was sent an end its clients reach by themselves: "
							+ s.ends(natural).size() + " end packets, over " + natural.isOver());
		}
		helper.succeed();
	}

	/** A fake player whose connection keeps what the server sends it, with the action its slot held at each send. */
	private static final class Scene implements AutoCloseable {
		private final GameTestHelper helper;
		private final FakePlayer user;
		private final Recorder recorder;
		private final List<Cow> cows = new ArrayList<>();

		Scene(GameTestHelper helper, String name) {
			this.helper = helper;
			user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
			Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
			user.setNoGravity(true);
			user.getAbilities().instabuild = false;
			recorder = new Recorder(user);
			user.connection = recorder;
			if (!helper.getLevel().addFreshEntity(user)) {
				throw new IllegalStateException("setup: could not add the user");
			}
		}

		Cow cow() {
			Cow cow = EntityType.COW.create(helper.getLevel());
			helper.assertTrue(cow != null, "setup: could not create the cow");
			cow.setNoGravity(true);
			cow.setNoAi(true);
			cow.setPos(user.getX(), user.getY(), user.getZ() + 1.5D);
			helper.assertTrue(helper.getLevel().addFreshEntity(cow), "setup: could not add the cow");
			cows.add(cow);
			return cow;
		}

		// set as a press sets it: sent to the user's client and its watchers
		EntityActionInstance install(LivingComponentAction slot, EntityActionAbility ability) {
			EntityActionInstance action = ability.initActionOnAbilityUse(helper.getLevel(), user, user, null);
			slot.setAction(action, user, SyncType.TRACKING_AND_SELF);
			helper.assertTrue(slot.getAction() == action && !action.isOver(), "setup: the action was not installed");
			requireStarted(action);
			return action;
		}

		void requireStarted(EntityActionInstance action) {
			helper.assertTrue(recorder.sent.stream().anyMatch(sent -> sent.payload() instanceof TrEntityActionInstancePacket),
					"setup: the user's client did not hear the action start, so it cannot hear its end either");
			recorder.watched = () -> LivingComponentAction.getCurEntityActionForSlot(user, action.actionSlot());
		}

		List<Sent> ends(EntityActionInstance action) {
			return recorder.sent.stream().filter(sent -> sent.payload() instanceof TrEntityActionPhaseTimePacket phase
					&& phase.performerId() == user.getId()
					&& phase.slot() == action.actionSlot()
					&& phase.actionGeneration() == action.networkGeneration()
					&& phase.actionId() == action.id
					&& phase.phase() == null).toList();
		}

		void requireToldEndOnce(EntityActionInstance action, String what) {
			List<Sent> ends = ends(action);
			helper.assertTrue(!ends.isEmpty(), what + " ended on the server without telling its clients, whose copies run on");
			helper.assertTrue(ends.size() == 1, what + " was told its end " + ends.size() + " times");
			helper.assertTrue(ends.get(0).slotAction() != action,
					what + " was told its end while the server still held it, before the stop's cleanup");
		}

		@Override
		public void close() {
			try {
				user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.clear();
				LivingComponentAction.getComponent(user).setAction(null, SyncType.NO_SYNC);
				LivingComponentAction standSlot = LivingComponentAction.getExistingComponent(user, PowerClass.STAND);
				if (standSlot != null) {
					standSlot.setAction(null, SyncType.NO_SYNC);
				}
			}
			finally {
				cows.forEach(Cow::discard);
				user.discard();
			}
		}
	}

	private record Sent(CustomPacketPayload payload, EntityActionInstance slotAction) {}

	private static final class Recorder extends ServerGamePacketListenerImpl {
		final List<Sent> sent = new ArrayList<>();
		Supplier<EntityActionInstance> watched = () -> null;

		Recorder(FakePlayer player) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		@Override
		public void send(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::send);
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom) {
				sent.add(new Sent(custom.payload(), watched.get()));
			}
		}

		@Override
		public void send(Packet<?> packet, PacketSendListener listener) {
			send(packet);
		}
	}

	private static final class StopHoldAbility extends EntityActionAbility {
		StopHoldAbility(PowerClass<?> powerClass, boolean held, boolean syncsItsStop) {
			super(ModStandAbilities.PUNCH.get(), new AbilityId(powerClass,
					JojoMod.resLoc(powerClass == PowerClass.STAND ? "star_platinum" : "vampirism"), "action_stop_sync_test"),
					ability -> new StopHoldAction(ability, syncsItsStop));
			if (held) {
				setButtonHoldPhase(ActionPhase.PERFORM);
			}
			else {
				setDefaultPhaseLength(ActionPhase.PERFORM, 2);
			}
		}
	}

	private static final class StopHoldAction extends EntityActionInstance {
		private final boolean syncsItsStop;

		StopHoldAction(EntityActionType ability, boolean syncsItsStop) {
			super(ability);
			this.syncsItsStop = syncsItsStop;
		}

		@Override
		public void onButtonStopHold() {
			forceStop();
			if (syncsItsStop) {
				syncPhaseChanges();
			}
		}
	}
}
