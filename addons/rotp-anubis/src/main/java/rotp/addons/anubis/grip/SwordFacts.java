package rotp.addons.anubis.grip;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import rotp.addons.anubis.ledger.AttackBook;
import rotp.addons.anubis.ledger.SpiritRecord;

/**
 * What somebody who has drawn it may know of the spirit, for the tooltip of its sword and the HUD. Goes to them alone: whom it
 * has fought and how to beat it is nobody else's business.
 *
 * @param tamed whether it obeys this holder for good
 * @param growth 0 to {@link SpiritRecord#MAX_GROWTH}
 */
public record SwordFacts(UUID token, boolean tamed, int growth, AttackBook attacks) {
    public static final StreamCodec<RegistryFriendlyByteBuf, SwordFacts> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, SwordFacts::token,
            ByteBufCodecs.BOOL, SwordFacts::tamed,
            ByteBufCodecs.VAR_INT, SwordFacts::growth,
            AttackBook.STREAM_CODEC, SwordFacts::attacks,
            SwordFacts::new);

    static SwordFacts of(SpiritRecord record, UUID holder) {
        return new SwordFacts(record.token(), record.holder(holder).tamed(), record.growth(), record.attacks());
    }
}
