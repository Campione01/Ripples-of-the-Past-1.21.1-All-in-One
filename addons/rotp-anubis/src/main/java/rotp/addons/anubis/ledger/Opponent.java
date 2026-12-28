package rotp.addons.anubis.ledger;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Whom the sword remembers. A player, whoever bears a Stand and whoever has a name is one opponent each; all other
 * beings of a kind are one together, or three zombies would push out everything it learnt from a rival.
 *
 * @param being set for an opponent of its own
 */
public record Opponent(Optional<UUID> being, ResourceLocation kind) {
    public static final Codec<Opponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.optionalFieldOf("being").forGetter(Opponent::being),
            ResourceLocation.CODEC.fieldOf("kind").forGetter(Opponent::kind)
    ).apply(instance, Opponent::new));
    public static final StreamCodec<ByteBuf, Opponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Opponent::being,
            ResourceLocation.STREAM_CODEC, Opponent::kind,
            Opponent::new);

    public static Opponent of(LivingEntity being) {
        StandPower power = StandPower.get(being);
        boolean single = being instanceof Player || being.hasCustomName() || power != null && power.hasPower();
        return new Opponent(single ? Optional.of(being.getUUID()) : Optional.empty(),
                BuiltInRegistries.ENTITY_TYPE.getKey(being.getType()));
    }
}
