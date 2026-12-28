package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import rotp.addons.twoh.overwrite.ExternalLedger;

/**
 * Somebody wrote this part of the past anew.
 *
 * @param subject the entry it stands on, see {@link PastSubject}
 * @param record its row in the ledger, which can undo it
 * @param now what is said to have happened instead
 * @param was what the game showed before, for the things the log has no entry of
 * @param moved the health it gave and took, which a later rewrite of the same line takes back first
 * @param settled whether it stands without its row in the ledger, which ended with the life or the shape that the being had then
 */
public record PastRewrite(PastSubject subject, UUID record, UUID author, long gameTime, PastFact now, Optional<PastFact> was,
        List<PastBack.Health> moved, boolean settled) {
    static final Codec<PastRewrite> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            PastSubject.CODEC.fieldOf("subject").forGetter(PastRewrite::subject),
            UUIDUtil.CODEC.fieldOf("record").forGetter(PastRewrite::record),
            UUIDUtil.CODEC.fieldOf("author").forGetter(PastRewrite::author),
            Codec.LONG.fieldOf("game_time").forGetter(PastRewrite::gameTime),
            PastFact.CODEC.fieldOf("now").forGetter(PastRewrite::now),
            PastFact.CODEC.optionalFieldOf("was").forGetter(PastRewrite::was),
            PastBack.Health.CODEC.codec().listOf().optionalFieldOf("moved", List.of()).forGetter(PastRewrite::moved),
            Codec.BOOL.optionalFieldOf("settled", false).forGetter(PastRewrite::settled)
    ).apply(instance, PastRewrite::new));

    PastRewrite settle() {
        return settled ? this : new PastRewrite(subject, record, author, gameTime, now, was, moved, true);
    }

    /** The same after the game has made another body of one whose health it moved. */
    PastRewrite turned(UUID former, UUID body) {
        return new PastRewrite(subject, record, author, gameTime, now, was, moved.stream().map(piece -> piece.being().equals(former)
                ? new PastBack.Health(body, piece.health(), piece.golden()) : piece).toList(), settled);
    }

    /** Not when it was undone or ended while the being was somewhere else. */
    boolean stands(MinecraftServer server) {
        return settled || ExternalLedger.contains(server, record);
    }

    /** Whether it says whose the being is, or that it is nobody's. */
    boolean decidesMaster() {
        PastOption option = PastOption.of(now.form());
        return option != null && option.decidesMaster();
    }
}
