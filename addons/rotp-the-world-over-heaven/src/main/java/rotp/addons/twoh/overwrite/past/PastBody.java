package rotp.addons.twoh.overwrite.past;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.core.api.creature.CreatureBonds;

/**
 * A body that is no more, as it was last, and where it stood. It is without its things: they lie where it fell, or the
 * one that it turned into has them.
 *
 * @param owner whom it belonged to, in whatever way
 */
public record PastBody(ResourceLocation type, UUID id, PastImage image, float maxHealth, int kindBits, Optional<UUID> owner,
        ResourceKey<Level> dimension, Vec3 place) {
    static final String FIELD = "body";
    static final Codec<PastBody> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("type").forGetter(PastBody::type),
            UUIDUtil.CODEC.fieldOf("id").forGetter(PastBody::id),
            PastImage.CODEC.fieldOf("tag").forGetter(PastBody::image),
            Codec.FLOAT.fieldOf("max_health").forGetter(PastBody::maxHealth),
            Codec.INT.optionalFieldOf("kind_bits", 0).forGetter(PastBody::kindBits),
            UUIDUtil.CODEC.optionalFieldOf("owner").forGetter(PastBody::owner),
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(PastBody::dimension),
            Vec3.CODEC.fieldOf("place").forGetter(PastBody::place)
    ).apply(instance, PastBody::new));

    /** Empty for a player, who comes back in their own way, and for a body too large to keep. */
    static Optional<PastBody> of(LivingEntity being) {
        if (being instanceof Player) return Optional.empty();
        PastImage image = PastImage.of(being);
        int most = PastRules.current().log().bodyMaxBytes();
        // What it carried counts only until the image is made ready.
        if (image.bytes() > most) image.tag();
        return image.bytes() > most ? Optional.empty() : Optional.of(new PastBody(PastShape.typeOf(being), being.getUUID(), image,
                being.getMaxHealth(), ReviveSnapshot.kindBitsOf(being), Optional.ofNullable(CreatureBonds.ownerOf(being)),
                being.level().dimension(), being.position()));
    }

    /** Nobody changes it. */
    CompoundTag tag() {
        return image.tag();
    }

    int bytes() {
        return image.bytes();
    }
}
