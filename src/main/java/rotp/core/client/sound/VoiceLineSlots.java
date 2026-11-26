package rotp.core.client.sound;

import java.util.HashMap;
import java.util.Map;

/**
 * Who is speaking: one voice line per speaker at a time. A line sent with the interrupt flag stops the one its speaker is
 * still saying; any other line waits its turn (is not said) while that one plays. No client types, so that a smoke test can
 * drive it with its own sounds.
 */
public final class VoiceLineSlots<S> {
	public interface Sounds<S> {
		boolean isActive(S sound);

		void stop(S sound);

		void play(S sound);
	}

	private final Map<Integer, S> current = new HashMap<>();

	public boolean isSpeaking(int speakerId, Sounds<S> sounds) {
		S line = current.get(speakerId);
		if (line == null) {
			return false;
		}
		if (!sounds.isActive(line)) {
			current.remove(speakerId);
			return false;
		}
		return true;
	}

	public boolean mayStart(int speakerId, boolean interrupt, Sounds<S> sounds) {
		return interrupt || !isSpeaking(speakerId, sounds);
	}

	public void start(int speakerId, S line, boolean interrupt, Sounds<S> sounds) {
		S previous = current.put(speakerId, line);
		if (interrupt && previous != null && previous != line && sounds.isActive(previous)) {
			sounds.stop(previous);
		}
		sounds.play(line);
	}

	public void clear() {
		current.clear();
	}
}
