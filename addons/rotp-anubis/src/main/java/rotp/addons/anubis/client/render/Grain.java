package rotp.addons.anubis.client.render;

import java.util.List;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.AnubisAddon;

/** Something small that flies off a blade, falls, and stays where it meets something. In water it sinks slowly. */
final class Grain extends Particle {
    private static final ResourceLocation WHITE = AnubisAddon.id("white");
    private static final float UNIT_BLOCKS = 1 / 16F;
    private static final float SIZE_BLOCKS = 0.02F;
    private static final float SEEN_AROUND_IT_BLOCKS = 0.3F;
    private static final double SINKS_BLOCKS_PER_TICK = 0.02;
    private static final double WATER_KEEPS = 0.7;

    // A spark is as long as its way, but for its first moments and its last.
    private static final float SPARK_SHARE_OF_WAY = 0.55F;
    private static final float SPARK_LONGEST_UNITS = 2.4F;
    private static final float SPARK_BORN_WIDE_UNITS = 0.26F;
    private static final float SPARK_DIES_WIDE_UNITS = 0.14F;

    /** What it looks like until so much of its life is over. @param ownLight 0 to 15 */
    private record Glow(float untilShare, int rgb, int ownLight) {}

    private static final List<Glow> GLOWS = List.of(new Glow(0.20F, 0xFFF4CF, 15), new Glow(0.45F, 0xFFD36B, 13), new Glow(0.70F, 0xF2902F, 10),
            new Glow(0.90F, 0xB8451C, 5), new Glow(Float.POSITIVE_INFINITY, 0x5F1F14, 0));

    /** How much of its way it still makes in the next tick, and how much more it falls then. */
    private enum Flight {
        SPARK(0.84, 0.035),
        CHIP(0.95, 0.045);

        private final double keeps;
        private final double fallsBlocksPerTick;

        Flight(double keeps, double fallsBlocksPerTick) {
            this.keeps = keeps;
            this.fallsBlocksPerTick = fallsBlocksPerTick;
        }
    }

    private final Flight flight;
    private final Vec3 from;
    private final int rgb;
    private final float sizeBlocks;
    /** Of a chip: the way it lies in the air. */
    private final Vector3f lies = new Vector3f();

    private Grain(ClientLevel level, Flight flight, Vec3 from, Vec3 blocksPerTick, int lifeTicks, float sizeUnits, int rgb) {
        super(level, from.x, from.y, from.z);
        this.flight = flight;
        this.from = from;
        this.rgb = rgb;
        sizeBlocks = sizeUnits * UNIT_BLOCKS;
        lifetime = lifeTicks;
        setSize(SIZE_BLOCKS, SIZE_BLOCKS);
        setPos(from.x, from.y, from.z);
        setParticleSpeed(blocksPerTick.x, blocksPerTick.y, blocksPerTick.z);
        lies.set((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize();
        // It comes into the world with the next tick, and is on its way by then.
        tick();
    }

    static Grain spark(ClientLevel level, Vec3 from, Vec3 blocksPerTick, int lifeTicks) {
        return new Grain(level, Flight.SPARK, from, blocksPerTick, lifeTicks, 0, 0);
    }

    /** A bit of steel or rust. */
    static Grain chip(ClientLevel level, Vec3 from, Vec3 blocksPerTick, int lifeTicks, float sizeUnits, int rgb) {
        return new Grain(level, Flight.CHIP, from, blocksPerTick, lifeTicks, sizeUnits, rgb);
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        move(xd, yd, zd);
        if (level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER)) {
            xd *= WATER_KEEPS;
            yd = -SINKS_BLOCKS_PER_TICK;
            zd *= WATER_KEEPS;
        } else {
            xd *= flight.keeps;
            yd = yd * flight.keeps - flight.fallsBlocksPerTick;
            zd *= flight.keeps;
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        return getBoundingBox().inflate(SEEN_AROUND_IT_BLOCKS);
    }

    @Override
    public void render(VertexConsumer to, Camera camera, float partialTick) {
        Vec3 now = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y), Mth.lerp(partialTick, zo, z));
        Vector3f at = now.subtract(camera.getPosition()).toVector3f();
        int light = getLightColor(partialTick);
        if (flight == Flight.CHIP) {
            strip(to, at, lies, sizeBlocks, sizeBlocks, rgb, light);
            return;
        }
        float share = Mth.clamp((age - 1 + partialTick) / lifetime, 0, 1);
        Glow glow = GLOWS.stream().filter(one -> share < one.untilShare).findFirst().orElseThrow();
        Vector3f back = new Vector3f((float) (xo - x), (float) (yo - y), (float) (zo - z));
        float way = back.length();
        float length = (float) Math.min(Math.min(SPARK_SHARE_OF_WAY * way, SPARK_LONGEST_UNITS * UNIT_BLOCKS), now.distanceTo(from));
        strip(to, at, way < 1e-5F ? back.set(0, 1, 0) : back.div(way), length,
                Mth.lerp(share, SPARK_BORN_WIDE_UNITS, SPARK_DIES_WIDE_UNITS) * UNIT_BLOCKS, glow.rgb, Tones.atLeast(light, glow.ownLight));
    }

    /**
     * A strip that always turns its breadth to the eye, and is never shorter than it is broad.
     *
     * @param at its end, seen from the camera
     * @param along the way to its other end, one long
     */
    private static void strip(VertexConsumer to, Vector3f at, Vector3f along, float length, float wide, int rgb, int light) {
        Vector3f begins = new Vector3f(along).mul(Math.min(0, (length - wide) / 2)).add(at);
        Vector3f ends = new Vector3f(along).mul(Math.max(length, wide)).add(begins);
        Vector3f aside = new Vector3f(along).cross(new Vector3f(begins).add(ends));
        aside.mul(wide / 2 / Math.max(aside.length(), 1e-6F));
        TextureAtlasSprite white = Grains.picture(WHITE);
        float u = white.getU(0.5F);
        float v = white.getV(0.5F);
        int argb = Tones.argb(rgb, 1);
        corner(to, begins, aside, 1, u, v, argb, light);
        corner(to, begins, aside, -1, u, v, argb, light);
        corner(to, ends, aside, -1, u, v, argb, light);
        corner(to, ends, aside, 1, u, v, argb, light);
    }

    private static void corner(VertexConsumer to, Vector3f at, Vector3f aside, int side, float u, float v, int argb, int light) {
        to.addVertex(at.x + side * aside.x, at.y + side * aside.y, at.z + side * aside.z).setUv(u, v).setColor(argb).setLight(light);
    }
}
