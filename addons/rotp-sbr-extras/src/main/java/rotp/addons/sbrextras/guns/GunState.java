package rotp.addons.sbrextras.guns;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * Timing belongs to one stack. Ammunition belongs to the core component. A reload belongs to the player who started it
 * (empty in states saved before the reloader was recorded).
 */
public record GunState(long aimEndTick, long lastShotTick, long cooldownEndTick,
                       long reloadStartTick, int reloadTicks, Optional<UUID> reloader) {
    static final GunState EMPTY = new GunState(-1, -1, 0, -1, 0, Optional.empty());
    static final Codec<GunState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("aimEndTick").forGetter(GunState::aimEndTick),
            Codec.LONG.fieldOf("lastShotTick").forGetter(GunState::lastShotTick),
            Codec.LONG.fieldOf("cooldownEndTick").forGetter(GunState::cooldownEndTick),
            Codec.LONG.fieldOf("reloadStartTick").forGetter(GunState::reloadStartTick),
            Codec.INT.fieldOf("reloadTicks").forGetter(GunState::reloadTicks),
            UUIDUtil.CODEC.optionalFieldOf("reloader").forGetter(GunState::reloader)
    ).apply(i, GunState::new));
    static final StreamCodec<FriendlyByteBuf, GunState> STREAM = StreamCodec.ofMember(GunState::write,
            b -> new GunState(b.readLong(), b.readLong(), b.readLong(), b.readLong(), b.readVarInt(),
                    b.readOptional(UUIDUtil.STREAM_CODEC)));

    private void write(FriendlyByteBuf b) {
        b.writeLong(aimEndTick).writeLong(lastShotTick).writeLong(cooldownEndTick).writeLong(reloadStartTick);
        b.writeVarInt(reloadTicks);
        b.writeOptional(reloader, UUIDUtil.STREAM_CODEC);
    }

    public static GunState of(ItemStack stack) {
        return stack.getOrDefault(GunItems.GUN_STATE.get(), EMPTY);
    }

    public boolean reloading() {
        return reloadTicks > 0;
    }

    GunState shot(long now, int interval) {
        return new GunState(aimEndTick, now, now + interval, -1, 0, Optional.empty());
    }

    GunState lower(long end) {
        return new GunState(end, lastShotTick, cooldownEndTick, reloadStartTick, reloadTicks, reloader);
    }

    GunState reload(long start, int ticks) {
        return new GunState(-1, lastShotTick, cooldownEndTick, start, ticks, ticks > 0 ? reloader : Optional.empty());
    }

    GunState reload(long start, int ticks, UUID by) {
        return new GunState(-1, lastShotTick, cooldownEndTick, start, ticks, Optional.of(by));
    }
}
