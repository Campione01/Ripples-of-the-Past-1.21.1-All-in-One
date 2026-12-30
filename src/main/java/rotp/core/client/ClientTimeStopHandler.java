package rotp.core.client;

import javax.annotation.Nullable;

import rotp.core.client.shader.ModShaders;
import rotp.core.mixin.client.timestop.MinecraftTimeStopAccessor;
import rotp.core.subsystems.timestop.TimeStopClientAwareness;
import rotp.core.subsystems.timestop.TimeStopState;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;

public final class ClientTimeStopHandler {
	private static boolean timeStopped;
	private static boolean lastCanMove = true;
	private static boolean canMoveWithoutTargetRelease = true;
	private static float partialTickStoppedAt;
	private static int timeStopTicks;
	private static int timeStopLength;
	private static Float lockedYRot;
	private static Float lockedXRot;
	private static ClientLevel awarenessLevel;

	private ClientTimeStopHandler() {}

	public static void clientTick(Minecraft mc) {
		alignAwarenessLevel(mc.level);
		if (mc.level == null || mc.player == null) {
			reset();
			TimeStopClientAwareness.reset();
			TimeStopState.clearClientInstances();
			return;
		}

		// Restricted sight sets the client's pause flag itself later in this tick.
		boolean paused = mc.isPaused();
		if (!paused) {
			tickEndFade();
		}
		boolean active = isTimeStoppedAtClientPlayer(mc);
		Boolean absoluteMove = mc.player != null ? TimeStopState.absoluteClientMovement(mc.player) : null;
		boolean canMove = absoluteMove != null ? absoluteMove : TimeStopClientAwareness.canMove();
		if (canMove) {
			applyTimeStopFloatClientPrediction(mc);
		}
		else {
			TimeStopState.clearTimeStopFloat(mc.player);
		}
		if (!active) {
			if (timeStopped) {
				timeStopTicks = 0;
				timeStopLength = 0;
			}
			timeStopped = false;
			lastCanMove = canMove;
			partialTickStoppedAt = 0.0F;
		}
		else {
			if (!timeStopped || lastCanMove != canMove) {
				partialTickStoppedAt = canMove ? mc.getTimer().getGameTimeDeltaPartialTick(true) : 0.0F;
			}
			if (!timeStopped) {
				timeStopTicks = 0;
				updateTimeStopTicksLeft();
			}
			timeStopped = true;
			lastCanMove = canMove;
			pauseClientIfVisionRestricted(mc);
		}
		tickClock(paused, active ? mc.player.chunkPosition() : null);
	}

	static void tickClock(boolean paused, @Nullable ChunkPos stoppedAt) {
		if (paused) {
			return;
		}
		TimeStopState.tickClientInstances();
		if (stoppedAt != null) {
			timeStopTicks++;
			updateTimeStopTicksLeft(stoppedAt);
		}
	}

	private static void tickEndFade() {
		ModShaders shaders = ModShaders.getInstance();
		if (shaders != null && shaders.timeStopShaderManager != null) {
			shaders.timeStopShaderManager.tickEndFade();
		}
	}

	public static void reset() {
		timeStopped = false;
		lastCanMove = true;
		canMoveWithoutTargetRelease = true;
		partialTickStoppedAt = 0.0F;
		timeStopTicks = 0;
		timeStopLength = 0;
		clearLockedRotation();
	}

	public static void updateTimeStopTicksLeft() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null && mc.player != null) {
			updateTimeStopTicksLeft(mc.player.chunkPosition());
		}
		else {
			timeStopLength = 0;
		}
	}

	private static void updateTimeStopTicksLeft(ChunkPos chunk) {
		int ticksLeft = TimeStopState.getClientDisplayInstance(chunk)
				.map(TimeStopState.Instance::ticksLeft)
				.orElse(0);
		timeStopLength = timeStopTicks + ticksLeft;
	}

	public static int getTimeStopTicks() {
		return timeStopTicks;
	}

	public static int getTimeStopLength() {
		return timeStopLength;
	}

	public static void setTimeStopClientState(boolean canSee, boolean canMove) {
		alignAwarenessLevel(Minecraft.getInstance().level);
		canMoveWithoutTargetRelease = canSee && canMove;
		TimeStopClientAwareness.apply(canSee, canMove);
		applyTimeStopClientState(canSee, canMove);
	}

	public static void setTimeStopClientState(boolean canSee, boolean canMove, boolean frozenView) {
		setTimeStopClientState(canSee, canMove, frozenView, canSee && canMove);
	}

	public static void setTimeStopClientState(boolean canSee, boolean canMove, boolean frozenView,
			boolean canMoveWithoutRelease) {
		alignAwarenessLevel(Minecraft.getInstance().level);
		canMoveWithoutTargetRelease = canMoveWithoutRelease;
		TimeStopClientAwareness.apply(canSee, canMove, frozenView);
		applyTimeStopClientState(canSee, canMove);
	}

	private static void applyTimeStopClientState(boolean canSee, boolean canMove) {
		boolean effectiveCanMove = canSee && canMove;
		setCanMoveInStoppedTime(effectiveCanMove);
		Minecraft mc = Minecraft.getInstance();
		partialTickStoppedAt = effectiveCanMove && mc.player != null
				? mc.getTimer().getGameTimeDeltaPartialTick(true)
				: 0.0F;
		ModShaders shaders = ModShaders.getInstance();
		if (shaders != null && shaders.timeStopShaderManager != null) {
			if (canSee) {
				shaders.timeStopShaderManager.requestShaderRestart();
			}
			else {
				shaders.timeStopShaderManager.reset();
			}
		}
	}

	private static void alignAwarenessLevel(ClientLevel level) {
		TimeStopState.bindClientPhysicsLevel(level);
		if (awarenessLevel != level) {
			awarenessLevel = level;
			reset();
			TimeStopClientAwareness.reset();
		}
	}

	private static void setCanMoveInStoppedTime(boolean canMove) {
		Minecraft mc = Minecraft.getInstance();
		if (canMove || mc.player == null) {
			clearLockedRotation();
		}
		else {
			lockRotation(mc.player);
		}
	}

	private static void lockRotation(LivingEntity player) {
		lockedYRot = player.getYRot();
		lockedXRot = player.getXRot();
	}

	private static void clearLockedRotation() {
		lockedYRot = null;
		lockedXRot = null;
	}

	public static void applyLockedRotation(LivingEntity player) {
		if (player == null) {
			return;
		}
		if (lockedYRot != null) {
			player.setYRot(lockedYRot);
			player.yRotO = lockedYRot;
		}
		if (lockedXRot != null) {
			player.setXRot(lockedXRot);
			player.xRotO = lockedXRot;
		}
	}

	public static boolean isTimeStoppedStatic() {
		return isTimeStoppedAtClientPlayer(Minecraft.getInstance());
	}

	public static boolean shouldFreezeVisualTick() {
		return isTimeStoppedStatic();
	}

	public static float getConstantWorldPartialTick(float normalPartialTick) {
		return isTimeStoppedStatic() ? 1.0F : normalPartialTick;
	}

	private static boolean shouldFreezeClientTimerForVision() {
		return isTimeStoppedStatic() && TimeStopClientAwareness.isVisionRestricted();
	}

	private static void pauseClientIfVisionRestricted(Minecraft mc) {
		if (TimeStopClientAwareness.isVisionRestricted()) {
			((MinecraftTimeStopAccessor) mc).jojo_ripples$setPause(true);
		}
	}

	public static float getConstantEntityPartialTick(Entity entity, float normalPartialTick) {
		if (entity != null && isEntityVisuallyFrozen(entity)) {
			return partialTickStoppedAt;
		}
		return normalPartialTick;
	}

	public static boolean isEntityVisuallyFrozen(Entity entity) {
		if (entity == null || entity.isRemoved()) {
			return false;
		}
		return TimeStopState.shouldFreezeClientPresentation(entity, Minecraft.getInstance().player,
				canMoveWithoutTargetRelease);
	}

	public static void refreshMovementInTimeStop(Entity entity, ChunkPos chunkPos, boolean canMove) {
		if (entity == null || !TimeStopState.isClientPhysicsCovered(entity.level(), chunkPos)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (entity == mc.player && !TimeStopState.isClientTargetReleased(entity)) {
			Boolean absoluteMove = TimeStopState.absoluteClientMovement(entity);
			boolean effectiveCanMove = TimeStopClientAwareness.canSee()
					&& (absoluteMove != null ? absoluteMove : canMove);
			canMoveWithoutTargetRelease = effectiveCanMove;
			TimeStopClientAwareness.apply(TimeStopClientAwareness.canSee(), effectiveCanMove);
			setCanMoveInStoppedTime(effectiveCanMove);
			partialTickStoppedAt = effectiveCanMove ? mc.getTimer().getGameTimeDeltaPartialTick(true) : 0.0F;
		}
		alignEntityInterpolationToCurrent(entity);
	}

	private static void alignEntityInterpolationToCurrent(Entity entity) {
		entity.xo = entity.getX();
		entity.yo = entity.getY();
		entity.zo = entity.getZ();
		entity.xOld = entity.getX();
		entity.yOld = entity.getY();
		entity.zOld = entity.getZ();
		entity.yRotO = entity.getYRot();
		entity.xRotO = entity.getXRot();
	}

	public static boolean shouldCancelSound(SoundInstance sound) {
		if (!isTimeStoppedStatic() || sound == null || sound.getAttenuation() != SoundInstance.Attenuation.LINEAR) {
			return false;
		}
		return !TimeStopClientAwareness.canSee()
				|| sound.getSource() == SoundSource.WEATHER
				|| sound.getSource() == SoundSource.BLOCKS;
	}

	public static boolean shouldFreezeHurtCamera(Entity cameraEntity) {
		return cameraEntity != null && isEntityVisuallyFrozen(cameraEntity);
	}

	private static boolean isTimeStoppedAtClientPlayer(Minecraft mc) {
		return mc.level != null && mc.player != null && isTimeStopped(mc.player);
	}

	private static boolean isTimeStopped(Entity entity) {
		return isTimeStoppedAtChunk(new ChunkPos(entity.blockPosition()));
	}

	private static boolean isTimeStoppedAtChunk(ChunkPos chunkPos) {
		return TimeStopState.getClientDisplayInstance(chunkPos).isPresent();
	}

	private static void applyTimeStopFloatClientPrediction(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) {
			return;
		}
		boolean inputHeld = isTimeStopFloatInput(mc, player);
		TimeStopState.Instance instance = TimeStopState.getOwnMovementStop(player);
		if (!TimeStopState.usesLegacySprintFloat(player.level()) || instance == null || instance.isStartupSettling()) {
			TimeStopState.clearTimeStopFloat(player);
			return;
		}
		TimeStopState.applyTimeStopFloat(player, inputHeld);
	}

	private static boolean isTimeStopFloatInput(Minecraft mc, LocalPlayer player) {
		return player.input != null && sprintKeyDown(mc) && player.input.jumping;
	}

	private static boolean sprintKeyDown(Minecraft mc) {
		InputConstants.Key key = mc.options.keySprint.getKey();
		if (key.getType() == InputConstants.Type.KEYSYM) {
			return InputConstants.isKeyDown(mc.getWindow().getWindow(), key.getValue());
		}
		return mc.options.keySprint.isDown();
	}
}
