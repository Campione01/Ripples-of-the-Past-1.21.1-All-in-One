package rotp.core.network.c2s;

import javax.annotation.Nullable;

import rotp.core.PacketsRegister;
import rotp.core.api.network.AbilityNetworkDiagnostics.Stage;
import rotp.core.api.network.ServerAbilityNetworkDiagnostics;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.api.temporal.TemporalSuspensionInput;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.network.s2c.TrAimTargetPacket;
import rotp.core.network.s2c.TrTemporalSuspensionPacket;
import rotp.core.powersystem.Power;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityId.AbilityInputNetwork;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandCalledByPress;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetAim;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.util.functions_network.NetworkUtil;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public class ClAbilityInputPacket implements CustomPacketPayload {
	private final short key;
	private final long inputGeneration;
	private final InputEventType inputEvent;
	
	private final Ability baseAbilityEncode;
	private final Ability activeAbilityEncode;
	private final AbilityInputNetwork baseAbilityDecoded;
	private final AbilityInputNetwork activeAbilityDecoded;
	private final float timeTookToResolve;
	private final ActionTarget playerAimTarget;
	private final ActionTarget standAimTarget;

	private final LivingEntity clUser;
	@Nullable private final byte[] extraData;
	@Nullable private final TemporalPress temporalPress;
	private final boolean byArms;

	private record TemporalPress(AbilityId abilityId, Action action, long sessionId, int revision) {
		private void write(RegistryFriendlyByteBuf buf) {
			AbilityId.STREAM_CODEC.encode(buf, abilityId);
			buf.writeEnum(action);
			buf.writeVarLong(sessionId);
			buf.writeVarInt(revision);
		}

		private static TemporalPress read(RegistryFriendlyByteBuf buf) {
			return new TemporalPress(AbilityId.STREAM_CODEC.decode(buf), buf.readEnum(Action.class),
					buf.readVarLong(), buf.readVarInt());
		}
	}
	
	public static ClAbilityInputPacket keyPress(
			short key, long inputGeneration, LivingEntity user,
			Ability baseAbility, InputEventType inputEvent, float timeTookToResolve) {
		return keyPress(
				key, inputGeneration, user, baseAbility, baseAbility,
				inputEvent, timeTookToResolve);
	}
	
	public static ClAbilityInputPacket keyPress(
			short key, long inputGeneration, LivingEntity user,
			Ability baseAbility, Ability activeAbility, InputEventType inputEvent, float timeTookToResolve) {
		return keyPress(
				key, inputGeneration, user, baseAbility, activeAbility,
				inputEvent, timeTookToResolve,
				ActionTarget.EMPTY, ActionTarget.EMPTY);
	}
	
	public static ClAbilityInputPacket keyPress(
			short key, long inputGeneration, LivingEntity user,
			Ability baseAbility, Ability activeAbility, InputEventType inputEvent, float timeTookToResolve, 
			ActionTarget playerAimTarget, ActionTarget standAimTarget) {
		return keyPress(key, inputGeneration, user, baseAbility, activeAbility, inputEvent, timeTookToResolve,
				playerAimTarget, standAimTarget, false);
	}

	/** @param byArms a click of the arms' mode: the Stand does it with its arms alone (StandEntityAbility#armsForm) */
	public static ClAbilityInputPacket keyPress(
			short key, long inputGeneration, LivingEntity user,
			Ability baseAbility, Ability activeAbility, InputEventType inputEvent, float timeTookToResolve,
			ActionTarget playerAimTarget, ActionTarget standAimTarget, boolean byArms) {
		return new ClAbilityInputPacket(key, inputGeneration, inputEvent, user, baseAbility, activeAbility, null, null, timeTookToResolve,
				playerAimTarget, standAimTarget,
				AbilityInputNetwork.extraInput(activeAbility != null ? activeAbility : baseAbility, user, true), null, byArms);
	}

	public static ClAbilityInputPacket temporalPress(short key, long inputGeneration,
			AbilityId abilityId, Action action, long sessionId, int revision) {
		return new ClAbilityInputPacket(key, inputGeneration, InputEventType.PRESS_CLICK, null, null, null, null, null, 0,
				ActionTarget.EMPTY, ActionTarget.EMPTY, null, new TemporalPress(abilityId, action, sessionId, revision), false);
	}
	
	public static ClAbilityInputPacket releaseHold(
			short key, long inputGeneration) {
		return new ClAbilityInputPacket(key, inputGeneration, InputEventType.RELEASE, null, null, null, null, null, 0,
				ActionTarget.EMPTY, ActionTarget.EMPTY, null, null, false);
	}
	
	private ClAbilityInputPacket(short key, long inputGeneration, InputEventType inputEvent, LivingEntity user,
			@Nullable Ability baseAbilityEncode, @Nullable Ability activeAbilityEncode, 
			@Nullable AbilityInputNetwork baseAbilityDecoded, @Nullable AbilityInputNetwork activeAbilityDecoded, 
			float timeTookToResolve, @Nullable ActionTarget playerAimTarget,
			@Nullable ActionTarget standAimTarget, @Nullable byte[] extraData, @Nullable TemporalPress temporalPress, boolean byArms) {
		this.key = key;
		this.inputGeneration = inputGeneration;
		this.inputEvent = inputEvent;
		this.clUser = user;
		this.baseAbilityEncode = baseAbilityEncode;
		this.activeAbilityEncode = activeAbilityEncode;
		this.baseAbilityDecoded = baseAbilityDecoded;
		this.activeAbilityDecoded = activeAbilityDecoded;
		this.timeTookToResolve = timeTookToResolve;
		this.playerAimTarget = copyTargetOrEmpty(playerAimTarget);
		this.standAimTarget = copyTargetOrEmpty(standAimTarget);
		this.extraData = extraData;
		this.temporalPress = temporalPress;
		this.byArms = byArms;
	}

	private static ActionTarget copyTargetOrEmpty(@Nullable ActionTarget target) {
		ActionTarget copy = target != null ? target.copy() : null;
		return copy != null ? copy : ActionTarget.EMPTY;
	}

	
	
	private static CustomPacketPayload.Type<ClAbilityInputPacket> type;
	
	public static class Handler implements PacketsRegister.PacketOGHandler<ClAbilityInputPacket> {
		
		public Handler(ResourceLocation packetId) { 
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ClAbilityInputPacket> type() {
			return type;
		}

		@Override
		public void encode(ClAbilityInputPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeShort(packet.key);
			buf.writeVarLong(
					NetworkPayloadValidation.requireOutboundGeneration(
							packet.inputGeneration, "ability input"));
			buf.writeEnum(packet.inputEvent);
			if (packet.inputEvent == InputEventType.PRESS_CLICK) {
				buf.writeBoolean(packet.temporalPress != null);
				if (packet.temporalPress != null) {
					packet.temporalPress.write(buf);
					return;
				}
			}
			if (packet.inputEvent != InputEventType.RELEASE) {
				Ability activeAbility = packet.activeAbilityEncode != null ? packet.activeAbilityEncode : packet.baseAbilityEncode;
				AbilityInputNetwork.encodeInput(buf, packet.clUser, packet.baseAbilityEncode);
				AbilityInputNetwork.encodeInput(buf, packet.clUser, activeAbility);
				buf.writeFloat(packet.timeTookToResolve);
				ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.encode(buf, packet.playerAimTarget);
				ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.encode(buf, packet.standAimTarget);
				buf.writeBoolean(packet.byArms);
				if (packet.extraData != null) {
					buf.writeBytes(packet.extraData);
				}
			}
		}

		@Override
		public ClAbilityInputPacket decode(RegistryFriendlyByteBuf buf) {
			short key = buf.readShort();
			long inputGeneration = NetworkPayloadValidation.requireGeneration(
					buf.readVarLong(), "ability input");
			InputEventType inputEvent = buf.readEnum(InputEventType.class);
			if (inputEvent == InputEventType.PRESS_CLICK && buf.readBoolean()) {
				TemporalPress press = TemporalPress.read(buf);
				return temporalPress(key, inputGeneration, press.abilityId(), press.action(), press.sessionId(), press.revision());
			}
			return switch (inputEvent) {
				case RELEASE -> ClAbilityInputPacket.releaseHold(
						key, inputGeneration);
				default -> {
					AbilityInputNetwork baseAbility = AbilityInputNetwork.decodeInput(buf);
					AbilityInputNetwork activeAbility = AbilityInputNetwork.decodeInput(buf);
					float timeTookToResolve = buf.readFloat();
					ActionTarget playerAimTarget = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.decode(buf);
					ActionTarget standAimTarget = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.decode(buf);
					boolean byArms = buf.readBoolean();
					
					byte[] extraData = NetworkUtil.extraPacketDataBytes(
							buf,
							NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES,
							"ability extra input");
					yield new ClAbilityInputPacket(
							key, inputGeneration, inputEvent, null, null, null,
							baseAbility, activeAbility, timeTookToResolve,
							playerAimTarget, standAimTarget, extraData, null, byArms);
				}
			};
		}

		@Override
		public void handle(ClAbilityInputPacket payload, IPayloadContext context) {
			// an id without a key belongs to a press the server made: no client may let go of it or press it again
			if (!(context.player() instanceof ServerPlayer player) || InputKeyId.isWithoutKey(payload.key)
					|| payload.inputEvent != InputEventType.RELEASE && rotp.core.api.time.EntityTimeRates.isPersonallyFrozen(player)) {
				return;
			}
			FriendlyByteBuf extraInput = payload.extraData != null
					? new FriendlyByteBuf(Unpooled.wrappedBuffer(payload.extraData))
					: null;
			try {
				if (payload.temporalPress != null) {
					handleTemporalPress(payload, player);
					return;
				}
				switch (payload.inputEvent) {
					case PRESS_CLICK, PRESS_HOLD -> handlePress(
							payload, player, extraInput);
					case RELEASE -> {
						AbilityInput.ReleaseResult release =
								AbilityInput.keyReleaseFromNetwork(
										payload.key, player,
										payload.inputGeneration);
						ServerAbilityNetworkDiagnostics.recordAbility(
								release == AbilityInput.ReleaseResult.STALE
										? Stage.SERVER_RELEASE_REJECTED
										: Stage.SERVER_RELEASE_APPLIED,
								player,
								null,
								payload.key,
								payload.inputEvent.name(),
								0,
								switch (release) {
									case RELEASED -> "held_removed";
									case IDEMPOTENT -> "idempotent_release";
									case STALE -> "stale_release_ignored";
								});
					}
				}
			}
			catch (RuntimeException error) {
				containInputFailure(
						payload, player, null, extraInput,
						"input", error);
			}
			finally {
				if (extraInput != null) {
					extraInput.release();
				}
			}
		}

		private static void handleTemporalPress(ClAbilityInputPacket payload, ServerPlayer player) {
			if (!canPlayerUseAbilityInput(player)) {
				return;
			}
			TemporalPress press = payload.temporalPress;
			AbilityId id = press.abilityId();
			Power<?> power = id.userPower(player);
			Ability ability = power != null ? power.getAbility(id.nameInMoveset()) : null;
			if (!(ability instanceof TemporalSuspensionInput temporal) || !id.equals(ability.abilityId)) {
				return;
			}
			EntityActionInputState inputState = player.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			if (!inputState.acceptNetworkPressGeneration(payload.key, payload.inputGeneration)) {
				return;
			}
			if (TimeStopRestrictions.blocksAbility(player, ability)) {
				return;
			}
			Snapshot current = temporal.temporalSuspensionSnapshot(player);
			if (current != null && current.phase() == Phase.SUSPENDED && current.holdTicksRemaining() <= 0
					&& matchesTemporalSession(current, press)) {
				temporal.performTemporalSuspensionInput(player, Action.BASE);
				return;
			}
			boolean variation = Boolean.TRUE.equals(StandManualInput.getServerVariationKey(player));
			Action expected = current != null ? temporal.temporalActionForInput(power, current, variation) : Action.BASE;
			if (!matchesTemporalPress(current, press, expected)) {
				if (current != null) {
					TrTemporalSuspensionPacket.send(player, id, current);
				}
				return;
			}
			boolean settleHeldSession = current.phase() == Phase.SUSPENDED && press.action() == Action.FINAL_CANCEL;
			if (!settleHeldSession && !ability.canBeUsedInStoppedTime(power) && TimeStopState.shouldFreezeOnServer(player)) {
				return;
			}
			boolean applied = temporal.performTemporalSuspensionInput(player, press.action());
			ServerAbilityNetworkDiagnostics.recordAbility(
					applied ? Stage.SERVER_INPUT_APPLIED : Stage.SERVER_INPUT_REJECTED,
					player, ability, payload.key, payload.inputEvent.name(), 0, press.action().name());
		}

		private static boolean matchesTemporalPress(@Nullable Snapshot current, TemporalPress press, Action expected) {
			return current != null && current.phase() != Phase.IDLE && !current.isOpeningLocked(press.action())
					&& (current.phase() != Phase.SUSPENDED || current.holdTicksRemaining() > 0)
					&& matchesTemporalSession(current, press)
					&& press.action() != Action.BASE
					&& press.action() == expected;
		}

		private static boolean matchesTemporalSession(Snapshot current, TemporalPress press) {
			return current.sessionId() == press.sessionId() && current.revision() == press.revision();
		}

		private static boolean requiresTemporalPress(Ability ability, ServerPlayer player) {
			if (ability instanceof TemporalSuspensionInput temporal) {
				Snapshot current = temporal.temporalSuspensionSnapshot(player);
				return current != null && current.phase() != Phase.IDLE;
			}
			return false;
		}

		private static void handlePress(
				ClAbilityInputPacket payload, ServerPlayer player,
				@Nullable FriendlyByteBuf extraInput) {
			boolean normalInput = PlayerVessels.isBound(player)
					? player.isAlive() && PlayerVessels.keepsPowers(player)
					: canPlayerUseAbilityInput(player);
			if (!normalInput && !ZeroingSpectatorAccess.canShow(StandPower.get(player))) {
				return;
			}
			Ability baseAbility = resolveAbility(
					payload.baseAbilityDecoded, payload, player, extraInput,
					"base");
			if (baseAbility == null) {
				sendNotUnlockedFeedback(player);
				return;
			}
			Ability requestedActiveAbility = resolveAbility(
					payload.activeAbilityDecoded, payload, player, extraInput,
					"active");
			if (requestedActiveAbility == null) {
				sendNotUnlockedFeedback(player);
				return;
			}
			Power<?> power = baseAbility.getUserPower(player);
			if (power == null) {
				return;
			}
			Ability senderAbility = getSenderMovesetAbility(player, baseAbility);
			if (senderAbility == null) {
				sendNotUnlockedFeedback(player);
				return;
			}
			if (power.getAbility(requestedActiveAbility.name())
					!= requestedActiveAbility) {
				sendNotUnlockedFeedback(player);
				return;
			}
			if (!normalInput && (!power.canUsePower(senderAbility) || !power.canUsePower(requestedActiveAbility))) {
				return;
			}
			if (requiresTemporalPress(senderAbility, player)
					|| requestedActiveAbility != senderAbility && requiresTemporalPress(requestedActiveAbility, player)) {
				return;
			}
			EntityActionInputState inputState = player.getData(
					ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			if (inputState == null
					|| !inputState.acceptNetworkPressGeneration(
							payload.key, payload.inputGeneration)) {
				ServerAbilityNetworkDiagnostics.recordAbility(
						Stage.SERVER_INPUT_REJECTED,
						player,
						requestedActiveAbility,
						payload.key,
						payload.inputEvent.name(),
						readableBytes(extraInput),
						"stale_input_generation:" + payload.inputGeneration);
				return;
			}

			if (TimeStopRestrictions.blocksAbility(player, requestedActiveAbility)) {
				return;
			}
			AimTargetTransaction targets;
			try {
				targets = AimTargetTransaction.resolve(payload, player);
			}
			catch (RuntimeException error) {
				containInputFailure(
						payload, player, requestedActiveAbility, extraInput,
						"target_resolution", error);
				return;
			}

			RuntimeException failure = null;
			boolean committed = false;
			StandCalledByPress called = null;
			try {
				targets.apply();
				AbilityConditionCheck ability = resolveServerInputAbility(
						payload, player, power, senderAbility,
						requestedActiveAbility);
				if (ability != null && callsItsStand(payload, ability, power)) {
					StandPower standPower = (StandPower) power;
					ConditionCheck withStand = StandCalledByPress.ask(player, standPower, () -> resolveServerInputAbility(
							payload, player, power, senderAbility, requestedActiveAbility));
					if (!goesOff(payload, withStand)) {
						ConditionCheck.sendActionFailedMessage(ability.ability, withStand, player);
						return;
					}
					called = StandCalledByPress.call(player, standPower, ability.ability);
					if (called != null) {
						ability = resolveServerInputAbility(payload, player, power, senderAbility, requestedActiveAbility);
					}
					else if (standPower.getPowerType() instanceof EntityStandType type && type.handsOverItsTool()) {
						// its summon has said why it cannot come (no hand free)
						return;
					}
				}
				if (ability != null && AbilityInput.withConditionCheck(
						ability, player, payload.inputEvent.inputMethod)) {
					if (called != null) {
						called.allowed(ability.ability);
					}
					BufferingState bufferingState = BufferingState.clickCanBuffer();
					try (var arms = inputState.pressByArms(payload.byArms)) {
						AbilityInput.keyPress(
								payload.key,
								payload.inputGeneration,
								ability.ability,
								player,
								extraInput,
								payload.inputEvent.inputMethod,
								payload.timeTookToResolve,
								bufferingState,
								senderAbility.abilityId);
					}
					if (called != null) {
						called.pressed(bufferingState.isActionSuccess);
					}
					committed = true;
					ServerAbilityNetworkDiagnostics.recordAbility(
							Stage.SERVER_INPUT_APPLIED,
							player,
							ability.ability,
							payload.key,
							payload.inputEvent.name(),
							readableBytes(extraInput),
							bufferingState.isActionSuccess
									? "action_started"
									: bufferingState.shouldBuffer
											? "action_buffered"
											: "input_applied");
				}
			}
			catch (RuntimeException error) {
				failure = error;
			}
			finally {
				if (called != null) {
					try {
						called.close();
					}
					catch (RuntimeException closeError) {
						if (failure != null) {
							failure.addSuppressed(closeError);
						}
						else {
							failure = closeError;
						}
					}
				}
				if (!committed) {
					try {
						targets.rollback();
					}
					catch (RuntimeException rollbackError) {
						if (failure != null) {
							failure.addSuppressed(rollbackError);
						}
						else {
							failure = rollbackError;
						}
					}
				}
			}
			if (failure != null) {
				containInputFailure(
						payload, player, requestedActiveAbility, extraInput,
						"execution", failure);
			}
		}

		/** Not for a move of the Stand that came by its arms: what refuses it with them is no want of the body. */
		private static boolean callsItsStand(ClAbilityInputPacket payload, AbilityConditionCheck ability, Power<?> power) {
			return !goesOff(payload, ability.conditionCheck) && !(payload.byArms && ability.ability instanceof StandEntityAbility)
					&& StandCalledByPress.isRefusedForIt(ability.ability, ability.conditionCheck, power);
		}

		private static boolean goesOff(ClAbilityInputPacket payload, ConditionCheck check) {
			return check.isPositive() || payload.inputEvent.inputMethod == InputMethod.HOLD && check.shouldContinueHold();
		}

		private static void containInputFailure(
				ClAbilityInputPacket payload,
				ServerPlayer player,
				@Nullable Ability ability,
				@Nullable FriendlyByteBuf extraInput,
				String failureScope,
				RuntimeException error) {
			ServerAbilityNetworkDiagnostics.recordAbility(
					payload.inputEvent == InputEventType.RELEASE
							? Stage.SERVER_RELEASE_REJECTED
							: Stage.SERVER_INPUT_REJECTED,
					player,
					ability,
					payload.key,
					payload.inputEvent.name(),
					readableBytes(extraInput),
					error.getClass().getName());
			AbilityInputFailureLogLimiter.Decision decision =
					AbilityInputFailureLogLimiter.acquire(
							player.getUUID(),
							failureAbilityId(ability),
							error.getClass());
			if (!decision.logStackTrace()) {
				return;
			}
			String abilityName = ability != null
					? ability.name() : "unresolved";
			if (decision.suppressedCount() > 0L) {
				JojoMod.getLogger().error(
						"Contained server ability {} failure from {} for {} key {} input {}; {} similar failures were suppressed. The network handler remains active.",
						failureScope,
						player.getName().getString(),
						abilityName,
						payload.key,
						payload.inputEvent,
						decision.suppressedCount(),
						error);
			}
			else {
				JojoMod.getLogger().error(
						"Contained server ability {} failure from {} for {} key {} input {}; the network handler remains active.",
						failureScope,
						player.getName().getString(),
						abilityName,
						payload.key,
						payload.inputEvent,
						error);
			}
		}

		private static String failureAbilityId(@Nullable Ability ability) {
			if (ability == null) {
				return "unresolved";
			}
			ResourceLocation typeId = ability.abilityType != null
					? ability.abilityType.registryKey : null;
			return (typeId != null ? typeId.toString() : "unregistered")
					+ '/' + ability.name();
		}

		private static int readableBytes(@Nullable FriendlyByteBuf buffer) {
			return buffer != null ? buffer.readableBytes() : 0;
		}

		private static boolean canPlayerUseAbilityInput(ServerPlayer player) {
			return player != null && player.isAlive()
					&& JojoModUtil.getGameModeConsiderPossessing(player) != GameType.SPECTATOR;
		}

		private static void sendNotUnlockedFeedback(ServerPlayer player) {
			ConditionCheck.sendActionFailedMessage(null, ConditionCheck.createNegative("not_unlocked"), player);
		}

		@Nullable
		private static Ability resolveAbility(
				@Nullable AbilityInputNetwork abilityNetwork,
				ClAbilityInputPacket payload,
				ServerPlayer player,
				@Nullable FriendlyByteBuf extraInput,
				String abilityRole) {
			if (abilityNetwork == null) {
				return null;
			}
			try {
				return abilityNetwork.getAbility(player, null);
			}
			catch (RuntimeException e) {
				containInputFailure(
						payload,
						player,
						null,
						extraInput,
						abilityRole + "_resolution",
						e);
				return null;
			}
		}

		@Nullable
		private static AbilityConditionCheck resolveServerInputAbility(ClAbilityInputPacket payload, ServerPlayer player, Power<?> power,
				Ability senderAbility, Ability requestedActiveAbility) {
			AbilityConditionCheck resolvedAbility = power.updateAvailableMoves().getContextVariationContainer(senderAbility);
			if (resolvedAbility != null && resolvedAbility.ability == requestedActiveAbility) {
				return resolvedAbility;
			}
			
			Ability requestedMovesetAbility = power.getAbility(requestedActiveAbility.name());
			if (requestedMovesetAbility != requestedActiveAbility) {
				JojoMod.getLogger().warn("Ignoring client ability input from {} key {} input {}: requested active ability {} is not in the server moveset.", 
						player.getName().getString(), payload.key, payload.inputEvent, requestedActiveAbility.name());
				return null;
			}
			
			AbilityConditionCheck directAbility = power.updateAvailableMoves().getContextVariationContainer(requestedActiveAbility);
			if (directAbility != null && directAbility.ability == requestedActiveAbility) {
				return directAbility;
			}
			
			if (requestedActiveAbility.isAbilityAvailable(power)) {
				if (resolvedAbility != null) {
					JojoMod.getLogger().debug("Using client-selected active ability {} for {} key {} input {}; server context currently resolved {}.",
							requestedActiveAbility.name(), player.getName().getString(), payload.key, payload.inputEvent, resolvedAbility.ability.name());
				}
				return power.updateAvailableMoves().getCheckedContainerFor(power, requestedActiveAbility);
			}
			
			JojoMod.getLogger().warn("Ignoring unavailable client ability input from {} key {} input {}: requested active ability {}.", 
					player.getName().getString(), payload.key, payload.inputEvent, requestedActiveAbility.name());
			return null;
		}

		private static Ability getSenderMovesetAbility(ServerPlayer player, Ability baseAbility) {
			Power<?> power = baseAbility.getUserPower(player);
			if (power == null) {
				return null;
			}
			Ability senderAbility = power.getAbility(baseAbility.name());
			if (senderAbility != baseAbility) {
				return null;
			}
			return senderAbility;
		}

		private static final class AimTargetTransaction {
			private final LivingComponentAction playerAction;
			private final ActionTargetAim.Snapshot playerBefore;
			private final ActionTargetAim.Snapshot playerTarget;
			@Nullable private final StandEntity stand;
			@Nullable private final LivingComponentAction standAction;
			@Nullable private final ActionTargetAim.Snapshot standBefore;
			@Nullable private final ActionTargetAim.Snapshot standTarget;
			private boolean started;

			private AimTargetTransaction(LivingComponentAction playerAction, ActionTargetAim.Snapshot playerTarget,
					@Nullable StandEntity stand, @Nullable LivingComponentAction standAction,
					@Nullable ActionTargetAim.Snapshot standTarget) {
				this.playerAction = playerAction;
				this.playerBefore = playerAction.entityAim.snapshot();
				this.playerTarget = playerTarget;
				this.stand = stand;
				this.standAction = standAction;
				this.standBefore = standAction != null ? standAction.entityAim.snapshot() : null;
				this.standTarget = standTarget;
			}

			private static AimTargetTransaction resolve(
					ClAbilityInputPacket payload, ServerPlayer player) {
				LivingComponentAction playerAction = LivingComponentAction.getComponent(player);
				var playerTarget = ActionTargetAim.fromClient(payload.playerAimTarget, player.level());
				// Never the player, as ClAimTargetPacket stores it (LivingComponentAction.setUserAimFromClient).
				if (playerAction.isUserItself(playerTarget.target()) || playerAction.isUnperceived(playerTarget.target())) {
					playerTarget = new ActionTargetAim.Snapshot(ActionTarget.EMPTY, false, null);
				}
				StandEntity stand = StandUtil.getSummonedStand(player);
				LivingComponentAction standAction = stand != null ? LivingComponentAction.getComponent(stand) : null;
				ActionTargetAim.Snapshot standTarget = null;
				if (standAction != null) {
					standTarget = ActionTargetAim.fromClient(payload.standAimTarget, player.level());
					if (standAction.isUnperceived(standTarget.target())) {
						standTarget = new ActionTargetAim.Snapshot(ActionTarget.EMPTY, false, null);
					}
					if (standTarget.target().getType() == ActionTarget.TargetType.EMPTY) {
						// The ordinary fallback stays independent of a part picked specifically for the Stand.
						boolean usePlayer = playerTarget.target().getType() != ActionTarget.TargetType.EMPTY;
						standTarget = new ActionTargetAim.Snapshot(usePlayer ? playerTarget.target().copy() : ActionTarget.EMPTY,
								!usePlayer && standTarget.missing(),
								standTarget.missing() ? standTarget.missingId() : playerTarget.missingId());
					}
				}
				return new AimTargetTransaction(playerAction, playerTarget, stand, standAction, standTarget);
			}

			private void apply() {
				started = true;
				playerAction.entityAim.restore(playerTarget);
				setStandTarget(standTarget);
			}

			private void rollback() {
				if (!started) {
					return;
				}
				playerAction.entityAim.restore(playerBefore);
				setStandTarget(standBefore);
			}

			private void setStandTarget(@Nullable ActionTargetAim.Snapshot target) {
				if (stand == null || standAction == null || target == null) {
					return;
				}
				standAction.entityAim.restore(target);
				if (standAction.entityAim.checkDirty()) {
					PacketDistributor.sendToPlayersTrackingEntityAndSelf(
							stand,
							new TrAimTargetPacket(stand.getId(), target.target()));
				}
			}
		}
		
	}
	
	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
	
}
