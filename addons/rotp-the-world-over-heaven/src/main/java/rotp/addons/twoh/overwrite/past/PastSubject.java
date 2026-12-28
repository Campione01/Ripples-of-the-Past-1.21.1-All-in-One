package rotp.addons.twoh.overwrite.past;

import java.util.Locale;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import org.jetbrains.annotations.Nullable;

/** One line of a past: an entry of the log by its number, or something the game shows by its name. */
public record PastSubject(String id) {
    /** What is read from the being itself each time. */
    public enum Live {
        ORIGIN(PastKind.ORIGIN), OWNER(PastKind.OWNER), NAME(PastKind.NAME), CONVERSION(PastKind.CONVERSION), GRUDGE(PastKind.GRUDGE),
        TRADE(PastKind.VILLAGER), AGE(PastKind.AGE), RIDING(PastKind.RIDING), LEASH(PastKind.RIDING),
        STAND(PastKind.POWERS), RACE(PastKind.POWERS);

        private final PastKind kind;
        // Not the line itself: whichever of the two classes is asked for first, the other one is not ready yet.
        private final String id = name().toLowerCase(Locale.ROOT);

        Live(PastKind kind) {
            this.kind = kind;
        }

        PastKind kind() {
            return kind;
        }

        public PastSubject subject() {
            return new PastSubject(id);
        }
    }

    static final Codec<PastSubject> CODEC = Codec.STRING.comapFlatMap(id -> {
        PastSubject subject = parse(id);
        return subject == null ? DataResult.error(() -> "Not a line of a past: " + id) : DataResult.success(subject);
    }, PastSubject::id);

    public static PastSubject entry(int key) {
        return new PastSubject(Integer.toString(key));
    }

    /** Null for what names no line. */
    @Nullable
    static PastSubject parse(String id) {
        for (Live live : Live.values()) {
            if (live.id.equals(id)) return live.subject();
        }
        return id.matches("[1-9][0-9]{0,8}") ? new PastSubject(id) : null;
    }

    /** The number of the entry, 0 for a live line. */
    int key() {
        return Character.isDigit(id.charAt(0)) ? Integer.parseInt(id) : 0;
    }

    /** Null for an entry of the log. */
    @Nullable
    Live live() {
        for (Live live : Live.values()) {
            if (live.id.equals(id)) return live;
        }
        return null;
    }
}
