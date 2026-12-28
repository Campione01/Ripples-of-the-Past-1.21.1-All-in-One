package rotp.addons.anubis.ledger;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Mth;
import rotp.addons.anubis.grip.Grip;

/**
 * How far one player has come with the spirit. Kept while others hold it, so that nobody has to begin again; that it obeys one
 * of them means nothing for the next.
 *
 * @param cut it has stuck in its scabbard for them and cut their hand; it does so only once
 * @param drawn they have had it out: from then on they know what lives in the blade
 * @param tamed it obeys them for good
 * @param erosion the hold it had on them when that was last written down, 0 to {@link Grip#MAX_EROSION}
 * @param erosionAtGameTick the overworld's game time then: while it sleeps, its hold fades
 * @param trialPoints how much of the trial is done; what a trial asks for is the taming's business
 * @param rivalResisted the one refusal a rival gets is behind them
 */
public record HolderRecord(boolean cut, boolean drawn, boolean tamed, float erosion, long erosionAtGameTick, int trialPoints,
        boolean rivalResisted) {
    /** Somebody it has never met. */
    public static final HolderRecord STRANGER = new HolderRecord(false, false, false, 0, 0, 0, false);
    public static final Codec<HolderRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("cut", false).forGetter(HolderRecord::cut),
            Codec.BOOL.optionalFieldOf("drawn", false).forGetter(HolderRecord::drawn),
            Codec.BOOL.optionalFieldOf("tamed", false).forGetter(HolderRecord::tamed),
            Codec.FLOAT.optionalFieldOf("erosion", 0F).forGetter(HolderRecord::erosion),
            Codec.LONG.optionalFieldOf("erosion_at", 0L).forGetter(HolderRecord::erosionAtGameTick),
            Codec.INT.optionalFieldOf("trial", 0).forGetter(HolderRecord::trialPoints),
            Codec.BOOL.optionalFieldOf("rival_resisted", false).forGetter(HolderRecord::rivalResisted)
    ).apply(instance, HolderRecord::new));

    public HolderRecord {
        erosion = Mth.clamp(erosion, 0, Grip.MAX_EROSION);
        trialPoints = Math.max(0, trialPoints);
    }

    public HolderRecord withCut() {
        return new HolderRecord(true, drawn, tamed, erosion, erosionAtGameTick, trialPoints, rivalResisted);
    }

    public HolderRecord withDrawn() {
        return new HolderRecord(cut, true, tamed, erosion, erosionAtGameTick, trialPoints, rivalResisted);
    }

    public HolderRecord withTamed(boolean now) {
        return new HolderRecord(cut, drawn, now, erosion, erosionAtGameTick, trialPoints, rivalResisted);
    }

    public HolderRecord withErosion(float points, long atGameTick) {
        return new HolderRecord(cut, drawn, tamed, points, atGameTick, trialPoints, rivalResisted);
    }

    public HolderRecord withTrialPoints(int now) {
        return new HolderRecord(cut, drawn, tamed, erosion, erosionAtGameTick, now, rivalResisted);
    }

    public HolderRecord withRivalResisted() {
        return new HolderRecord(cut, drawn, tamed, erosion, erosionAtGameTick, trialPoints, true);
    }
}
