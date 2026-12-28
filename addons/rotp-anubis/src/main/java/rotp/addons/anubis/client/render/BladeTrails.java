package rotp.addons.anubis.client.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.Strokes;

/**
 * What the edge leaves in the air behind it in a stroke: a pale band of steel, only where the outer part of the blade has been, gone
 * after three ticks. It is swept from where the blade really was in each frame, so it fits every arm, Stand and sword. Render thread
 * only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class BladeTrails {
    private static final float LIVES_TICKS = 3;
    /** By age, from the edge backward: how much of it there is, and its tone. */
    private static final float[] ALPHA = {0.35F, 0.23F, 0.12F};
    private static final int[] TONES = {0xD0DBE8, 0xBCCADA, 0xA7B6CA};
    /** The blade nearer to the hand than this leaves nothing. */
    private static final float FROM_SHARE = 0.4F;
    private static final float INNER_STRIP_SHARE = 0.5F;
    private static final float STEP_RADIANS = 10 * Mth.DEG_TO_RAD;
    /** A frame in which it turned farther than this says nothing about its way. */
    private static final float MOST_BETWEEN_FRAMES_RADIANS = 130 * Mth.DEG_TO_RAD;
    /** A fight that has got into its stride: a second band, weaker and a tick behind. */
    private static final float SECOND_BAND_FROM_MOMENTUM = 0.7F;
    private static final float SECOND_BAND_SHARE = 0.4F;

    /** @param inHand seen by the one who holds it, in their own eyes and with the hand's own field of view */
    private record Key(int bodyId, InteractionHand hand, boolean inHand) {}

    /**
     * One sight of the blade.
     *
     * @param place in the world, or in the view of whoever holds it
     * @param joins whether the edge has cut its way here from the one before
     */
    private record Sight(float ticks, Vec3 origin, Swing.Place place, List<Vector3f> edge, int light, boolean joins) {}

    private static final Map<Key, Deque<Sight>> SEEN = new HashMap<>();

    private BladeTrails() {}

    /** @param toCamera from the space of the model to the world as seen from the camera */
    static void sample(LivingEntity body, InteractionHand hand, BladeShape shape, Matrix4f toCamera, boolean firstPerson, int light,
            float partialTick) {
        if (!firstPerson && !WorldPass.isOn()) {
            return;
        }
        Key key = new Key(body.getId(), hand, firstPerson);
        boolean cuts = Strokes.cuts(body, hand, partialTick);
        Deque<Sight> sights = SEEN.get(key);
        if (!cuts && sights == null) {
            return;
        }
        float ticks = Moods.of(body).ticks(partialTick);
        if (sights == null) {
            sights = SEEN.computeIfAbsent(key, unused -> new ArrayDeque<>());
        }
        Sight before = sights.peekFirst();
        if (before != null && before.ticks - ticks > LIVES_TICKS) {
            // Its holder's time has begun anew.
            sights.clear();
        } else if (before != null && ticks <= before.ticks) {
            // Some shader packs draw a hand twice in a frame, and in stopped time nothing gets any farther.
            return;
        }
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Matrix4f place = firstPerson ? new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf())).mul(toCamera) : toCamera;
        List<Vector3f> edge = new ArrayList<>();
        int points = shape.cuttingLine().size();
        for (int i = Mth.ceil(FROM_SHARE * (points - 1)); i < points; i++) {
            edge.add(new Vector3f(shape.cuttingLine().get(i)).sub(shape.grip()));
        }
        sights.addFirst(new Sight(ticks, firstPerson ? Vec3.ZERO : camera.getPosition(), Swing.Place.of(place, shape.grip()), edge, light, cuts));
    }

    // -- Drawing ------------------------------------------------------------------------------------------------------------------

    /** For whoever sees their own hand: together with it, as the field of view of the world is another. */
    static void drawInHand(LivingEntity body, InteractionHand hand, MultiBufferSource buffers, float partialTick) {
        Deque<Sight> sights = SEEN.get(new Key(body.getId(), hand, true));
        if (sights != null && !BladeBonds.isUnseen(body)) {
            PoseStack fromView = new PoseStack();
            fromView.mulPose(new Quaternionf(Minecraft.getInstance().gameRenderer.getMainCamera().rotation()));
            draw(sights, Moods.of(body), Vec3.ZERO, fromView.last(), buffers.getBuffer(AnubisRenderTypes.VEIL), partialTick);
        }
    }

    @SubscribeEvent
    static void onStage(RenderLevelStageEvent event) {
        if (!SEEN.isEmpty()) drawInWorld(event);
    }

    private static void drawInWorld(RenderLevelStageEvent event) {
        boolean draw = WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES);
        boolean prune = event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (!draw && !prune) return;
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        SEEN.entrySet().removeIf(entry -> {
            if (mc.level == null || !(mc.level.getEntity(entry.getKey().bodyId) instanceof LivingEntity body)) {
                return prune;
            }
            if (BladeBonds.isUnseen(body)) return true;
            Mood mood = Moods.of(body);
            float partialTick = FxTime.partialOf(body);
            Deque<Sight> sights = entry.getValue();
            while (prune && !sights.isEmpty() && Math.abs(mood.ticks(partialTick) - sights.peekLast().ticks) > LIVES_TICKS + 1.5F) {
                sights.removeLast();
            }
            if (draw && !entry.getKey().inHand) {
                draw(sights, mood, event.getCamera().getPosition(), event.getPoseStack().last(), buffers.getBuffer(AnubisRenderTypes.VEIL),
                        partialTick);
            }
            return prune && sights.isEmpty();
        });
        if (draw) buffers.endBatch(AnubisRenderTypes.VEIL);
    }

    private static void draw(Deque<Sight> sights, Mood mood, Vec3 seenFrom, PoseStack.Pose pose, VertexConsumer veil, float partialTick) {
        float now = mood.ticks(partialTick);
        boolean twice = mood.momentum(partialTick) >= SECOND_BAND_FROM_MOMENTUM;
        Sight newer = null;
        for (Sight older : sights) {
            if (newer != null && newer.joins && older.joins) {
                sweep(older, newer, now, seenFrom, pose, veil, 1);
                if (twice) {
                    sweep(older, newer, now - 1, seenFrom, pose, veil, SECOND_BAND_SHARE);
                }
            }
            newer = older;
        }
    }

    /** What the edge has swept over between two sights of it. */
    private static void sweep(Sight older, Sight newer, float now, Vec3 seenFrom, PoseStack.Pose pose, VertexConsumer veil, float strength) {
        if (now - older.ticks < 0 || now - newer.ticks > LIVES_TICKS) {
            return;
        }
        Vector3f between = older.origin.subtract(newer.origin).toVector3f();
        Swing swing = new Swing(new Swing.Place(new Vector3f(older.place.at()).add(between), older.place.turn(), older.place.scale()), newer.place);
        if (swing.radians() > MOST_BETWEEN_FRAMES_RADIANS) {
            return;
        }
        Vector3f toCamera = newer.origin.subtract(seenFrom).toVector3f();
        int steps = Math.max(1, Mth.ceil(swing.radians() / STEP_RADIANS));
        List<Vector3f> last = places(newer.edge, swing.at(0), toCamera);
        for (int step = 1; step <= steps; step++) {
            List<Vector3f> next = places(newer.edge, swing.at((float) step / steps), toCamera);
            int age = Mth.floor(now - Mth.lerp((step - 0.5F) / steps, older.ticks, newer.ticks));
            if (age >= 0 && age < ALPHA.length) {
                band(last, next, Tones.argb(TONES[age], ALPHA[age] * strength), pose, veil, newer.light);
            }
            last = next;
        }
    }

    private static List<Vector3f> places(List<Vector3f> edge, Swing.Place place, Vector3f toCamera) {
        return edge.stream().map(point -> place.out(point).add(toCamera)).toList();
    }

    private static void band(List<Vector3f> from, List<Vector3f> to, int argb, PoseStack.Pose pose, VertexConsumer veil, int light) {
        int inner = Tones.argb(argb, (argb >>> 24) / 255F * INNER_STRIP_SHARE);
        for (int i = 0; i + 1 < from.size(); i++) {
            int colour = i == 0 ? inner : argb;
            point(from.get(i), colour, pose, veil, light);
            point(from.get(i + 1), colour, pose, veil, light);
            point(to.get(i + 1), colour, pose, veil, light);
            point(to.get(i), colour, pose, veil, light);
        }
    }

    private static void point(Vector3f at, int argb, PoseStack.Pose pose, VertexConsumer veil, int light) {
        // Its light comes from above, whichever way the stroke went: a band has no side of its own.
        veil.addVertex(pose, at.x, at.y, at.z).setColor(argb).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(0, 1, 0);
    }
}
