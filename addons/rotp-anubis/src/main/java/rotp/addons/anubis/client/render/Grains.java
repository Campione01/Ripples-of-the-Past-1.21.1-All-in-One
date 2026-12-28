package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.client.fx.Moods;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * What flies off a blade when it meets another, when it breaks and when it is rusty, and off the ground at the feet of whoever has it.
 * As few as the player wants to see. Render thread only.
 */
public final class Grains {
    private static final float UNIT_BLOCKS = 1 / 16F;
    private static final float SEEN_WITHIN_BLOCKS = 32;
    /** Where the game keeps the pictures of all particles. */
    private static final ResourceLocation PICTURES = ResourceLocation.withDefaultNamespace("textures/atlas/particles.png");

    private static final int SPARKS = 10;
    private static final int SPARKS_OF_A_STAND = 18;
    private static final int SPARKS_OF_A_GLANCE = 4;
    /** Of ten sparks. */
    private static final int FAST_ONES = 3;
    private static final float SPARKS_WITHIN_COSINE = Mth.cos(50 * Mth.DEG_TO_RAD);
    private static final float SPARKS_SCATTER = 0.95F;
    /** Blades meet with their middle: nearer to the guard or the point than these places of its line they do not. */
    private static final int MEETS_FROM_PLACE = 2;
    private static final int MEETS_TO_PLACE = 6;
    private static final double STRIKER_WITHIN_BLOCKS = 5;

    private static final int SPLINTERS = 11;
    private static final int[] STEEL = {0xE9EDF4, 0xB9C2D0, 0xB9C2D0, 0x6C7488};
    private static final int[] RUST = {0xA1744F, 0x82553C, 0x624031};
    private static final float SMALL_SPLINTER_UNITS = 0.23F;
    private static final float SPLINTER_UNITS = 0.45F;
    /** Against how fast bits of the ground fly aside. */
    private static final double GROUND_FLIES_UP = 1.5;
    private static final double GROUND_FLIES_WITH_BODY = 2;

    private Grains() {}

    /**
     * Its edge meets a blow.
     *
     * @param at where, as the server has it: before the chest of this body, on the side from which the blow comes
     * @param glances whether the blow is only weakened
     */
    public static void sparks(LivingEntity body, Vec3 at, boolean glances) {
        ClientLevel level = levelNear(at);
        if (level == null) {
            return;
        }
        BladePlace blade = BladePlace.of(body);
        Vec3 meets = blade == null ? at : nearestOnEdge(blade, at);
        Vector3f along = blade == null ? new Vector3f(0, 1, 0) : blade.toPoint();
        Vec3 toStriker = at.subtract(body.position()).multiply(1, 0, 1);
        Vector3f striker = (toStriker.lengthSqr() < 1e-4 ? body.getLookAngle().multiply(1, 0, 1) : toStriker).normalize().toVector3f();
        Vector3f main = new Vector3f(along).add(striker).mul(0.55F).add(0, 0.35F, 0).normalize();
        RandomSource random = level.random;
        int count = few(glances ? SPARKS_OF_A_GLANCE : isStruckByStand(body, at) ? SPARKS_OF_A_STAND : SPARKS);
        for (int i = 0; i < count; i++) {
            boolean fast = !glances && i * FAST_ONES % 10 < FAST_ONES;
            float speed = fast ? Mth.randomBetween(random, 0.26F, 0.42F) : Mth.randomBetween(random, 0.05F, 0.20F);
            int life = fast ? Mth.nextInt(random, 5, 7) : Mth.nextInt(random, 6, 11);
            Vec3 from = meets.add(new Vec3(along).scale(Mth.randomBetween(random, -1, 1) * UNIT_BLOCKS));
            add(Grain.spark(level, from, new Vec3(around(main, random)).scale(speed), life));
        }
    }

    /** Its blade snaps in the hand of this body. */
    public static void splinters(LivingEntity body) {
        BladePlace blade = BladePlace.of(body);
        if (blade == null) {
            return;
        }
        Vec3 from = blade.inWorld(blade.part() == SwordPart.WHOLE ? blade.shape().middle(SwordForm.BREAKS_AT_SHARE) : blade.shape().point());
        ClientLevel level = levelNear(from);
        if (level == null) {
            return;
        }
        RandomSource random = level.random;
        Vec3 ahead = body.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 aside = new Vec3(ahead.z, 0, -ahead.x);
        int count = few(SPLINTERS);
        for (int i = 0; i < count; i++) {
            // Whoever has caught the blade stands before them.
            Vec3 way = aside.scale(Mth.randomBetween(random, -1, 1)).add(0, Mth.randomBetween(random, 0.2F, 1.3F), 0)
                    .add(ahead.scale(Mth.randomBetween(random, -1.2F, 0.4F))).normalize().scale(Mth.randomBetween(random, 0.08F, 0.22F));
            add(Grain.chip(level, from, way, Mth.nextInt(random, 12, 18), random.nextInt(3) == 0 ? SMALL_SPLINTER_UNITS : SPLINTER_UNITS,
                    STEEL[random.nextInt(STEEL.length)]));
        }
    }

    /** Rust falls off the blade in the hand of this body, somewhere along it. */
    public static void flakes(LivingEntity body, int count) {
        BladePlace blade = count == 0 ? null : BladePlace.of(body);
        for (int i = 0; blade != null && i < count; i++) {
            RandomSource random = body.getRandom();
            flake(blade.inWorld(blade.shape().middle(random.nextFloat())), random);
        }
    }

    static void flake(Vec3 from, RandomSource random) {
        ClientLevel level = levelNear(from);
        if (level != null) {
            Vec3 way = new Vec3(Mth.randomBetween(random, -0.05F, 0.05F), Mth.randomBetween(random, 0, 0.05F), Mth.randomBetween(random, -0.05F, 0.05F));
            add(Grain.chip(level, from, way, Mth.nextInt(random, 10, 14), SPLINTER_UNITS, RUST[random.nextInt(RUST.length)]));
        }
    }

    /**
     * Bits of the ground fly up at the feet of this body; none when it stands on nothing.
     *
     * @param way which way they fly, one long, or zero for any
     */
    public static void ground(LivingEntity body, int count, Vec3 way) {
        BlockPos below = body.getOnPos();
        BlockState ground = body.level().getBlockState(below);
        if (ground.getRenderShape() == RenderShape.INVISIBLE) {
            return;
        }
        BlockParticleOption bit = new BlockParticleOption(ParticleTypes.BLOCK, ground).setPos(below);
        for (int i = 0; i < count; i++) {
            // The game itself leaves some of them out for whoever wants fewer.
            body.level().addParticle(bit, body.getRandomX(0.5), body.getY() + 0.1, body.getRandomZ(0.5),
                    way.x * GROUND_FLIES_WITH_BODY, GROUND_FLIES_UP, way.z * GROUND_FLIES_WITH_BODY);
        }
    }

    /** A little smoke from where the blade of this body ends now. */
    public static void smoke(LivingEntity body) {
        BladePlace blade = BladePlace.of(body);
        Vec3 from = blade == null || blade.part() != SwordPart.HILT ? null : blade.inWorld(blade.shape().point());
        ClientLevel level = from == null ? null : levelNear(from);
        if (level != null) {
            add(new Puff(level, from));
        }
    }

    // -- For everything that flies ----------------------------------------------------------------------------------------------------

    /** Null when nobody would see anything so small there. */
    @Nullable
    static ClientLevel levelNear(Vec3 at) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.gameRenderer.getMainCamera().getPosition().closerThan(at, SEEN_WITHIN_BLOCKS) ? mc.level : null;
    }

    /** At least one. */
    static int few(int count) {
        ParticleStatus wanted = Minecraft.getInstance().options.particles().get();
        return switch (wanted) {
            case ALL -> count;
            case DECREASED -> Mth.ceil(count * 0.6F);
            case MINIMAL -> Mth.ceil(count * 0.3F);
        };
    }

    static void add(Particle particle) {
        Minecraft.getInstance().particleEngine.add(particle);
    }

    /** @param id of a picture in {@code textures/particle} */
    static TextureAtlasSprite picture(ResourceLocation id) {
        return ((TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(PICTURES)).getSprite(id);
    }

    private static Vec3 nearestOnEdge(BladePlace blade, Vec3 at) {
        Vec3 nearest = null;
        for (int i = MEETS_FROM_PLACE; i <= MEETS_TO_PLACE; i++) {
            Vec3 place = blade.inWorld(blade.shape().cuttingLine().get(i));
            nearest = nearest == null || place.distanceToSqr(at) < nearest.distanceToSqr(at) ? place : nearest;
        }
        return nearest;
    }

    /** The server does not say who has struck; but a Stand that strikes this body stands before it. */
    public static boolean isStruckByStand(LivingEntity body, Vec3 at) {
        LivingEntity holder = Moods.holderOf(body);
        return !body.level().getEntitiesOfClass(StandEntity.class, AABB.ofSize(at, STRIKER_WITHIN_BLOCKS, STRIKER_WITHIN_BLOCKS, STRIKER_WITHIN_BLOCKS),
                stand -> stand.getUser() != holder && LivingComponentAction.getCurEntityAction(stand) != null).isEmpty();
    }

    /** Any way that is not too far from this one. */
    private static Vector3f around(Vector3f main, RandomSource random) {
        while (true) {
            Vector3f way = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize()
                    .mul(SPARKS_SCATTER).add(main).normalize();
            if (way.dot(main) > SPARKS_WITHIN_COSINE) {
                return way;
            }
        }
    }
}
