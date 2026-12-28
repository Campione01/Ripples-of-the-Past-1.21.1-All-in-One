package rotp.addons.twoh.overwrite.past;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;

/**
 * One line of a past.
 *
 * @param key its number in this log, 0 before it has one
 * @param from when it began, in game time of the overworld
 * @param until when it last went on, in the same time
 * @param other who did it or whom it was done to; empty for what the surroundings or the being itself did
 * @param undoneBy the rewrite that took the ground from under it; while that stands this did not happen either
 */
public record PastEntry(int key, long from, long until, Optional<PastBeing> other, PastDeed deed, Optional<UUID> undoneBy) {
    static final Codec<PastEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("key").forGetter(PastEntry::key),
            Codec.LONG.fieldOf("from").forGetter(PastEntry::from),
            Codec.LONG.fieldOf("until").forGetter(PastEntry::until),
            PastBeing.CODEC.optionalFieldOf("other").forGetter(PastEntry::other),
            PastDeed.CODEC.forGetter(PastEntry::deed),
            UUIDUtil.CODEC.optionalFieldOf("undone_by").forGetter(PastEntry::undoneBy)
    ).apply(instance, PastEntry::new));

    static PastEntry at(long gameTime, Optional<PastBeing> other, PastDeed deed) {
        return new PastEntry(0, gameTime, gameTime, other, deed, Optional.empty());
    }

    public PastKind kind() {
        return deed.kind();
    }

    boolean by(UUID being) {
        return other.isPresent() && other.get().id().equals(being);
    }

    boolean sameOther(PastEntry entry) {
        return other.map(PastBeing::id).equals(entry.other.map(PastBeing::id));
    }

    PastEntry withKey(int number) {
        return new PastEntry(number, from, until, other, deed, undoneBy);
    }

    PastEntry with(PastDeed changed) {
        return new PastEntry(key, from, until, other, changed, undoneBy);
    }

    PastEntry with(PastDeed changed, long lastTime) {
        return new PastEntry(key, from, Math.max(until, lastTime), other, changed, undoneBy);
    }

    PastEntry undoneBy(Optional<UUID> record) {
        return new PastEntry(key, from, until, other, deed, record);
    }
}
