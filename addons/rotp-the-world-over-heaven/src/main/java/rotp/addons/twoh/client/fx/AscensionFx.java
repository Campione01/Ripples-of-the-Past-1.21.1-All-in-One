package rotp.addons.twoh.client.fx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.joml.Matrix4f;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.real.RealFx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The ascension (design 9.3, timed by the animation lane): from the moment the Stand becomes The World Over Heaven, a
 * ring of clock marks forms around it and turns counter-clockwise ever faster while light motes rise; at tick 48 of
 * 60 a warm gold flash for 4 ticks (ADDENDUM-55 ruling 5), with no line spoken (sound #14 runs from tick 0, laugh 07
 * comes at tick 60); the ring then flies outward and fades by tick 60. The ten relics offered, orbiting and pressed
 * into the chest are AscensionRelics' (classic here, realistic in RealAscension). Everyone tracking the user sees the ring; the flash is full for the user and fades
 * with distance and with looking away for others. Brightness changes in hard steps, as the add-on's pixel art does.
 */
public final class AscensionFx {
    private static final ResourceLocation HALO =
            ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "textures/misc/ascension_halo.png");
    private static final int SEGMENTS = 48;
    private static final float BAND = 0.3F;
    private static final RandomSource RANDOM = RandomSource.create();
    private static final List<Effect> ACTIVE = new ArrayList<>();

    private record Effect(int userId, int standId, long start, int duration) {
        int flashAt() {
            return Math.max(0, duration - 12);
        }
    }

    private AscensionFx() {}

    /** rotp_twoh:ascension_fx */
    public static void start(int userId, int standId, long startGameTime, int durationTicks) {
        ACTIVE.removeIf(effect -> effect.userId() == userId);
        ACTIVE.add(new Effect(userId, standId, startGameTime, Math.max(20, durationTicks)));
    }

    public static void reset() {
        ACTIVE.clear();
    }

    /** An ascension whose Stand is in this client's world: the clip's tick now and the Stand's feet and facing. */
    public record Live(double tick, AscensionRelics.Pose pose) {}

    /** Something of an ascension may still draw (cheap). */
    public static boolean running() {
        return !ACTIVE.isEmpty();
    }

    /** The ascensions under way whose Stand this client has, for the relics. */
    public static List<Live> live(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        List<Live> out = new ArrayList<>();
        if (mc.level == null) {
            return out;
        }
        for (Effect effect : ACTIVE) {
            double tick = now() - effect.start() + partialTick;
            if (tick < 0 || tick > effect.duration() + 20) {
                continue;
            }
            if (mc.level.getEntity(effect.standId()) instanceof LivingEntity stand) {
                float yaw = Mth.rotLerp(partialTick, stand.yBodyRotO, stand.yBodyRot);
                out.add(new Live(tick, new AscensionRelics.Pose(stand.getPosition(partialTick), yaw)));
            }
        }
        return out;
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    private static Vec3 centre(Effect effect, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        Entity stand = mc.level.getEntity(effect.standId());
        Entity anchor = stand != null ? stand : mc.level.getEntity(effect.userId());
        if (anchor == null) {
            return null;
        }
        return anchor.getPosition(partialTick).add(0, anchor.getBbHeight() * 0.55, 0);
    }

    private static float radius(Effect effect, float age) {
        if (age < effect.flashAt()) {
            float grow = Math.min(1F, age / 20F);
            // starts clear of the Stand's shoulders
            return 0.7F + 0.7F * (1 - (1 - grow) * (1 - grow));
        }
        return 1.4F + (age - effect.flashAt()) * 0.25F;
    }

    /** 0..1 in quarter steps. */
    private static float brightness(Effect effect, float age) {
        if (age < 12) {
            return (1 + (int) (age / 3)) / 4F;
        }
        if (age < effect.flashAt()) {
            return 1F;
        }
        float left = 1 - (age - effect.flashAt()) / (effect.duration() - effect.flashAt());
        return Math.max(0, (int) Math.ceil(left * 4) / 4F);
    }

    /** Degrees, counter-clockwise seen from above, speeding up. */
    private static float angle(float age) {
        return age * 5F + age * age * 0.1F;
    }

    /** Each client tick: motes from the ring, a burst at the flash, and old effects dropped. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ACTIVE.clear();
            return;
        }
        long now = now();
        for (Iterator<Effect> it = ACTIVE.iterator(); it.hasNext();) {
            Effect effect = it.next();
            long age = now - effect.start();
            if (age > effect.duration() + 20 || age < -40) {
                it.remove();
                continue;
            }
            Vec3 c = centre(effect, 1F);
            if (c == null || age < 0) {
                continue;
            }
            float r = radius(effect, age);
            if (age >= 4 && age < effect.flashAt()) {
                for (int i = 0; i < 2; i++) {
                    double a = RANDOM.nextDouble() * Math.PI * 2;
                    mc.level.addParticle(ParticleTypes.END_ROD, c.x + Math.cos(a) * r, c.y - BAND / 2,
                            c.z - Math.sin(a) * r, 0, 0.03 + RANDOM.nextDouble() * 0.03, 0);
                }
            }
            if (age == effect.flashAt()) {
                for (int i = 0; i < 24; i++) {
                    double a = Math.PI * 2 * i / 24;
                    mc.level.addParticle(ParticleTypes.END_ROD, c.x + Math.cos(a) * r, c.y, c.z - Math.sin(a) * r,
                            Math.cos(a) * 0.25, 0.02, -Math.sin(a) * 0.25);
                }
            }
        }
    }

    /** RenderLevelStageEvent, after the translucent stage: the ring band, additive and full bright. */
    public static void renderWorld(PoseStack poseStack, Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (ACTIVE.isEmpty() || mc.level == null) {
            return;
        }
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(RenderType.eyes(HALO));
        Vec3 cam = camera.getPosition();
        for (Effect effect : ACTIVE) {
            float age = now() - effect.start() + partialTick;
            if (age < 0 || age > effect.duration()) {
                continue;
            }
            Vec3 c = centre(effect, partialTick);
            if (c == null) {
                continue;
            }
            float b = brightness(effect, age);
            if (b <= 0) {
                continue;
            }
            float r = radius(effect, age);
            float turn = (float) Math.toRadians(angle(age));
            int shade = (int) (255 * b);
            poseStack.pushPose();
            poseStack.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
            PoseStack.Pose pose = poseStack.last();
            Matrix4f m = pose.pose();
            for (int i = 0; i < SEGMENTS; i++) {
                float a0 = turn + (float) (Math.PI * 2 * i / SEGMENTS);
                float a1 = turn + (float) (Math.PI * 2 * (i + 1) / SEGMENTS);
                float x0 = (float) Math.cos(a0) * r;
                float z0 = (float) -Math.sin(a0) * r;
                float x1 = (float) Math.cos(a1) * r;
                float z1 = (float) -Math.sin(a1) * r;
                float u0 = (float) i / SEGMENTS;
                float u1 = (float) (i + 1) / SEGMENTS;
                float top = BAND / 2;
                // both windings, so the band shows from inside and outside
                quad(out, m, pose, x0, z0, x1, z1, u0, u1, top, shade);
                quad(out, m, pose, x1, z1, x0, z0, u1, u0, top, shade);
            }
            poseStack.popPose();
        }
        buffers.endBatch(RenderType.eyes(HALO));
        // the relics: the classic look here, the realistic one's in RealAscension (its relics in the world pass)
        if (!RealFx.draws(RealFx.Item.ASCENSION)) {
            FxDraw.Ctx ctx = FxDraw.Ctx.of(buffers, poseStack.last(), camera);
            for (Live live : live(partialTick)) {
                AscensionClassic.render(ctx, AscensionRelics.classic(live.tick(), live.pose()));
            }
            buffers.endBatch(RenderType.beaconBeam(FxDraw.SOLID, false));
            buffers.endBatch(RenderType.eyes(FxDraw.SOLID));
        }
    }

    private static void quad(VertexConsumer out, Matrix4f m, PoseStack.Pose pose, float x0, float z0, float x1,
            float z1, float u0, float u1, float top, int shade) {
        vertex(out, m, pose, x0, top, z0, u0, 0, shade);
        vertex(out, m, pose, x0, -top, z0, u0, 1, shade);
        vertex(out, m, pose, x1, -top, z1, u1, 1, shade);
        vertex(out, m, pose, x1, top, z1, u1, 0, shade);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, PoseStack.Pose pose, float x, float y, float z, float u,
            float v, int shade) {
        out.addVertex(m, x, y, z).setColor(shade, shade, shade, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }

    /** The warm gold flash over the screen at the press: a GUI layer above everything. */
    public static void renderFlash(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (ACTIVE.isEmpty() || mc.player == null || mc.level == null) {
            return;
        }
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        float strongest = 0;
        for (Effect effect : ACTIVE) {
            float since = now() - effect.start() + partialTick - effect.flashAt();
            if (since < 0 || since >= 4) {
                continue;
            }
            float level = AscensionRelics.flash(since);
            strongest = Math.max(strongest, level * viewer(effect, partialTick));
        }
        strongest = AscensionRelics.accessibleFlash(strongest, mc.options.screenEffectScale().get().floatValue(),
                mc.options.hideLightningFlash().get());
        if (strongest > 0) {
            int alpha = (int) (255 * strongest);
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha << 24 | AscensionRelics.FLASH_GOLD);
        }
    }

    /** 1 for the user; for others, by distance (full within 16 blocks, none past 64) and by looking towards it. */
    private static float viewer(Effect effect, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player.getId() == effect.userId()) {
            return 1F;
        }
        Vec3 c = centre(effect, partialTick);
        if (c == null) {
            return 0F;
        }
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 to = c.subtract(eye);
        double distance = to.length();
        if (distance > 64) {
            return 0F;
        }
        float near = distance <= 16 ? 1F : (float) (1 - (distance - 16) / 48);
        Vec3 look = Vec3.directionFromRotation(mc.gameRenderer.getMainCamera().getXRot(),
                mc.gameRenderer.getMainCamera().getYRot());
        double facing = distance < 1e-3 ? 1 : look.dot(to.scale(1 / distance));
        float view = facing >= 0.5 ? 1F : facing >= 0 ? 0.5F : 0.2F;
        return near * view;
    }
}
