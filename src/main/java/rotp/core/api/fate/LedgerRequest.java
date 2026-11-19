package rotp.core.api.fate;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.WholeWorldSession;

import net.minecraft.resources.ResourceLocation;

/**
 * What a recording is opened with.
 *
 * @param source the ability it belongs to
 * @param owner  the player it belongs to, if any
 * @param reach  the whole-world session whose landing the recording starts from. Creatures are recorded where that
 *               session reaches ({@link WholeWorldSession#reaches}), players everywhere. Each committed rewind of the
 *               session is a new landing: the recording starts again there, empty. Null: creatures everywhere, and
 *               only {@link LedgerRecording#restart()} starts it again.
 */
public record LedgerRequest(ResourceLocation source, @Nullable UUID owner, @Nullable WholeWorldSession reach) {

	public LedgerRequest {
		Objects.requireNonNull(source, "source");
	}
}
