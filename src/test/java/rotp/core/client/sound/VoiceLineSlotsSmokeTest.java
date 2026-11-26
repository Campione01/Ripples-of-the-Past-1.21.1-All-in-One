package rotp.core.client.sound;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * R773 FE redo: a voice line sent with the interrupt flag (PlayVoiceLinePacket) stops the line its speaker is still saying;
 * without the flag, a speaker says one line at a time, as before. Review finding: the client let both play over each other.
 */
public final class VoiceLineSlotsSmokeTest {
	private VoiceLineSlotsSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		FakeSounds sounds = new FakeSounds();
		VoiceLineSlots<String> slots = new VoiceLineSlots<>();

		require(slots.mayStart(1, false, sounds), "a speaker who says nothing may start a line");
		slots.start(1, "A", false, sounds);
		require(sounds.events.equals(List.of("play A")), "the first line plays: " + sounds.events);
		require(slots.isSpeaking(1, sounds), "the speaker is saying A");

		require(!slots.mayStart(1, false, sounds), "a line without the interrupt flag waits for the one playing");
		require(slots.mayStart(2, false, sounds), "another speaker is not held back by A");

		require(slots.mayStart(1, true, sounds), "an interrupting line may start over A");
		slots.start(1, "B", true, sounds);
		require(sounds.events.equals(List.of("play A", "stop A", "play B")),
				"an interrupting line stops the line before it, then plays: " + sounds.events);
		require(!sounds.active.contains("A") && sounds.active.contains("B"), "only B is heard: " + sounds.active);

		sounds.active.remove("B");
		require(!slots.isSpeaking(1, sounds), "a line that ended frees its speaker");
		require(slots.mayStart(1, false, sounds), "after it ended, a line without the flag may start");
		slots.start(1, "C", true, sounds);
		require(sounds.events.equals(List.of("play A", "stop A", "play B", "play C")),
				"an interrupting line does not stop a line that already ended: " + sounds.events);

		slots.start(2, "D", false, sounds);
		slots.start(1, "E", true, sounds);
		require(sounds.active.contains("D"), "a speaker's interrupting line never stops another speaker's: " + sounds.active);

		slots.clear();
		require(!slots.isSpeaking(1, sounds) && !slots.isSpeaking(2, sounds), "leaving the world forgets every line");

		String manager = compact(source("client/sound/ClientVoiceLineManager.java"));
		require(manager.contains("SLOTS.start(entity.getId(),sound,interrupt,SOUNDS);"),
				"the manager passes the packet's interrupt flag to the line it starts");
		require(manager.contains("play(entity,sound,interrupt);") && manager.contains("line.pitch(),entity),line.interrupt());"),
				"both the 1.16 sound and the voice pack line carry the flag");
		require(manager.contains("Minecraft.getInstance().getSoundManager().stop(sound);"), "a stopped line is stopped in the game");
	}

	private static final class FakeSounds implements VoiceLineSlots.Sounds<String> {
		final List<String> events = new ArrayList<>();
		final Set<String> active = new HashSet<>();

		@Override
		public boolean isActive(String sound) {
			return active.contains(sound);
		}

		@Override
		public void stop(String sound) {
			events.add("stop " + sound);
			active.remove(sound);
		}

		@Override
		public void play(String sound) {
			events.add("play " + sound);
			active.add(sound);
		}
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("VoiceLineSlotsSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("VoiceLineSlotsSmokeTest: " + message);
		}
	}
}
