package rotp.addons.twoh.client.canonfx.fog;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.fx.DarkFogFxOptions;

/**
 * The dark fog (CANON-FX.md 3.5): the Dark Energy's travelling field as three low layers of black fog on the ground, the
 * message's radius wide (it grows with the corpse), black square smoke rising in it, a few violet sparks, and the wiki's
 * purple energy spot on the floor at its centre. A field the server stops sending fades out over 10 ticks.
 */
@OnlyIn(Dist.CLIENT)
public final class DarkFog {
    public static final int CAP = 24;
    public static final ResourceLocation LAYERS = TheWorldOverHeavenAddon.id("textures/fx/canon/dark_fog.png");
    private static final double FOLLOW = 1.5;

    private static final class Field {
        final long key = nextKey++;
        Vec3 centre;
        float radius;
        double groundY;
        long born;
        long lastSeen;
        final long seed;

        Field(Vec3 centre, float radius, long now, long seed) {
            this.centre = centre;
            this.radius = radius;
            this.born = now;
            this.lastSeen = now;
            this.seed = seed;
        }
    }

    private static final List<Field> FIELDS = new ArrayList<>();
    private static long nextKey;

    /**
     * A field as the realistic version reads it: its key (the same for the field's whole life, never reused while the
     * client runs), centre, radius, ground height, first and last message, seed.
     */
    public record View(long key, Vec3 centre, float radius, double groundY, long born, long lastSeen, long seed) {}

    private DarkFog() {}

    /** The message's entry point (A4): one each tick while the field travels. */
    public static void field(ClientLevel level, double x, double y, double z, DarkFogFxOptions o) {
        long now = FxClock.ticks(level);
        Vec3 at = new Vec3(x, y, z);
        Field best = null;
        for (Field f : FIELDS) {
            if (now - f.lastSeen <= FogShapes.SILENT_TICKS && f.centre.distanceToSqr(at) < FOLLOW * FOLLOW
                    && (best == null || f.centre.distanceToSqr(at) < best.centre.distanceToSqr(at))) {
                best = f;
            }
        }
        if (best == null) {
            if (FIELDS.size() >= CAP) {
                FIELDS.remove(0);
            }
            best = new Field(at, o.radius(), now, (long) (x * 31) * 17 + (long) (z * 31) * 131 + now);
            FIELDS.add(best);
        }
        best.centre = at;
        best.radius = o.radius();
        best.lastSeen = now;
        best.groundY = ground(level, at);
    }

    /** The top of the first solid block at or under the centre, within 3 blocks; else half a block under it. */
    static double ground(ClientLevel level, Vec3 at) {
        BlockPos p = BlockPos.containing(at.x, at.y + 0.5, at.z);
        for (int i = 0; i < 4; i++) {
            BlockState state = level.getBlockState(p);
            VoxelShape shape = state.getCollisionShape(level, p);
            if (!shape.isEmpty()) {
                return p.getY() + shape.max(Direction.Axis.Y);
            }
            p = p.below();
        }
        return at.y - 0.5;
    }

    public static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        FIELDS.removeIf(f -> now - f.lastSeen > FogShapes.SILENT_TICKS + FogShapes.FADE_TICKS);
    }


    public static void render(FxDraw.Ctx ctx, float now) {
        if (FIELDS.isEmpty()) {
            return;
        }
        RenderType layersType = FxDraw.translucentType(LAYERS);
        VertexConsumer layers = ctx.buffers().getBuffer(layersType);
        for (Field f : FIELDS) {
            float k = FogShapes.fade(f.lastSeen, now);
            if (k > 0.0F) {
                layers(layers, ctx, f, now - f.born, k);
            }
        }
        VertexConsumer out = ctx.translucent();
        for (Field f : FIELDS) {
            float k = FogShapes.fade(f.lastSeen, now);
            if (k > 0.0F) {
                smoke(out, ctx, f, now - f.born, k);
                spot(out, ctx, f, now - f.born, k);
            }
        }
        VertexConsumer glow = ctx.additive();
        for (Field f : FIELDS) {
            float k = FogShapes.fade(f.lastSeen, now);
            if (k > 0.0F) {
                sparks(glow, ctx, f, now - f.born, k);
            }
        }
    }

    private static void layers(VertexConsumer out, FxDraw.Ctx ctx, Field f, float t, float k) {
        PoseStack.Pose pose = ctx.pose();
        int frame = FogShapes.outline(t);
        for (int li = 0; li < 3; li++) {
            float ang = t * FogShapes.LAYER_SPIN[li];
            float c = (float) Math.cos(ang) * f.radius;
            float s = (float) Math.sin(ang) * f.radius;
            float cx = ctx.rx(f.centre.x);
            float cy = ctx.ry(f.groundY + FogShapes.LAYER_HEIGHT[li]);
            float cz = ctx.rz(f.centre.z);
            float u0 = frame / 3.0F;
            float u1 = (frame + 1) / 3.0F;
            float v0 = li / 3.0F;
            float v1 = (li + 1) / 3.0F;
            int argb = FxDraw.argb(li < 2 ? FogShapes.DARK : FogShapes.VIOLET, k);
            // corners (-1,-1) (1,-1) (1,1) (-1,1) turned by ang, scaled by the radius; one winding: the queue type
            // does not cull, so it shows from above and below
            float ax = cx - c + s;
            float az = cz - s - c;
            float bx = cx + c + s;
            float bz = cz + s - c;
            float dx = cx + c - s;
            float dz = cz + s + c;
            float ex = cx - c - s;
            float ez = cz - s + c;
            FxDraw.vertex(out, pose, ax, cy, az, u0, v0, argb, 0, 1, 0);
            FxDraw.vertex(out, pose, ex, cy, ez, u0, v1, argb, 0, 1, 0);
            FxDraw.vertex(out, pose, dx, cy, dz, u1, v1, argb, 0, 1, 0);
            FxDraw.vertex(out, pose, bx, cy, bz, u1, v0, argb, 0, 1, 0);
        }
    }

    /** Puff i lives 16 ticks in each cycle at a place drawn for that cycle. */
    private static void smoke(VertexConsumer out, FxDraw.Ctx ctx, Field f, float t, float k) {
        for (int i = 0; i < FogShapes.PUFFS; i++) {
            float phase = t + i * 3.0F;
            long cycle = (long) Math.floor(phase / FogShapes.PUFF_LIFE);
            float age = phase - cycle * FogShapes.PUFF_LIFE;
            CanonRandom rng = new CanonRandom(f.seed * 1009 + i * 7919L + cycle);
            double a = rng.f() * 2 * Math.PI;
            double rr = Math.sqrt(rng.f()) * f.radius;
            int size = 2 + (int) (rng.f() * 5);
            double px = f.centre.x + Math.cos(a) * rr * (1.0 + (1.0 - k) * 0.5);
            double py = f.groundY + 0.2 + 0.6 * age / FogShapes.PUFF_LIFE;
            double pz = f.centre.z + Math.sin(a) * rr * (1.0 + (1.0 - k) * 0.5);
            float near = eyeFade(ctx, px, py, pz);
            if (near >= FogShapes.EYE_DROP) {
                float alpha = 0.8F * (1.0F - age / FogShapes.PUFF_LIFE) * k * near;
                FxDraw.squareAt(out, ctx, px, py, pz, size * FxDraw.PX * 0.5F, FxDraw.argb(FogShapes.DARK, alpha));
            }
        }
    }

    private static void sparks(VertexConsumer out, FxDraw.Ctx ctx, Field f, float t, float k) {
        for (int i = 0; i < FogShapes.SPARKS; i++) {
            float phase = t + i * 2.0F;
            long cycle = (long) Math.floor(phase / FogShapes.SPARK_LIFE);
            CanonRandom rng = new CanonRandom(f.seed * 7 + i * 104729L + cycle);
            double a = rng.f() * 2 * Math.PI;
            double rr = Math.sqrt(rng.f()) * f.radius * 0.9;
            int size = 1 + (int) (rng.f() * 2);
            double px = f.centre.x + Math.cos(a) * rr;
            double py = f.groundY + 0.15 + rng.f() * 0.9;
            double pz = f.centre.z + Math.sin(a) * rr;
            float near = eyeFade(ctx, px, py, pz);
            if (near >= FogShapes.EYE_DROP) {
                FxDraw.squareAt(out, ctx, px, py, pz, size * FxDraw.PX * 0.5F, FxDraw.premultiply(FogShapes.SPARK, k * near));
            }
        }
    }

    /** The eye's fade of a puff or spark at a world point (FogShapes.eyeFade of its distance to the camera). */
    static float eyeFade(FxDraw.Ctx ctx, double x, double y, double z) {
        double dx = ctx.rx(x);
        double dy = ctx.ry(y);
        double dz = ctx.rz(z);
        return FogShapes.eyeFade(Math.sqrt(dx * dx + dy * dy + dz * dz));
    }

    private static void spot(VertexConsumer out, FxDraw.Ctx ctx, Field f, float t, float k) {
        float pulse = FogShapes.spotPulse(t);
        double y = f.groundY + 0.015;
        FxDraw.groundAnnulus(out, ctx, f.centre.x, y, f.centre.z, 0.0F, FogShapes.SPOT_CORE_RADIUS,
                FxDraw.argb(FogShapes.SPOT_CORE, pulse * k));
        FxDraw.groundAnnulus(out, ctx, f.centre.x, y, f.centre.z, FogShapes.SPOT_CORE_RADIUS, FogShapes.SPOT_RADIUS,
                FxDraw.argb(FogShapes.SPOT_RING, pulse * k));
    }

    public static int active() {
        return FIELDS.size();
    }

    /** The fields now (a snapshot). */
    public static List<View> fields() {
        List<View> out = new ArrayList<>(FIELDS.size());
        for (Field f : FIELDS) {
            out.add(new View(f.key, f.centre, f.radius, f.groundY, f.born, f.lastSeen, f.seed));
        }
        return out;
    }

    public static void clear() {
        FIELDS.clear();
    }
}
