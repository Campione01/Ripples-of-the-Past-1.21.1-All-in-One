package rotp.addons.twoh.client.canonfx.armament;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.joml.Vector4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.fx.AscensionFx;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;
import rotp.core.api.client.render.LivingEntityRenderLayerProvider;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Heaven's armament's fist trails (CANON-FX.md 13.2; the lane's a50_proto classic_trail / real_trail): while a user is
 * armed, each fist of his and of his Stand leaves a short gold trail, its path over the last {@link #TICKS} ticks. The
 * fists are found where the entity's own renderer has just posed its model (a core layer after the vanilla layers; the
 * model's hand, {@link #HAND_REACH} down the arm from its pivot), once a frame and only in the level's own entity pass
 * (between AFTER_SKY and AFTER_ENTITIES: not a GUI's model, an afterimage drawn later or a shadow pass); the trail is
 * drawn {@link #NEARER} toward the camera along each point's ray so that the forearm does not hide it.
 */
@OnlyIn(Dist.CLIENT)
public final class ArmamentTrails implements LivingEntityRenderLayerProvider {
    public static final ArmamentTrails INSTANCE = new ArmamentTrails();
    public static final float TICKS = 3.0F;
    public static final float NEARER = 0.15F;
    public static final float HAND_REACH = 0.625F;
    /** A path shorter than this (a fist at rest) draws nothing. */
    public static final double MIN_LENGTH = 0.05;
    static final int GOLD = 0xF4C95D;
    static final int PALE = 0xFFF1B8;

    /** A fist's place at a time. */
    public record Sample(float time, Vec3 at) {}

    private static final Map<Long, Deque<Sample>> PATHS = new HashMap<>();
    private static float now;
    private static boolean inWorld;
    private static boolean registered;

    private ArmamentTrails() {}

    public static synchronized void register() {
        if (!registered) {
            registered = true;
            LivingEntityRenderLayerExtensions.register(TheWorldOverHeavenAddon.id("armament_trails"), 200, INSTANCE);
        }
    }

    /** Frame start: the clock the samples are taken on; samples older than {@link #TICKS} go. */
    public static void beginFrame(float frameNow) {
        now = frameNow;
        inWorld = false;
        prune(PATHS, frameNow);
    }

    /** The level's entity pass begins (AFTER_SKY) or is over (AFTER_ENTITIES): fists are sampled only inside it. */
    public static void worldPass(boolean on) {
        inWorld = on;
    }

    public static void prune(Map<Long, Deque<Sample>> paths, float at) {
        Iterator<Deque<Sample>> it = paths.values().iterator();
        while (it.hasNext()) {
            Deque<Sample> d = it.next();
            while (!d.isEmpty() && (at - d.peekFirst().time() > TICKS || d.peekFirst().time() > at)) {
                d.pollFirst();
            }
            if (d.isEmpty()) {
                it.remove();
            }
        }
    }

    /** A fist's place this frame: the frame's first (the entity's own draw) is kept, a later draw of it is not. */
    public static void sample(Map<Long, Deque<Sample>> paths, long key, float time, Vec3 at) {
        Deque<Sample> d = paths.computeIfAbsent(key, k -> new ArrayDeque<>());
        if (!d.isEmpty() && d.peekLast().time() >= time) {
            return;
        }
        d.addLast(new Sample(time, at));
    }

    private static long fist(LivingEntity entity, HumanoidArm side) {
        return entity.getId() * 2L + side.ordinal();
    }

    @Override
    public void render(LivingEntityRenderLayerContext context) {
        if (!inWorld || EntityMaskPostEffect.isCapturePass() || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        LivingEntity entity = context.entity();
        LivingEntity owner = entity instanceof StandEntity stand ? stand.getUser() : entity;
        if (owner == null || !ArmamentFx.armed(owner.getId(), entity.level().getGameTime())) {
            return;
        }
        // where arms cross quickly before a face, their trails would hide it; what they have left behind would hang in the air
        if (entity == owner && AscensionFx.armsCross(owner.getId(), context.partialTick())) {
            for (HumanoidArm side : HumanoidArm.values()) {
                PATHS.remove(fist(entity, side));
            }
            return;
        }
        EntityRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> living) || !(living.getModel() instanceof ArmedModel armed)) {
            return;
        }
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        PoseStack pose = context.poseStack();
        for (HumanoidArm side : HumanoidArm.values()) {
            pose.pushPose();
            try {
                armed.translateToHand(side, pose);
                Vector4f p = new Vector4f(0.0F, HAND_REACH, 0.0F, 1.0F);
                pose.last().pose().transform(p);
                sample(PATHS, fist(entity, side), now, camera.add(p.x(), p.y(), p.z()));
            }
            finally {
                pose.popPose();
            }
        }
    }

    /** The paths drawn this frame: each fist's samples moved {@link #NEARER} toward the eye, oldest first. */
    public static List<List<Vec3>> paths(Vec3 eye) {
        List<List<Vec3>> out = new ArrayList<>();
        for (Deque<Sample> d : PATHS.values()) {
            List<Vec3> path = nearer(d, eye);
            if (length(path) >= MIN_LENGTH) {
                out.add(path);
            }
        }
        return out;
    }

    public static List<Vec3> nearer(Deque<Sample> samples, Vec3 eye) {
        List<Vec3> out = new ArrayList<>(samples.size());
        for (Sample s : samples) {
            Vec3 v = eye.subtract(s.at());
            double len = v.length();
            out.add(len < 1.0E-9 ? s.at() : s.at().add(v.scale(NEARER / len)));
        }
        return out;
    }

    public static double length(List<Vec3> path) {
        double l = 0.0;
        for (int i = 0; i + 1 < path.size(); i++) {
            l += path.get(i).distanceTo(path.get(i + 1));
        }
        return l;
    }

    /**
     * The classic trail (a50_proto classic_trail): a camera-facing square every texel along the path, newest last; two
     * texels in the newer half, one in the older; alpha 0.95, 0.6, 0.3 by thirds; pale gold at the head, gold behind.
     * (place, side, colour, alpha).
     */
    public static List<Object[]> classicSquares(List<Vec3> path) {
        List<Object[]> out = new ArrayList<>();
        double total = length(path);
        if (path.size() < 2 || total <= 1.0E-6) {
            return out;
        }
        int n = Math.max(2, (int) (total / FxDraw.PX));
        double[] acc = new double[path.size()];
        for (int i = 1; i < path.size(); i++) {
            acc[i] = acc[i - 1] + path.get(i - 1).distanceTo(path.get(i));
        }
        int j = 0;
        for (int i = 0; i <= n; i++) {
            double d = total * i / n;
            while (j + 2 < path.size() && acc[j + 1] <= d) {
                j++;
            }
            double seg = Math.max(acc[j + 1] - acc[j], 1.0E-9);
            Vec3 p = path.get(j).lerp(path.get(j + 1), Math.min(1.0, (d - acc[j]) / seg));
            double k = d / total;
            float alpha = k > 0.66 ? 0.95F : k > 0.33 ? 0.6F : 0.3F;
            float side = k > 0.5 ? 2 * FxDraw.PX : FxDraw.PX;
            out.add(new Object[] {p, side, k > 0.9 ? PALE : GOLD, alpha});
        }
        return out;
    }

    /** The classic trails, at AFTER_PARTICLES. */
    public static void render(FxDraw.Ctx ctx) {
        if (PATHS.isEmpty()) {
            return;
        }
        VertexConsumer out = ctx.translucent();
        for (List<Vec3> path : paths(ctx.camera())) {
            for (Object[] q : classicSquares(path)) {
                Vec3 p = (Vec3) q[0];
                FxDraw.squareAt(out, ctx, p.x, p.y, p.z, (Float) q[1] * 0.5F, FxDraw.argb((Integer) q[2], (Float) q[3]));
            }
        }
    }

    public static int fists() {
        return PATHS.size();
    }

    public static void clear() {
        PATHS.clear();
    }
}
