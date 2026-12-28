package rotp.addons.twoh.overwrite.past;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Where somebody stands, or something lies, and which way they look. */
record PastSpot(ResourceKey<Level> dimension, Vec3 place, float yaw, float pitch) {
    static final Codec<PastSpot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(PastSpot::dimension),
            Vec3.CODEC.fieldOf("place").forGetter(PastSpot::place),
            Codec.FLOAT.optionalFieldOf("yaw", 0F).forGetter(PastSpot::yaw),
            Codec.FLOAT.optionalFieldOf("pitch", 0F).forGetter(PastSpot::pitch)
    ).apply(instance, PastSpot::new));

    static PastSpot of(Entity being) {
        return new PastSpot(being.level().dimension(), being.position(), being.getYRot(), being.getXRot());
    }

    boolean isNear(Entity being, double blocks) {
        return being.level().dimension().equals(dimension) && being.position().closerThan(place, blocks);
    }

    /** Null while this place is not loaded, or when nobody ever comes there again. */
    @Nullable
    ServerLevel level(MinecraftServer server) {
        ServerLevel level = PastScene.world(server, dimension, place);
        return level != null && PastBodies.isReady(level, BlockPos.containing(place)) ? level : null;
    }
}
