package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;

/**
 * What one blast did, for the entry that can take it back.
 *
 * @param whole false when it broke more blocks than are kept
 * @param burst the body of the one that blew itself up
 */
public record PastCrater(PastCells cells, boolean whole, List<Victim> victims, Optional<PastBody> burst) {
    static final String FIELD = "crater";
    static final Codec<PastCrater> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            PastCells.CODEC.fieldOf("cells").forGetter(PastCrater::cells),
            Codec.BOOL.optionalFieldOf("whole", true).forGetter(PastCrater::whole),
            Victim.CODEC.listOf().optionalFieldOf("victims", List.of()).forGetter(PastCrater::victims),
            PastBody.CODEC.optionalFieldOf("burst").forGetter(PastCrater::burst)
    ).apply(instance, PastCrater::new));

    public PastCrater {
        victims = List.copyOf(victims);
    }

    /** Health and golden hearts, in points. */
    public record Victim(UUID id, float health, float golden) {
        private static final Codec<Victim> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Victim::id),
                Codec.FLOAT.fieldOf("health").forGetter(Victim::health),
                Codec.FLOAT.optionalFieldOf("golden", 0F).forGetter(Victim::golden)
        ).apply(instance, Victim::new));
    }
}
