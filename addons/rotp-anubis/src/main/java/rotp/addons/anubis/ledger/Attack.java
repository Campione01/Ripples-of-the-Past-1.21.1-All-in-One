package rotp.addons.anubis.ledger;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;

/**
 * An attack as the sword tells it from others. Two attacks are the same when all three parts are.
 *
 * @param what see {@link Kind}
 * @param with see {@link Kind}; empty for a move
 */
public record Attack(Kind kind, ResourceLocation what, Optional<ResourceLocation> with) {
    public enum Kind implements StringRepresentable {
        /** A Stand's or another power's move: what = the ability's id. */
        MOVE("move"),
        /** what = the projectile's kind, with = the damage type. */
        SHOT("shot"),
        /** what = the damage type, with = the weapon, if there is one. */
        BLOW("blow"),
        /** what = the damage type, with = the kind of thing that blew up, if there is one. */
        BLAST("blast");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        public static final StreamCodec<ByteBuf, Kind> STREAM_CODEC = ByteBufCodecs.idMapper(
                ByIdMap.continuous(Kind::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal);

        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final Codec<Attack> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Kind.CODEC.fieldOf("kind").forGetter(Attack::kind),
            ResourceLocation.CODEC.fieldOf("what").forGetter(Attack::what),
            ResourceLocation.CODEC.optionalFieldOf("with").forGetter(Attack::with)
    ).apply(instance, Attack::new));
    public static final StreamCodec<ByteBuf, Attack> STREAM_CODEC = StreamCodec.composite(
            Kind.STREAM_CODEC, Attack::kind,
            ResourceLocation.STREAM_CODEC, Attack::what,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Attack::with,
            Attack::new);

    public static Attack move(ResourceLocation ability) {
        return new Attack(Kind.MOVE, ability, Optional.empty());
    }
}
