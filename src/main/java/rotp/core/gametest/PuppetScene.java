package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.PacketsRegister.PacketOGHandler;
import rotp.core.api.control.PlayerSteering;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.hierophant.HierophantPuppetAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.s2c.TrDirectEntityPosPacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;
import rotp.core.subsystems.entity_puppetcontrol.client.mob.ClControlledMobCommandPacket;
import rotp.core.subsystems.entity_puppetcontrol.client.mob.ClMobControlMovementPacket;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobCommand;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayer;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayerKeysPacket;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayerKeysPacket.Button;
import rotp.core.subsystems.target.ActionTarget;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Hierophant Green and its user on a ground of their own, with what their client does: it presses the keys, simulates a
 * creature's body with the ones held and reports every step with the real packet, or says what it wants of a player's.
 */
final class PuppetScene {
	private static final short PUPPET_KEY = InputKeyId.keyboardMouse(0, 'P');
	private static final short MANUAL_KEY = InputKeyId.keyboardMouse(0, 'O');

	final GameTestHelper helper;
	final CreatureScene ground;
	final CreatureScene.TestPlayer user;
	final StandPower power;
	/** Of the body gone into with {@link #steer}. */
	Client client;
	private long inputGeneration;

	PuppetScene(GameTestHelper helper, int lane) {
		this.helper = helper;
		ground = CreatureScene.open(helper, lane);
		user = ground.player("Puppeteer", ground.at(0, 0));
		user.recordPackets();
		power = ground.stand(user, JojoMod.resLoc("hierophant_green"), false);
		power.setResolveLevel(4);
		power.getCurTypeData()._lockedAbilities.remove("puppet");
		helper.assertTrue(power.getPowerType().summon(user, power), "Fixture: Hierophant Green did not come out");
		user.getAbilities().instabuild = false;
		power.setStamina(power.getMaxStamina());
	}

	StandEntity hierophant() {
		return power.getSummonedStandEntity();
	}

	/** The puppet key, with the crosshair on somebody or on nobody. */
	void pressPuppetKey(@Nullable LivingEntity aimed) {
		Ability puppet = power.getAbility("puppet");
		ActionTarget aim = aimed != null ? new ActionTarget(aimed) : ActionTarget.EMPTY;
		send(user, ClAbilityInputPacket.keyPress(PUPPET_KEY, ++inputGeneration, user, puppet, puppet,
				InputEventType.PRESS_CLICK, 0.0F, aim, aim), ClAbilityInputPacket.Handler::new);
		send(user, ClAbilityInputPacket.releaseHold(PUPPET_KEY, inputGeneration), ClAbilityInputPacket.Handler::new);
	}

	/** The manual control key; its packet reads the client's own keyboard, so the press begins where that is unpacked. */
	void pressManualControl() {
		Ability manual = power.getAbility("manual_control");
		AbilityInput.keyPress(MANUAL_KEY, manual, user, null, InputMethod.CLICK, 0, BufferingState.clickCanBuffer(),
				manual.getAbilityId());
		AbilityInput.keyRelease(MANUAL_KEY, user);
	}

	/** The press at this body is refused with this text, and nothing has begun. */
	void assertRefused(@Nullable LivingEntity aimed, String textKey) {
		user.actionBar.clear();
		pressPuppetKey(aimed);
		EntityActionInstance action = LivingComponentAction.getComponent(hierophant()).getAction();
		helper.assertTrue(user.lastToldKey("jojo.message.action_condition." + textKey) && action == null
				&& !HierophantPuppetAbility.hasPuppetUnderControl(power), "The press at " + aimed + " must be refused with "
						+ textKey + "; told " + user.actionBar + ", action " + action);
	}

	/** Goes into this body by the key; what follows happens inside, where the body stands now. */
	GameTestSequence goInto(LivingEntity body) {
		return goInto(helper.startSequence(), body);
	}

	GameTestSequence goInto(GameTestSequence before, LivingEntity body) {
		Vec3 place = body.position();
		return before.thenWaitUntil(() -> {
			// a zombie would come for them first
			user.getAbilities().invulnerable = true;
			keepAt(body, place);
			helper.assertTrue(hierophant().summonLockTicks <= 0 && !hierophant().isBeingRetracted(),
					"Fixture: Hierophant Green is not ready");
		}).thenExecute(() -> pressPuppetKey(body)).thenWaitUntil(() -> {
			keepAt(body, place);
			helper.assertTrue(isInside(body),
					"Hierophant Green did not go into " + body + "; its user was told " + user.actionBar);
		}).thenExecute(() -> user.getAbilities().invulnerable = false);
	}

	private void keepAt(LivingEntity body, Vec3 place) {
		if (!isInside(body)) {
			body.setDeltaMovement(Vec3.ZERO);
			body.moveTo(place.x, place.y, place.z);
		}
	}

	/** Goes into this body and has the user's client simulate it from then on. */
	GameTestSequence steer(Mob body) {
		return goInto(body).thenExecute(() -> client = new Client(body));
	}

	boolean isInside(LivingEntity body) {
		return LivingComponentPossession.getEntityPossessedBy(hierophant()) == body && isSteered(body);
	}

	boolean isSteered(LivingEntity body) {
		return EntityComponentController.getControlTarget(user) == body && guideOf(body) == user;
	}

	@Nullable
	private static LivingEntity guideOf(LivingEntity body) {
		SteeredMob creature = SteeredMob.of(body);
		SteeredPlayer player = SteeredPlayer.of(body);
		return creature != null ? creature.guide() : player != null ? player.guide() : null;
	}

	/** One tick of the user's client while they look out of another player: where they look, what they press, whom they see. */
	void want(float yRotDegrees, float xRotDegrees, SteeringKeys keys, Button left, Button right, @Nullable LivingEntity aimed) {
		send(user, new SteeredPlayerKeysPacket(yRotDegrees, xRotDegrees, keys, left, right,
				aimed != null ? aimed.getId() : SteeredPlayerKeysPacket.NOBODY), SteeredPlayerKeysPacket.Handler::new);
	}

	/** Somebody's Star Platinum takes hold of this body and has Hierophant Green in its hand. */
	void pullItOutOf(LivingEntity body) {
		CreatureScene.TestPlayer rescuer = ground.player("Rescuer", body.position().add(3.0D, 0.0D, 0.0D));
		StandPower rescue = ground.stand(rescuer, JojoMod.resLoc("star_platinum"), true);
		StandEntity stand = rescue.getSummonedStandEntity();
		StandEntity hierophant = hierophant();
		stand.moveTo(body.getX(), body.getY(), body.getZ() - 1.5D);
		stand.lookAt(EntityAnchorArgument.Anchor.EYES, body.getBoundingBox().getCenter());
		stand.setYHeadRot(stand.getYRot());
		EntityActionInstance grab = ((EntityActionType) rescue.getAbility("grab"))
				.initActionOnAbilityUse(ground.level, rescuer, stand, null);
		LivingComponentAction.getComponent(stand).setAction(grab, rescuer, SyncType.NO_SYNC);
		grab.actionPerformStart();
		LivingEntity held = LivingComponentGrab.getEntityGrabbedBy(stand);
		ground.onClose(() -> stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null));
		helper.assertTrue(held == hierophant && hierophant.isAlive(),
				"Star Platinum must hold Hierophant Green, not the body; it holds " + held);
	}

	/** Nothing of the puppet is left on the body and Hierophant Green; its user steers only {@code inHand}, null for nobody. */
	void assertReleased(LivingEntity body, @Nullable StandEntity hierophant, @Nullable LivingEntity inHand, String way) {
		boolean hidden = hierophant != null && LivingComponentPossession.getEntityPossessedBy(hierophant) != null;
		var inside = LivingComponentPossession.getEntitiesPossessing(body);
		PlayerSteering.View hold = body instanceof ServerPlayer player ? PlayerSteering.view(player) : null;
		helper.assertTrue(!HierophantPuppetAbility.hasPuppetUnderControl(power) && !hidden
				&& (inside == null || inside.isEmpty()) && EntityComponentController.getControlTarget(user) == inHand
				&& EntityComponentController.getCurrentController(body) == null && guideOf(body) == null && hold == null,
				way + " must release all of it; still there: puppet " + HierophantPuppetAbility.hasPuppetUnderControl(power)
						+ ", hidden " + hidden + ", in the body " + inside + ", user steers "
						+ EntityComponentController.getControlTarget(user) + " and not " + inHand + ", body steered by "
						+ EntityComponentController.getCurrentController(body) + ", held " + hold);
	}

	/** The user's client from now on: it has the body it simulates and the keys its player holds. */
	final class Client {
		private static final double SEEN_BLOCKS = 100.0D;
		private final Mob body;
		private final Mob copy;
		private final SteeredMob reins;
		private SteeringKeys keys = SteeringKeys.NONE;
		private Vec3 from;
		/** How often the server put the body somewhere else than this client had it. */
		private int corrections;

		Client(Mob body) {
			this.body = body;
			copy = (Mob) body.getType().create(ground.level);
			helper.assertTrue(copy != null, "Fixture: no copy of " + body);
			copy.restoreFrom(body);
			ArmorStand eyes = new ArmorStand(ground.level, user.getX(), user.getY(), user.getZ());
			EntityComponentController.setControlTarget(eyes, copy, EntityComponentController.TYPE_MOB);
			reins = SteeredMob.of(copy);
			reins.lookTo(body.getYRot(), body.getXRot());
			// a client has only the one body: the copy must not push the one on the server
			PlayerTeam apart = ground.team("puppet", true);
			apart.setCollisionRule(Team.CollisionRule.NEVER);
			ground.level.getScoreboard().addPlayerToTeam(body.getScoreboardName(), apart);
			user.sent.removeIf(TrDirectEntityPosPacket.class::isInstance);
			from = copy.position();
		}

		/** Holds these keys from now on, and no others. */
		void hold(SteeringKeys held) {
			keys = held;
			from = copy.position();
		}

		/** How far the body on the server has come since these keys are held. */
		Vec3 way() {
			return body.position().subtract(from);
		}

		/** Every step was taken as it was made: the body stands on the server where its guide sees it. */
		void assertObeyed() {
			helper.assertTrue(corrections == 0 && body.position().distanceTo(copy.position()) < 0.01D,
					"The server must take the steps of " + body + " as its guide's client makes them; there it stands at "
							+ copy.position() + ", on the server at " + body.position() + ", put back " + corrections + " times");
		}

		void look(float yRotDegrees, float xRotDegrees) {
			reins.lookTo(yRotDegrees, xRotDegrees);
		}

		void lookAt(Vec3 place) {
			Vec3 way = place.subtract(copy.getEyePosition());
			look((float) Math.toDegrees(Math.atan2(-way.x, way.z)),
					(float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
		}

		/** One tick: takes what the server corrected, makes a step and reports it. */
		void tick() {
			for (TrDirectEntityPosPacket place : user.sent(TrDirectEntityPosPacket.class)) {
				if (place.entityId() == body.getId()) {
					TrDirectEntityPosPacket.applyPos(copy, place.pos());
					corrections++;
				}
			}
			user.sent.removeIf(TrDirectEntityPosPacket.class::isInstance);
			reins.drive(keys, SEEN_BLOCKS);
			copy.setOldPosAndRot();
			copy.tickCount++;
			copy.tick();
			report(copy.position(), copy.onGround());
		}

		/** Says that the body stands there now, true or not. */
		void report(Vec3 place, boolean onGround) {
			send(user, new ClMobControlMovementPacket(body.getId(), place, reins.xRot(), reins.yRot(), onGround, keys),
					ClMobControlMovementPacket.Handler::new);
		}

		void press(MobCommand button, @Nullable LivingEntity aimed) {
			Vec3 eyes = copy.getEyePosition();
			HitResult seen = aimed != null ? new EntityHitResult(aimed)
					: BlockHitResult.miss(eyes, Direction.UP, BlockPos.containing(eyes));
			send(user, new ClControlledMobCommandPacket(button, seen), ClControlledMobCommandPacket.Handler::new);
		}

		/** Presses the button with this block in the crosshair. */
		void pressAt(MobCommand button, BlockPos block) {
			send(user, new ClControlledMobCommandPacket(button, new BlockHitResult(Vec3.atCenterOf(block), Direction.NORTH, block, false)),
					ClControlledMobCommandPacket.Handler::new);
		}

		void command(MobCommand command) {
			send(user, new ClControlledMobCommandPacket(command), ClControlledMobCommandPacket.Handler::new);
		}

		void pickPotion(int slotNumber) {
			send(user, new ClControlledMobCommandPacket(MobCommand.PICK_POTION, slotNumber),
					ClControlledMobCommandPacket.Handler::new);
		}
	}

	/** Takes the packet through its codec and to its handler, as a dedicated server reads it from this player's client. */
	static <T extends CustomPacketPayload> void send(ServerPlayer from, T packet,
			Function<ResourceLocation, PacketOGHandler<T>> handler) {
		IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
				new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
					if (method.getName().equals("player")) {
						return from;
					}
					throw new UnsupportedOperationException("Fixture: the handler asked for " + method.getName());
				});
		RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), from.registryAccess());
		try {
			// a Handler constructor writes the packet's static type: the registered one is put back
			Field type = packet.getClass().getDeclaredField("type");
			type.setAccessible(true);
			Object registered = type.get(null);
			try {
				PacketOGHandler<T> receiver = handler.apply(packet.type().id());
				receiver.encode(packet, wire);
				receiver.handle(receiver.decode(wire), context);
			}
			finally {
				type.set(null, registered);
			}
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Fixture: cannot put back the type of " + packet.getClass().getSimpleName(), e);
		}
		finally {
			wire.release();
		}
	}
}
