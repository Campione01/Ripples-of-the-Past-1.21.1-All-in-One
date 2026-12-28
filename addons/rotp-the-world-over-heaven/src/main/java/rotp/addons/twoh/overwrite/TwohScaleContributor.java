package rotp.addons.twoh.overwrite;

import java.util.List;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.attachment.AttachmentType;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.core.api.stand.StandScaleContributor;
import rotp.core.api.stand.StandUserSize;

/** Only the size operations and their ownership travel to trackers. The ledger stays on the server. */
public final class TwohScaleContributor implements StandScaleContributor {
    record Write(ResourceLocation operation, boolean self, long expiresGameTime) {
        static final StreamCodec<ByteBuf, Write> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Write::operation,
                ByteBufCodecs.BOOL, Write::self,
                ByteBufCodecs.VAR_LONG, Write::expiresGameTime,
                Write::new);
    }

    // Pehkui and the native scale attribute hold a record each until those of an older save are united.
    static final StreamCodec<ByteBuf, List<Write>> WRITES_CODEC = Write.CODEC.apply(ByteBufCodecs.list(2));

    static AttachmentType<List<Write>> attachment() {
        return AttachmentType.<List<Write>>builder(() -> List.of()).sync(WRITES_CODEC).build();
    }

    static void sync(LivingEntity target, List<StateRecord> records) {
        var previous = target.getExistingDataOrNull(OverwriteStates.SCALE_WRITES);
        if (records.isEmpty() && previous == null) return;
        var writes = records.stream()
                .filter(record -> BodyScaleOverwrite.is(record) || BodyScaleOverwrite.isNativeScale(record))
                .map(record -> new Write(record.operation(), record.author().equals(target.getUUID()),
                        record.expiresGameTime()))
                .toList();
        if (writes.isEmpty()) {
            if (previous != null) target.removeData(OverwriteStates.SCALE_WRITES);
        } else if (!writes.equals(previous)) {
            target.setData(OverwriteStates.SCALE_WRITES, writes);
        }
    }

    @Override
    public void contribute(LivingEntity user, StandUserSize.Builder context) {
        var writes = user.getExistingDataOrNull(OverwriteStates.SCALE_WRITES);
        if (writes == null) return;
        for (var write : writes) {
            if (write.expiresGameTime() != 0) {
                long now = user.level() instanceof ServerLevel level
                        ? OverwriteStates.gameTime(level) : user.level().getGameTime();
                if (now >= write.expiresGameTime()) continue;
            }
            context.lockScaleRecovery(write.operation());
            if (write.self()) {
                float factor = BodyScaleOverwrite.effectiveFactor(user, write.operation());
                if (factor > 0 && factor < 1) context.exemptAllShrink(factor);
            }
        }
    }
}
