package rotp.core.client.sound.resolvebgm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;
import rotp.core.util.mod.LogOnce;

/**
 * The Resolve music setting: the Stand's own OST, none, or an audio file of the player's own from the {@value #FOLDER}
 * folder beside the client settings. Plain file work, no sound: the settings load it, the screen lists it.
 */
public final class ResolveBgmChoice {
	public static final String KEY = "resolveBgm";
	public static final String VOLUME_KEY = "resolveBgmVolume";
	public static final String STAND_OST = "STAND_OST";
	public static final String OFF = "OFF";
	public static final List<String> FIXED = List.of(STAND_OST, OFF);
	public static final String FOLDER = "resolve_bgm";
	public static final int DEFAULT_VOLUME = 100;

	public enum Format { OGG, WAV, MP3 }

	/** What Resolve plays by a setting. */
	public enum Kind { STAND_OST, OFF, FILE, MISSING }

	/** {@code file} for FILE and MISSING, where it would be. */
	public record Pick(Kind kind, String name, @Nullable Path file) {}

	private ResolveBgmChoice() {}

	public static @Nullable Format formatOf(String name) {
		int dot = name.lastIndexOf('.');
		if (dot <= 0) {
			return null;
		}
		return switch (name.substring(dot + 1).toLowerCase(Locale.ROOT)) {
			case "ogg" -> Format.OGG;
			case "wav" -> Format.WAV;
			case "mp3" -> Format.MP3;
			default -> null;
		};
	}

	/** A name the setting can hold for a file: one in the folder itself, so a saved value never points anywhere else. */
	public static boolean isFileName(@Nullable String name) {
		if (name == null || name.isEmpty() || name.length() > 255 || formatOf(name) == null) {
			return false;
		}
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (c < 0x20 || c == '/' || c == '\\' || c == ':') {
				return false;
			}
		}
		return true;
	}

	public static boolean isValid(@Nullable String value) {
		return FIXED.contains(value) || isFileName(value);
	}

	public static Path folder(Path settingsDirectory) {
		return settingsDirectory.resolve(FOLDER);
	}

	/** The folder of the game's client settings, or null before they are loaded. */
	public static @Nullable Path gameFolder() {
		ClientModSettings settings = ClientModSettings.getInstance();
		return settings == null ? null : folder(settings.directory().toPath());
	}

	/** The folder's audio files by name, A to Z whatever their case; none when there is no folder. */
	public static List<String> files(@Nullable Path folder) {
		if (folder == null || !Files.isDirectory(folder)) {
			return List.of();
		}
		try (Stream<Path> paths = Files.list(folder)) {
			return paths.filter(Files::isRegularFile).map(path -> path.getFileName().toString()).filter(ResolveBgmChoice::isFileName)
					.sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder())).toList();
		}
		catch (IOException | UncheckedIOException e) {
			LogOnce.warn(JojoMod.getLogger(), folder, "The Resolve music folder cannot be read: {}", folder, e);
			return List.of();
		}
	}

	/** What the row offers: the Stand's own music, none, each file, and a chosen file that is no longer there, as it was. */
	public static List<String> choices(List<String> files, @Nullable String current) {
		List<String> choices = new ArrayList<>(FIXED);
		choices.addAll(files);
		if (isFileName(current) && !choices.contains(current)) {
			choices.add(current);
		}
		return List.copyOf(choices);
	}

	public static Pick pick(@Nullable String setting, @Nullable Path folder) {
		if (OFF.equals(setting)) {
			return new Pick(Kind.OFF, OFF, null);
		}
		if (!isFileName(setting)) {
			return new Pick(Kind.STAND_OST, STAND_OST, null);
		}
		Path file;
		try {
			file = folder == null ? null : folder.resolve(setting);
		}
		// a name another system allows and this one does not (Windows refuses ? * | < > "): no such file here
		catch (InvalidPathException e) {
			return new Pick(Kind.MISSING, setting, null);
		}
		boolean there = file != null && Files.isRegularFile(file) && Files.isReadable(file);
		return new Pick(there ? Kind.FILE : Kind.MISSING, setting, file);
	}
}
