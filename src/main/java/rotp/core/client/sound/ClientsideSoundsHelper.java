package rotp.core.client.sound;

import java.util.Optional;
import java.util.function.DoubleSupplier;

import javax.annotation.Nullable;

import rotp.core.JojoModLivingVariables;
import rotp.core.api.client.time.ClientRegionalTimeDilationPolicies;
import rotp.core.api.client.time.ClientRegionalTimeDilationQuery;
import rotp.core.api.client.time.ClientRegionalTimeDilationSurface;
import rotp.core.client.ClientGlobals;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.standskin.sound.SoundInstanceWithStandSkin;
import rotp.core.client.sound.sounds.EntityStoppableSoundInstance;
import rotp.core.core.JojoMod;
import rotp.core.mixin.client.time.AbstractSoundInstanceRegionalTimeDilationAccessor;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public class ClientsideSoundsHelper {
	
	/**
	 * Call this right before calling {@link net.minecraft.client.sounds.SoundEngine#play(SoundInstance)}
	 * (or when it's abstracted behind something like ClientLevel#playLocalSound or SoundManager#play)
	 */
	public static SoundEvent withStandSkin(SoundEvent soundEvent, ResourceLocation standId, Optional<ResourceLocation> standSkin) {
		ClientsideSoundsHelper.standSkin_soundEvent = soundEvent;
		ClientsideSoundsHelper.standSkin_standId = standId;
		ClientsideSoundsHelper.standSkin_standSkin = standSkin;
		return soundEvent;
	}
	
	public static SoundEvent withStandSkin(SoundEvent soundEvent, StandEntity standEntity) {
		return withStandSkin(soundEvent, standEntity.getStandType(), standEntity.getStandSkin());
	}
	
	public static SoundEvent withStandSkin(SoundEvent soundEvent, StandPower standPower) {
		if (standPower != null) {
			StandType standType = standPower.getPowerType();
			return withStandSkin(soundEvent, standType != null ? standType.getId() : null, standPower.getSelectedSkin());
		}
		else {
			return soundEvent;
		}
	}

	/**
	 * Whether the Stand's skin, or else the sound pack, has a sample for the event. An event with an empty "sounds"
	 * list plays nothing, and handing it to the sound engine only logs a warning.
	 */
	public static boolean hasSample(SoundEvent soundEvent, StandEntity standEntity) {
		StandSkin skin = StandSkinsLoader.getInstance().getSkin(standEntity);
		WeighedSoundEvents sounds = skin != null ? skin.getSoundEvent(soundEvent.getLocation()) : null;
		if (sounds == null) {
			sounds = Minecraft.getInstance().getSoundManager().getSoundEvent(soundEvent.getLocation());
		}
		return hasSample(sounds);
	}

	static boolean hasSample(@Nullable WeighedSoundEvents sounds) {
		return sounds != null && !sounds.list.isEmpty() && sounds.getWeight() > 0;
	}

	
	/*
	 * We can actually reference our implementations of SoundInstance (for example, EntityStoppableSoundInstance) anywhere,
	 * unlike the vanilla classes (such as EntityBoundSoundInstance) that have @OnlyIn annotation and therefore are not present on dedicated server.
	 * We just can't reference the SoundInstance interface itself in this method's signature. because it is also only present on client.
	 * Of course we can still only call this on a logical client side (if Level#isClientSide() is true).
	 */
	public static void playNonVanillaClassSound(Object soundInstance) {
		Minecraft.getInstance().getSoundManager().play((SoundInstance) soundInstance);
	}

	/**
	 * A Stand's clip for one phase of a move, played once (1.16 playStandEntityCancelableActionSound): at the Stand, in
	 * its skin, for those who hear it, cut off as the action leaves the phase, is broken off or is over. Client side.
	 */
	public static void playStandActionClip(SoundEvent soundEvent, StandEntity stand, EntityActionInstance action,
			ActionPhase phase, float volume, float pitch) {
		if (ClientGlobals.canHearStand(stand)) {
			playActionClip(withStandSkin(soundEvent, stand), stand, action, phase, volume, pitch);
		}
	}

	/**
	 * The same for a clip whose listener and skin the caller has settled: a user's own voice, a Stand without a body.
	 * Plays at the source and ends with the phase as above. Client side.
	 */
	public static void playActionClip(SoundEvent soundEvent, Entity source, EntityActionInstance action,
			ActionPhase phase, float volume, float pitch) {
		playNonVanillaClassSound(new EntityStoppableSoundInstance(soundEvent, source.getSoundSource(), volume, pitch,
				source, source.level().random.nextLong(), () -> action.hasLeftPhase(phase)));
	}

	public static void playLoopingActionSound(SoundEvent soundEvent, LivingEntity entity, EntityActionInstance action,
			ActionPhase phase, float volume, float pitch) {
		playLoopingActionSound(soundEvent, entity, action, phase, volume, pitch, 0);
	}

	public static void playLoopingActionSound(SoundEvent soundEvent, LivingEntity entity, EntityActionInstance action,
			ActionPhase phase, float volume, float pitch, int fadeOutTicks) {
		playLoopingActionSound(soundEvent, entity, action, phase, volume, pitch, fadeOutTicks, null);
	}

	// volumeFactor (0..1, read each tick) scales the volume while the action runs
	public static void playLoopingActionSound(SoundEvent soundEvent, LivingEntity entity, EntityActionInstance action,
			ActionPhase phase, float volume, float pitch, int fadeOutTicks, @Nullable DoubleSupplier volumeFactor) {
		playLoopingActionSound(soundEvent, entity, action, phase, volume, pitch, fadeOutTicks, 0.0F, volumeFactor);
	}

	// fadeOutStep above 0: after the action the volume drops by that step per tick until silent (1.16 HamonEnergySound)
	public static void playLoopingActionSound(SoundEvent soundEvent, LivingEntity entity, EntityActionInstance action,
			ActionPhase phase, float volume, float pitch, int fadeOutTicks, float fadeOutStep, @Nullable DoubleSupplier volumeFactor) {
		playNonVanillaClassSound(new EntityStoppableSoundInstance(soundEvent, entity.getSoundSource(), volume, pitch,
				true, entity, entity.level().random.nextLong(),
				() -> action.isOver() || action.getPhase() != phase, fadeOutTicks, fadeOutStep, volumeFactor));
	}



	// Internal Stand skin handler section
	
	private static SoundEvent standSkin_soundEvent;
	private static ResourceLocation standSkin_standId;
	private static Optional<ResourceLocation> standSkin_standSkin;
	
	// This event can come off the client thread. What it asks of the world here only reads; the Stand skin waiting
	// above was set on the client thread for that thread's own next sound.
	@SubscribeEvent
	public static void onSoundPlayed(PlaySoundEvent event) {
		if (standSkin_soundEvent != null && Minecraft.getInstance().isSameThread()) {
			SoundInstance sound = event.getSound();
			if (sound != null && standSkin_soundEvent.getLocation().equals(sound.getLocation())) {
				if (sound instanceof SoundInstanceWithStandSkin withSkin) {
					withSkin.jojo_ripples$setStandSkin(standSkin_standId, standSkin_standSkin);
				}
				standSkin_soundEvent = null;
				standSkin_standId = null;
				standSkin_standSkin = null;
			}
		}

		if (rotp.core.client.ClientTimeStopHandler.shouldCancelSound(event.getSound())) {
			event.setSound(null);
		}

		attenuateDyingBodySound(event);
		applyRegionalTimeDilation(event);
	}

	private static void applyRegionalTimeDilation(
			PlaySoundEvent event) {
		SoundInstance sound = event.getSound();
		if (!(sound instanceof
				AbstractSoundInstanceRegionalTimeDilationAccessor access)) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Vec3 position = sound.isRelative() && minecraft.player != null
				? minecraft.player.position()
				: new Vec3(sound.getX(), sound.getY(), sound.getZ());
		float factor = ClientRegionalTimeDilationPolicies.resolve(
				new ClientRegionalTimeDilationQuery(
						ClientRegionalTimeDilationSurface.SOUND,
						position,
						minecraft.player));
		if (factor < 1.0F) {
			access.jojo_ripples$setRegionalTimeDilationPitch(
					access.jojo_ripples$getRegionalTimeDilationBasePitch()
							* factor);
		}
	}

	private static void attenuateDyingBodySound(PlaySoundEvent event) {
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		SoundInstance sound = event.getSound();
		if (player == null || player.isSpectator() || player.isDeadOrDying()
				|| sound == null || sound.getAttenuation() != SoundInstance.Attenuation.LINEAR) {
			return;
		}

		// read only: creating the data here would attach it to the player from the thread that plays the sound
		JojoModLivingVariables playerVars = JojoModLivingVariables.getIfPresent(player);
		if (playerVars == null || !playerVars.isDyingBody()) {
			return;
		}
		float progress = playerVars.getDyingBodyProgress();
		if (progress > 0.8F) {
			float volumeMult;
			if (progress < 0.84F) {
				volumeMult = 20.0F * (1.0F - progress) - 3.0F;
			}
			else {
				volumeMult = 1.25F * (1.0F - progress);
			}
			if (sound instanceof AbstractSoundInstance abstractSound) {
				abstractSound.volume *= volumeMult;
			}
		}
	}

	@SubscribeEvent
	public static void resetJustInCase(ClientTickEvent.Post event) {
		if (standSkin_soundEvent != null) {
			standSkin_soundEvent = null;
			standSkin_standId = null;
			standSkin_standSkin = null;
		}
	}
}
