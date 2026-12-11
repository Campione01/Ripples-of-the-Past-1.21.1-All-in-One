package rotp.addons.twoh.client.env;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.realm.HeavenRealm;

/**
 * The classic picture's own parts of the environment rules (ADDENDUM-52 section 3; the prototype's classic_curtain and
 * classic_motes), at AFTER_PARTICLES with the frame's buffers. A time rule's wall: a very faint pixel curtain 14 blocks
 * high fading upward, in the sky colour of the wall's far side (the rule's seen from outside, the world's from inside),
 * its texels flickering every 4 ticks (ruling 3, 2026-11-27: kept, very faint). A gravity rule: square pixel motes of the
 * ground's dust and a few grass bits (in the realm white and pale violet), lit by the world where they are (as the
 * classic mini tornado's), and strong gravity's pressed dust as flat texels on the ground; nearer the eye than 1.5
 * blocks they fade out (no square blot across the view).
 */
@OnlyIn(Dist.CLIENT)
public final class EnvClassicFx {
    public static final ResourceLocation CURTAIN = TheWorldOverHeavenAddon.id("dynamic/env_curtain");
    static final int TEX_W = 64;
    static final int TEX_H = 256;
    private static final int REALM_PURPLE = 0xC9A7F0;
    private static final int REALM_WHITE = 0xEBEBEB;
    private static boolean curtainMade;

    private EnvClassicFx() {}

    /** The curtain's flicker texture: per cell (2 texels along the wall, 1 up) 0.55 + 0.45 x a hash, as alpha. */
    static NativeImage curtainImage() {
        NativeImage img = new NativeImage(TEX_W, TEX_H, false);
        for (int y = 0; y < TEX_H; y++) {
            for (int x = 0; x < TEX_W; x++) {
                int a = Math.round(255.0F * (float) EnvGravity.hash(x, y, 41));
                img.setPixelRGBA(x, y, a << 24 | 0xFFFFFF);
            }
        }
        return img;
    }

    private static void makeCurtain() {
        if (!curtainMade) {
            curtainMade = true;
            Minecraft.getInstance().getTextureManager().register(CURTAIN, new DynamicTexture(curtainImage()));
        }
    }

    /** Draws both; the caller ends the batches ({@link #types}). */
    public static void render(FxDraw.Ctx ctx, ClientLevel level, float partial) {
        if (!EnvClient.on()) {
            return;
        }
        Vec3 cam = ctx.camera();
        double t = (level.getGameTime() + partial) / 20.0;
        boolean realm = HeavenRealm.isRealm(level);
        for (EnvClient.Tracked tr : EnvClient.tracked()) {
            EnvZone zn = tr.zone();
            float w = tr.presence(partial);
            if (w <= 0.0F) {
                continue;
            }
            if (zn.kind() == EnvZone.Kind.TIME && zn.walled() && !realm) {
                curtain(ctx, level, zn, w, cam, partial);
            } else if (zn.kind() == EnvZone.Kind.GRAVITY) {
                motes(ctx, level, zn, w, cam, t, realm);
            }
        }
    }

    private static RenderType curtainType;

    /** The core's Stand translucency queue (CANON-FX.md 15): a pack's beacon-beam program would drop this faint wall. */
    public static RenderType curtainType() {
        if (curtainType == null) {
            curtainType = FxDraw.translucentType(CURTAIN);
        }
        return curtainType;
    }

    public static RenderType moteType() {
        return RenderType.entityTranslucentCull(FxDraw.SOLID);
    }

    /** The far side's sky colour (half the sky's, half the fog's), display values. */
    static float[] farColour(ClientLevel level, EnvZone zn, Vec3 cam, float partial) {
        EnvBlend.World world = EnvClient.world(level, partial);
        boolean inside = zn.contains(cam.x, cam.z);
        double dayTime = inside ? world.dayTime() : zn.dayTime();
        double tod = EnvSky.timeOfDay(dayTime);
        Biome biome = level.getBiome(BlockPos.containing(cam)).value();
        float[] skyBase = EnvSky.rgb(biome.getSkyColor());
        float[] fogBase = EnvSky.rgb(biome.getFogColor());
        float lookEast = Minecraft.getInstance().gameRenderer.getMainCamera().getLookVector().x();
        float[] sky = EnvSky.skyColor(skyBase, tod, world.rain(), world.thunder(), 0.0F);
        float[] fog = EnvSky.fogColor(fogBase, skyBase, tod, world.rain(), world.thunder(), lookEast, 0.0F,
                Minecraft.getInstance().options.getEffectiveRenderDistance());
        return new float[] {0.5F * sky[0] + 0.5F * fog[0], 0.5F * sky[1] + 0.5F * fog[1], 0.5F * sky[2] + 0.5F * fog[2]};
    }

    private static void curtain(FxDraw.Ctx ctx, ClientLevel level, EnvZone zn, float w, Vec3 cam, float partial) {
        makeCurtain();
        float[] c = farColour(level, zn, cam, partial);
        int rgb = Math.round(c[0] * 255.0F) << 16 | Math.round(c[1] * 255.0F) << 8 | Math.round(c[2] * 255.0F);
        VertexConsumer out = ctx.buffers().getBuffer(curtainType());
        PoseStack.Pose pose = ctx.pose();
        double r = zn.radius();
        int n = Math.max(16, (int) Math.ceil(2.0 * Math.PI * r));
        double step = 2.0 * Math.PI / n;
        float segLen = (float) (r * step);
        long row = level.getGameTime() / EnvLook.CURTAIN_TICKS * EnvLook.CURTAIN_STEP;
        float vShift = Math.floorMod(row, (long) TEX_H) / (float) TEX_H;
        float uPerBlock = EnvLook.CURTAIN_U / 2.0F / TEX_W;
        float vPerBlock = EnvLook.CURTAIN_V / (float) TEX_H;
        int bands = 7;
        float bandH = EnvLook.CURTAIN_HEIGHT / bands;
        for (int s = 0; s < n; s++) {
            double a0 = s * step;
            double a1 = a0 + step;
            double mx = zn.cx() + r * Math.cos(a0 + step * 0.5);
            double mz = zn.cz() + r * Math.sin(a0 + step * 0.5);
            if (Math.hypot(mx - cam.x, mz - cam.z) > EnvLook.CURTAIN_RANGE) {
                continue;
            }
            int fx = (int) Math.floor(mx);
            int fz = (int) Math.floor(mz);
            double foot = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fx, fz);
            float x0 = ctx.rx(zn.cx() + r * Math.cos(a0));
            float z0 = ctx.rz(zn.cz() + r * Math.sin(a0));
            float x1 = ctx.rx(zn.cx() + r * Math.cos(a1));
            float z1 = ctx.rz(zn.cz() + r * Math.sin(a1));
            float u0 = s * segLen * uPerBlock;
            float u1 = u0 + segLen * uPerBlock;
            for (int b = 0; b < bands; b++) {
                float ya = b * bandH;
                float yb = ya + bandH;
                int ca = FxDraw.argb(rgb, EnvLook.curtain(ya, 1.0F) * w);
                int cb = FxDraw.argb(rgb, EnvLook.curtain(yb, 1.0F) * w);
                float y0 = ctx.ry(foot + ya);
                float y1 = ctx.ry(foot + yb);
                float va = ya * vPerBlock + vShift;
                float vb = yb * vPerBlock + vShift;
                // one winding: the queue type does not cull, so it shows from either side
                beam(out, pose, x0, y0, z0, u0, va, ca);
                beam(out, pose, x1, y0, z1, u1, va, ca);
                beam(out, pose, x1, y1, z1, u1, vb, cb);
                beam(out, pose, x0, y1, z0, u0, vb, cb);
            }
        }
    }

    private static void beam(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int argb) {
        FxDraw.vertex(out, pose, x, y, z, u, v, argb, 0.0F, 1.0F, 0.0F);
    }

    private static void motes(FxDraw.Ctx ctx, ClientLevel level, EnvZone zn, float w, Vec3 cam, double t, boolean realm) {
        VertexConsumer out = ctx.buffers().getBuffer(moteType());
        PoseStack.Pose pose = ctx.pose();
        for (EnvGravity.Mote m : EnvGravity.motes(zn, cam.x, cam.z, t,
                (x, z) -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), w)) {
            double ex = m.x() - cam.x;
            double ey = m.y() - cam.y;
            double ez = m.z() - cam.z;
            float near = EnvLook.smoothstep(EnvLook.EYE_NEAR0, EnvLook.EYE_NEAR1, (float) Math.sqrt(ex * ex + ey * ey + ez * ez));
            float alpha = Math.min(1.0F, m.alpha()) * near;
            if (alpha <= 0.01F) {
                continue;
            }
            double h = EnvGravity.hash((int) (m.x() * 7.0), (int) (m.z() * 7.0), 3);
            int rgb;
            if (realm) {
                rgb = h < 0.35 ? REALM_PURPLE : REALM_WHITE;
            } else if (h < 0.2) {
                rgb = EnvLook.DUST_GRASS;
            } else {
                rgb = scale(EnvLook.DUST, (float) (0.85 + 0.25 * h));
            }
            float s = FxDraw.PX * (m.size() < 0.05F ? 1 : 2);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(m.x(), m.y() + 0.01, m.z()));
            if (m.kind() == 0 || realm) {
                int argb = FxDraw.argb(rgb, alpha);
                square(out, ctx, m.x(), m.y(), m.z(), s * 0.5F, argb, light);
            } else {
                int argb = FxDraw.argb(scale(rgb, 0.9F), alpha);
                double x0 = Math.floor(m.x() * 16.0) / 16.0;
                double z0 = Math.floor(m.z() * 16.0) / 16.0;
                float y = ctx.ry(m.y() + 0.003);
                lit(out, pose, ctx.rx(x0), y, ctx.rz(z0), argb, light);
                lit(out, pose, ctx.rx(x0), y, ctx.rz(z0 + s), argb, light);
                lit(out, pose, ctx.rx(x0 + s), y, ctx.rz(z0 + s), argb, light);
                lit(out, pose, ctx.rx(x0 + s), y, ctx.rz(z0), argb, light);
            }
        }
    }

    private static void square(VertexConsumer out, FxDraw.Ctx ctx, double wx, double wy, double wz, float half, int argb,
                               int light) {
        float x = ctx.rx(wx);
        float y = ctx.ry(wy);
        float z = ctx.rz(wz);
        float lx = ctx.left().x() * half;
        float ly = ctx.left().y() * half;
        float lz = ctx.left().z() * half;
        float ux = ctx.up().x() * half;
        float uy = ctx.up().y() * half;
        float uz = ctx.up().z() * half;
        PoseStack.Pose pose = ctx.pose();
        lit(out, pose, x + lx + ux, y + ly + uy, z + lz + uz, argb, light);
        lit(out, pose, x + lx - ux, y + ly - uy, z + lz - uz, argb, light);
        lit(out, pose, x - lx - ux, y - ly - uy, z - lz - uz, argb, light);
        lit(out, pose, x - lx + ux, y - ly + uy, z - lz + uz, argb, light);
    }

    private static void lit(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, int argb, int light) {
        out.addVertex(pose, x, y, z).setColor(argb).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    static int scale(int rgb, float k) {
        int r = Math.min(255, Math.round(((rgb >> 16) & 255) * k));
        int g = Math.min(255, Math.round(((rgb >> 8) & 255) * k));
        int b = Math.min(255, Math.round((rgb & 255) * k));
        return r << 16 | g << 8 | b;
    }

    /** The batches this draws into, ended by the caller after drawing. */
    public static RenderType[] types() {
        return new RenderType[] {curtainType(), moteType()};
    }
}
