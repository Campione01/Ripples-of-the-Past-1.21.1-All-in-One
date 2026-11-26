package rotp.core.client.sound;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.client.sound.sounds.EntityLingeringSoundInstance;
import rotp.core.client.sound.sounds.VoicePackLineSoundInstance;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.voiceline.VoiceLinePacks.PickedLine;
import rotp.core.network.s2c.PlayVoiceLinePacket;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class ClientVoiceLineManager {
	private static final VoiceLineSlots<SoundInstance> SLOTS = new VoiceLineSlots<>();
	private static final VoiceLineSlots.Sounds<SoundInstance> SOUNDS = new VoiceLineSlots.Sounds<>() {
		@Override
		public boolean isActive(SoundInstance sound) {
			return Minecraft.getInstance().getSoundManager().isActive(sound);
		}

		@Override
		public void stop(SoundInstance sound) {
			Minecraft.getInstance().getSoundManager().stop(sound);
		}

		@Override
		public void play(SoundInstance sound) {
			ClientsideSoundsHelper.playNonVanillaClassSound(sound);
		}
	};
	private static final Set<Integer> LAST_VOICE_LINE_TRIGGERED = new HashSet<>();

	private ClientVoiceLineManager() {}

	public static boolean playVoiceLine(Entity entity, @Nullable SoundEvent soundEvent, @Nullable SoundSource source,
			float volume, float pitch, boolean interrupt) {
		if (entity == null || soundEvent == null || source == null
				|| !ClientModSettings.getSettingsReadOnly().characterVoiceLines) {
			voiceLineNotTriggered(entity);
			return false;
		}
		if (!SLOTS.mayStart(entity.getId(), interrupt, SOUNDS)) {
			voiceLineNotTriggered(entity);
			return false;
		}

		SoundInstance sound = new EntityLingeringSoundInstance(soundEvent, source, volume, pitch, entity, entity.level());
		return play(entity, sound, interrupt);
	}

	/** A line from the server: a voice pack's line for its trigger and speaker if one is loaded, else the 1.16 sound. */
	public static boolean playVoiceLine(Entity entity, PlayVoiceLinePacket line) {
		PickedLine packLine = ClientVoiceLinePacksLoader.getPacks().pick(line.triggerId(), line.speaker(), entity.getRandom());
		if (packLine == null) {
			return playVoiceLine(entity, line.sound() != null ? line.sound().value() : null,
					line.source(), line.volume(), line.pitch(), line.interrupt());
		}
		if (line.source() == null || !ClientModSettings.getSettingsReadOnly().characterVoiceLines
				|| !SLOTS.mayStart(entity.getId(), line.interrupt(), SOUNDS)) {
			voiceLineNotTriggered(entity);
			return false;
		}
		Holder<SoundEvent> stopsWith = line.sound() != null ? line.sound() : line.trigger();
		ResourceLocation stopId = stopsWith.unwrapKey().map(ResourceKey::location).orElseGet(() -> stopsWith.value().getLocation());
		Component subtitle = packLine.subtitle().<Component>map(Component::translatable).orElse(null);
		return play(entity, new VoicePackLineSoundInstance(packLine.sound(), subtitle, stopId,
				line.source(), line.volume(), line.pitch(), entity), line.interrupt());
	}

	// an interrupting line stops the speaker's line before it; others reach here only when that one is over
	private static boolean play(Entity entity, SoundInstance sound, boolean interrupt) {
		LAST_VOICE_LINE_TRIGGERED.add(entity.getId());
		SLOTS.start(entity.getId(), sound, interrupt, SOUNDS);
		return true;
	}

	public static void voiceLineNotTriggered(@Nullable Entity entity) {
		if (entity != null) {
			LAST_VOICE_LINE_TRIGGERED.remove(entity.getId());
		}
	}

	public static boolean lastVoiceLineTriggered(Entity entity) {
		return entity != null && LAST_VOICE_LINE_TRIGGERED.contains(entity.getId());
	}

	// a voice line holds its entity and level until the same entity id speaks again
	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		SLOTS.clear();
	}
}
