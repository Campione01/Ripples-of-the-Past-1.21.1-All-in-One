package rotp.addons.anubis.client.render;

import java.util.Map;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.BladeCoat;
import rotp.core.client.ClientTimeStopHandler;

/** What now and then comes off a blade with a coat: particles of the game or of that power, never before one's own eyes. */
final class CoatBits {
    private static final double SEEN_WITHIN_BLOCKS = 32;

    /** @param oneInTicks how often there is one */
    private record Bit(ResourceLocation particle, int oneInTicks) {}

    private static final Map<BladeCoat.Kind, Bit> BITS = Map.of(
            BladeCoat.Kind.FROST, new Bit(ResourceLocation.fromNamespaceAndPath("rotp_zwa", "ice_shard"), 12),
            BladeCoat.Kind.HEAT, new Bit(ResourceLocation.withDefaultNamespace("smoke"), 9),
            // The spores of the effect "dinosaur virus" hang in the air for a minute; the same ones that fall are soon gone.
            BladeCoat.Kind.VIRUS, new Bit(ResourceLocation.withDefaultNamespace("falling_spore_blossom"), 20));

    private CoatBits() {}

    /**
     * To be asked once a tick.
     *
     * @param wholeUntil how far up from its root the steel is whole now, 1 for all of it
     * @param pose from the space of the model to the world as seen from the camera
     */
    static void comeOff(LivingEntity body, BladeCoat.Kind kind, CoatGrid grid, float wholeUntil, PoseStack.Pose pose) {
        Bit bit = BITS.get(kind);
        RandomSource random = body.getRandom();
        if (bit == null || random.nextInt(bit.oneInTicks) != 0 || body.isInvisible() || ClientTimeStopHandler.isTimeStoppedStatic()) {
            return;
        }
        float row = grid.rows * (0.25F + 0.75F * random.nextFloat());
        Vector3f onBlade = grid.place(row, random.nextFloat() * grid.width(row), 0);
        Vector3f fromEye = pose.pose().transformPosition(new Vector3f(onBlade));
        if (!grid.isThere(onBlade, wholeUntil) || fromEye.lengthSquared() > SEEN_WITHIN_BLOCKS * SEEN_WITHIN_BLOCKS) {
            return;
        }
        Vec3 at = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(fromEye.x, fromEye.y, fromEye.z);
        // The power's own module is there, or there would be no such coat; what is no plain particle is left out.
        BuiltInRegistries.PARTICLE_TYPE.getOptional(bit.particle).filter(ParticleOptions.class::isInstance).map(ParticleOptions.class::cast)
                .ifPresent(particle -> body.level().addParticle(particle, at.x, at.y, at.z, 0, 0, 0));
    }
}
