package rotp.core.client.sound.resolvebgm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.sounds.SoundSource;
import rotp.core.core.JojoMod;

/**
 * The settings screen's preview of a Resolve music file: one at a time, at the chosen volume, holding the game's music as
 * Resolve does. It stops when pressed again, when the screen closes, or when Resolve starts.
 */
public final class ResolveBgmPreview {
	private static @Nullable ResolveBgmSound playing;
	private static @Nullable String playingName;
	private static @Nullable String failedName;
	private static @Nullable String mutedName;

	private ResolveBgmPreview() {}

	public static boolean isPlaying(String name) {
		Minecraft mc = Minecraft.getInstance();
		// the engine let go of it (its end, a resource reload): the music comes back as it does after Resolve
		if (playing != null && (playing.isStopped() || !mc.getSoundManager().isActive(playing))) {
			playing.restoreMusic();
			playing = null;
			playingName = null;
		}
		return playing != null && name.equals(playingName);
	}

	/** The file whose last preview did not play, or null. */
	public static @Nullable String failed() {
		return failedName;
	}

	/** Whether the last preview of {@code name} went unheard as a volume was at 0, and one at {@code volume} still is. */
	public static boolean muted(String name, float volume) {
		Options options = Minecraft.getInstance().options;
		return name.equals(mutedName)
				&& silent(volume, options.getSoundSourceVolume(SoundSource.MASTER), options.getSoundSourceVolume(SoundSource.RECORDS));
	}

	/** What the sound engine plays at no volume, and so turns down: Master, Jukebox/Note Blocks or the music's own at 0. */
	static boolean silent(float volume, float master, float records) {
		return volume <= 0 || master <= 0 || records <= 0;
	}

	public static void play(String name, float volume) {
		stop();
		Path folder = ResolveBgmChoice.gameFolder();
		ResolveBgmChoice.Pick pick = ResolveBgmChoice.pick(name, folder);
		failedName = null;
		mutedName = null;
		if (pick.kind() != ResolveBgmChoice.Kind.FILE) {
			failedName = name;
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		ResolveBgmSound sound = new ResolveBgmSound(pick.file(), null, volume, mc, () -> mc.execute(() -> failedToPlay(name)));
		mc.getSoundManager().play(sound);
		if (mc.getSoundManager().isActive(sound)) {
			sound.muteMusic();
			playing = sound;
			playingName = name;
		}
		// the engine turns a sound down without a word: at no volume, or with no channel free or no audio device
		else if (silent(volume, mc.options.getSoundSourceVolume(SoundSource.MASTER), mc.options.getSoundSourceVolume(sound.getSource()))) {
			mutedName = name;
		}
		else {
			failedName = name;
		}
	}

	private static void failedToPlay(String name) {
		if (name.equals(playingName)) {
			stop();
		}
		failedName = name;
	}

	public static void stop() {
		ResolveBgmSound sound = playing;
		if (sound != null) {
			playing = null;
			playingName = null;
			sound.stopOst();
			// the settings screen pauses a world of one's own, and a paused engine would not stop a sound until it went on
			Minecraft.getInstance().getSoundManager().stop(sound);
		}
	}

	/** Opens the folder in the system's file browser, made first if it is not there. */
	public static void openFolder() {
		Path folder = ResolveBgmChoice.gameFolder();
		if (folder == null) {
			return;
		}
		try {
			Files.createDirectories(folder);
		}
		catch (IOException e) {
			JojoMod.LOGGER.warn("Cannot make the Resolve music folder {}", folder, e);
			return;
		}
		Util.getPlatform().openFile(folder.toFile());
	}
}
