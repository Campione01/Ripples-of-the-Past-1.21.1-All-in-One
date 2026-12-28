package rotp.addons.anubis.grip;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.api.WillPhase;

/**
 * What everybody who sees a holder may know of the {@link Grip} on them. There on both sides exactly while a grip lives;
 * whoever begins to see the holder gets it with them.
 *
 * @param erosionPercent rounded down, 0 to 100
 * @param momentum 0 to {@link Grip#MAX_MOMENTUM}
 * @param lentTo the hand of the holder's Stand that has the blade; empty while they hold it themself
 * @param wantedId the entity id of whom the sword is after now, {@link #NOBODY} for nobody; they need not be anywhere near
 * whoever sees the holder
 * @param isAfterSomebody whether its mind is on somebody, be it whom it wants or whom a holder fights whom it obeys
 * @param coats what other powers have laid on the blade
 * @param infusedUntil level game time when the infusion ends, zero while inactive
 */
public record GripView(WillPhase phase, int erosionPercent, int momentum, Optional<InteractionHand> lentTo, int wantedId,
        boolean isAfterSomebody, List<BladeCoat> coats, long infusedUntil) {
    /** No entity has this id. */
    public static final int NOBODY = 0;
    private static final StreamCodec<ByteBuf, InteractionHand> HAND_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(InteractionHand::ordinal, InteractionHand.values(), ByIdMap.OutOfBoundsStrategy.ZERO),
            InteractionHand::ordinal);
    private record Coating(List<BladeCoat> coats, long until) {}
    private static final StreamCodec<ByteBuf, Coating> COATING = StreamCodec.composite(
            BladeCoat.STREAM_CODEC.apply(ByteBufCodecs.list()), Coating::coats,
            ByteBufCodecs.VAR_LONG, Coating::until, Coating::new);

    public static final StreamCodec<ByteBuf, GripView> STREAM_CODEC = NeoForgeStreamCodecs.composite(
            WillPhase.STREAM_CODEC, GripView::phase,
            ByteBufCodecs.VAR_INT, GripView::erosionPercent,
            ByteBufCodecs.VAR_INT, GripView::momentum,
            ByteBufCodecs.optional(HAND_CODEC), GripView::lentTo,
            ByteBufCodecs.VAR_INT, GripView::wantedId,
            ByteBufCodecs.BOOL, GripView::isAfterSomebody,
            COATING, view -> new Coating(view.coats(), view.infusedUntil()),
            (phase, erosion, momentum, loan, target, pursuing, coat) ->
                    new GripView(phase, erosion, momentum, loan, target, pursuing, coat.coats(), coat.until()));

    static GripView of(Wielder wielder) {
        Grip grip = wielder.grip();
        Grip.Loan loan = grip.loan();
        LivingEntity wanted = AnubisServices.will().target(wielder);
        return new GripView(grip.phase(), Mth.floor(grip.erosion() * 100 / Grip.MAX_EROSION), grip.momentum(),
                Optional.ofNullable(loan == null ? null : loan.standHand()), wanted == null ? NOBODY : wanted.getId(),
                AnubisServices.will().isAfterSomebody(wielder), BladeBonds.coats(wielder), grip.infusedUntil);
    }

    /** The view of the grip on this being, or null when no sword has a hold on them. Both sides. */
    @Nullable
    public static GripView of(LivingEntity holder) {
        return holder.getExistingDataOrNull(GripAttachments.VIEW.get());
    }
}
