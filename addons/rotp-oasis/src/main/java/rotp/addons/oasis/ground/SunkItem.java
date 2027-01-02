package rotp.addons.oasis.ground;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;

/**
 * What soft ground is to a thing that lies on it. Saved with it, and known to every client that sees the thing.
 *
 * @param place where it lay, on top of the ground
 * @param restY how low it is taken
 * @param goesDown whether the ground takes it down; else it is on its way up
 */
public record SunkItem(Vec3 place, double restY, boolean goesDown) {
    public static final Codec<SunkItem> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Vec3.CODEC.fieldOf("place").forGetter(SunkItem::place),
            Codec.DOUBLE.fieldOf("rest_y").forGetter(SunkItem::restY),
            Codec.BOOL.fieldOf("goes_down").forGetter(SunkItem::goesDown)).apply(instance, SunkItem::new));
    public static final StreamCodec<FriendlyByteBuf, SunkItem> STREAM_CODEC = StreamCodec.of((buffer, sunk) -> {
        buffer.writeVec3(sunk.place);
        buffer.writeDouble(sunk.restY);
        buffer.writeBoolean(sunk.goesDown);
    }, buffer -> new SunkItem(buffer.readVec3(), buffer.readDouble(), buffer.readBoolean()));

    /** On both sides; null for a thing no soft ground has. */
    @Nullable
    public static SunkItem find(ItemEntity item) {
        return item.hasData(OasisAddon.SUNK_ITEM) ? item.getData(OasisAddon.SUNK_ITEM) : null;
    }

    /** The height of the ground it lay on. */
    public double surfaceY() {
        return place.y;
    }

    SunkItem going(boolean down) {
        return new SunkItem(place, restY, down);
    }
}
