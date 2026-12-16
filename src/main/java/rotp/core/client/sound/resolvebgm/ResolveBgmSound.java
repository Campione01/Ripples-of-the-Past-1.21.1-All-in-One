package rotp.core.client.sound.resolvebgm;

import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.valueproviders.ConstantFloat;
import rotp.core.client.sound.StandOstSound;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;

/**
 * Resolve music from a file of the player's own: the Stand OST's instance, holding the music and fading out as it does,
 * that streams the file and loops it while Resolve lasts. A file that does not decode plays the Stand's OST instead.
 */
public final class ResolveBgmSound extends StandOstSound {
	public static final String CANNOT_PLAY = "jojo_ripples.resolve_bgm.cannot_play";
	private static final ResourceLocation ID = JojoMod.resLoc("resolve_bgm");
	// one line per file for the whole game, however often Resolve comes back
	private static final Set<String> TOLD = ConcurrentHashMap.newKeySet();
	private final Path file;
	private final @Nullable SoundEvent standOst;
	private final Runnable failed;
	private volatile @Nullable ResourceLocation fallbackPath;

	public ResolveBgmSound(Path file, @Nullable SoundEvent standOst, float volume, Minecraft mc, Runnable failed) {
		super(SoundEvent.createVariableRangeEvent(ID), mc, volume);
		this.file = file;
		this.standOst = standOst;
		this.failed = failed;
		this.looping = true;
	}

	/** What Resolve plays by the player's setting: the Stand's OST, a file of theirs, or nothing (null). */
	public static @Nullable StandOstSound forResolve(Minecraft mc, @Nullable SoundEvent standOst) {
		ClientModSettings settings = ClientModSettings.getInstance();
		String setting = settings == null ? ResolveBgmChoice.STAND_OST : ClientModSettings.getSettingsReadOnly().resolveBgm;
		float volume = settings == null ? 1.0F : ClientModSettings.getSettingsReadOnly().resolveBgmVolume / 100.0F;
		ResolveBgmChoice.Pick pick = ResolveBgmChoice.pick(setting, ResolveBgmChoice.gameFolder());
		return switch (pick.kind()) {
			case OFF -> null;
			case FILE -> new ResolveBgmSound(pick.file(), standOst, volume, mc, () -> tell(mc, pick.name()));
			case MISSING -> {
				tell(mc, pick.name());
				yield standOst == null ? null : new StandOstSound(standOst, mc, volume);
			}
			case STAND_OST -> standOst == null ? null : new StandOstSound(standOst, mc, volume);
		};
	}

	/** The one plain line, once per file, that a chosen file did not play; from any thread. */
	public static void tell(Minecraft mc, String name) {
		if (TOLD.add(name)) {
			mc.execute(() -> mc.gui.getChat().addMessage(Component.translatable(CANNOT_PLAY, name)));
		}
	}

	@Override
	public WeighedSoundEvents resolve(SoundManager manager) {
		// streamed as a record is, so the engine reads it a little at a time through getStream below
		sound = new Sound(ID, ConstantFloat.of(1.0F), ConstantFloat.of(1.0F), 1, Sound.Type.FILE, true, false, 16);
		fallbackPath = null;
		if (standOst != null) {
			WeighedSoundEvents events = manager.getSoundEvent(standOst.getLocation());
			Sound own = events == null ? null : events.getSound(random);
			if (own != null && own != SoundManager.EMPTY_SOUND && own != SoundManager.INTENTIONALLY_EMPTY_SOUND) {
				fallbackPath = own.getPath();
			}
		}
		return new WeighedSoundEvents(ID, null);
	}

	@Override
	public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
		ResourceLocation fallback = fallbackPath;
		// the Stand's OST in its place plays once, as it would have
		return ResolveBgmStreams.openOr(file, looping, Util.nonCriticalIoPool(), failed,
				() -> fallback == null ? null : buffers.getStream(fallback, false));
	}
}
