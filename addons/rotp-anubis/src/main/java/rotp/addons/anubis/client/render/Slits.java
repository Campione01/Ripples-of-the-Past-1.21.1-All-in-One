package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.LookSettings;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.Strokes;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.addons.anubis.strike.MoveView;
import rotp.core.powersystem.entityaction.ActionPhase;

/**
 * What a stroke that passes matter leaves on it: a thin line of light where the blade goes in, another where it comes out, and both close
 * from their ends. The wall itself stays as it is. Lies on the grid of the wall's own picture, half a texel wide. Render thread only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
public final class Slits {
    private static final int CELLS_PER_BLOCK = 32;
    private static final int PLACES_PER_TICK = 8;
    /** On either side of the wall. */
    private static final int MOST_CELLS = 96;
    private static final double BEFORE_THE_FACE_BLOCKS = 0.003;
    private static final double SAME_PLANE_BLOCKS = 1e-4;

    /** By the age of a cell in ticks. */
    private static final float[] ALPHA = {1, 1, 1, 0.95F, 0.85F, 0.7F, 0.45F};
    private static final int[] LIGHT = {15, 14, 12, 9, 7, 5, 3};
    private static final float CLOSES_CELLS_PER_TICK = 1.5F;

    /** The blade still flies for so much of the move's recovery. */
    private static final float FLIES_INTO_RECOVERY_SHARE = 0.7F / 6;

    /** Whom the blade spares it goes through all the same. */
    private static final int CELLS_ON_A_BEING = 5;
    private static final int ON_A_BEING_TICKS = 5;
    private static final float ON_A_BEING_SHARE = 0.5F;
    private static final double BEFORE_THE_SKIN_BLOCKS = 0.02;
    private static final double AT_THE_PLACE_BLOCKS = 0.3;
    private static final double TOUCHES_BLOCKS = 0.02;
    /** The stroke falls a little on its way across. */
    private static final double STROKE_FALLS = 0.2;

    /** A small square. @param corner in the world @param bornAt in the ticks of whoever strikes */
    private record Cell(Vec3 corner, Vector3f oneSide, Vector3f otherSide, float bornAt) {}

    /** Cells in the order in which the blade has come over them. */
    private static class Row {
        final List<Cell> cells = new ArrayList<>();

        boolean isOpen(int index, float age) {
            return Math.min(index, cells.size() - 1 - index) >= CLOSES_CELLS_PER_TICK * age;
        }

        float strength() {
            return 1;
        }
    }

    private static final class RowOnABeing extends Row {
        @Override
        boolean isOpen(int index, float age) {
            return age < ON_A_BEING_TICKS;
        }

        @Override
        float strength() {
            return ON_A_BEING_SHARE;
        }
    }

    /** One cell of the grid on the face of a wall. */
    private record OnFace(Direction face, double plane, int u, int v) {
        static OnFace of(BlockHitResult hit) {
            Direction.Axis axis = hit.getDirection().getAxis();
            Vec3 at = hit.getLocation();
            return new OnFace(hit.getDirection(), at.get(axis), Mth.floor(at.get(uAxis(axis)) * CELLS_PER_BLOCK),
                    Mth.floor(at.get(vAxis(axis)) * CELLS_PER_BLOCK));
        }

        private static Direction.Axis uAxis(Direction.Axis across) {
            return across == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        }

        private static Direction.Axis vAxis(Direction.Axis across) {
            return across == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
        }

        boolean isOnTheSame(OnFace other) {
            return face == other.face && Math.abs(plane - other.plane) < SAME_PLANE_BLOCKS;
        }

        OnFace at(int otherU, int otherV) {
            return new OnFace(face, plane, otherU, otherV);
        }

        private Vec3 place(double inU, double inV, double before) {
            Direction.Axis axis = face.getAxis();
            return Vec3.ZERO.with(axis, plane + before * face.getAxisDirection().getStep()).with(uAxis(axis), (u + inU) / CELLS_PER_BLOCK)
                    .with(vAxis(axis), (v + inV) / CELLS_PER_BLOCK);
        }

        Cell cell(float bornAt) {
            Vec3 corner = place(0, 0, BEFORE_THE_FACE_BLOCKS);
            return new Cell(corner, place(1, 0, BEFORE_THE_FACE_BLOCKS).subtract(corner).toVector3f(),
                    place(0, 1, BEFORE_THE_FACE_BLOCKS).subtract(corner).toVector3f(), bornAt);
        }

        /** Whether there is matter right behind it: between two places of a fence there is none. */
        boolean isOnMatter(LivingEntity body) {
            return touchesMatter(body, place(0.5, 0.5, 0));
        }
    }

    /** One line on a wall, while the blade runs over it. */
    private static final class Drawn extends Row {
        @Nullable
        private OnFace last;
        private float lastAt;

        /** @param hit null where the blade meets nothing */
        void to(LivingEntity body, @Nullable BlockHitResult hit, float ticks) {
            OnFace next = hit == null ? null : OnFace.of(hit);
            if (next != null && last != null && last.isOnTheSame(next)) {
                int steps = Math.max(Math.abs(next.u - last.u), Math.abs(next.v - last.v));
                for (int step = 1; step <= steps; step++) {
                    float share = (float) step / steps;
                    add(body, next.at(last.u + Math.round(share * (next.u - last.u)), last.v + Math.round(share * (next.v - last.v))),
                            Mth.lerp(share, lastAt, ticks));
                }
            } else if (next != null) {
                add(body, next, ticks);
            }
            last = next;
            lastAt = ticks;
        }

        void beginAnew() {
            cells.clear();
            last = null;
        }

        private void add(LivingEntity body, OnFace place, float bornAt) {
            if (cells.size() < MOST_CELLS && place.isOnMatter(body)) {
                cells.add(place.cell(bornAt));
            }
        }
    }

    /**
     * Where the blade was in one frame.
     *
     * @param place seen from the eye; null for whoever has it before their own eyes
     * @param ray for those: which way they see its point, one long
     */
    private record Sight(float ticks, Vec3 eye, @Nullable Swing.Place place, @Nullable Vector3f ray) {}

    /** A stroke and what is left of it. */
    private static final class Stroke {
        final Drawn in = new Drawn();
        final Drawn out = new Drawn();
        final Row onBeing = new RowOnABeing();
        @Nullable
        Sight before;

        List<Row> rows() {
            return List.of(in, out, onBeing);
        }
    }

    /** By identity: a player who comes back out of another world is another being with the same number. */
    private static final Map<LivingEntity, Stroke> STROKES = new IdentityHashMap<>();

    private Slits() {}

    static void forgetAll() {
        STROKES.clear();
    }

    /**
     * A blade in somebody's hand has just been painted.
     *
     * @param move what it is doing
     * @param toCamera from the space of the model to the world as seen from the camera, or to the picture of the hand
     */
    static void follow(LivingEntity body, MoveView move, BladeShape shape, Matrix4f toCamera, boolean firstPerson, float partialTick) {
        if (move.act() != HolderAct.PHASING || !firstPerson && !WorldPass.isOn()) {
            return;
        }
        float now = Moods.of(body).ticks(partialTick);
        Stroke stroke = STROKES.computeIfAbsent(body, unused -> new Stroke());
        Sight before = stroke.before;
        if (before != null && now == before.ticks) {
            return;
        }
        Sight sight = sight(shape, toCamera, firstPerson, now);
        stroke.before = sight;
        float cutsForTicks = Strokes.since(body, move);
        if (cutsForTicks < 0) {
            stroke.in.beginAnew();
            stroke.out.beginAnew();
            return;
        }
        if (before == null || now < before.ticks || (before.ray == null) != (sight.ray == null)) {
            return;
        }
        float begins = now - cutsForTicks;
        float ends = move.phase() == ActionPhase.RECOVERY ? now - move.phaseTicks() + FLIES_INTO_RECOVERY_SHARE * move.phaseLengthTicks() : now;
        // Creatures have no such attribute.
        AttributeInstance range = body.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
        double reach = range == null ? 0 : range.getValue() + move.shape().extraReachBlocks();
        for (int i = Mth.ceil(Math.max(begins, before.ticks) * PLACES_PER_TICK); i <= Math.min(ends, now) * PLACES_PER_TICK; i++) {
            float at = (float) i / PLACES_PER_TICK;
            float share = (at - before.ticks) / (now - before.ticks);
            Vec3[] steel = sight.ray == null ? between(before, sight, share, shape) : between(before, sight, share, reach);
            stroke.in.to(body, faceMet(body, steel[0], steel[1]), at);
            stroke.out.to(body, faceMet(body, steel[1], steel[0]), at);
        }
    }

    private static Sight sight(BladeShape shape, Matrix4f toCamera, boolean firstPerson, float ticks) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return firstPerson
                ? new Sight(ticks, eye, null, WorldPass.handInWorld().mul(toCamera).transformPosition(new Vector3f(shape.point())).normalize())
                : new Sight(ticks, eye, Swing.Place.of(toCamera, shape.grip()), null);
    }

    /** The two ends of the blade between two frames, the one at the guard first. */
    private static Vec3[] between(Sight older, Sight newer, float share, BladeShape shape) {
        Vector3f moved = older.eye.subtract(newer.eye).toVector3f();
        Swing.Place place = new Swing(new Swing.Place(new Vector3f(older.place.at()).add(moved), older.place.turn(), older.place.scale()),
                newer.place).at(share);
        return new Vec3[] {newer.eye.add(new Vec3(place.out(shape.middle(0).sub(shape.grip())))),
                newer.eye.add(new Vec3(place.out(new Vector3f(shape.point()).sub(shape.grip()))))};
    }

    /** One's own sword is too near to touch any wall one sees. The light runs over it where its point goes by. */
    private static Vec3[] between(Sight older, Sight newer, float share, double reachBlocks) {
        Vec3 ray = new Vec3(new Vector3f(older.ray).lerp(newer.ray, share)).normalize();
        Vec3 eye = older.eye.lerp(newer.eye, share);
        return new Vec3[] {eye, eye.add(ray.scale(reachBlocks))};
    }

    /** Null when nothing is in the way, or when it begins in the middle of something. */
    @Nullable
    private static BlockHitResult faceMet(LivingEntity body, Vec3 from, Vec3 to) {
        BlockHitResult hit = body.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
        return hit.getType() == HitResult.Type.MISS || hit.isInside() ? null : hit;
    }

    private static boolean touchesMatter(LivingEntity body, Vec3 at) {
        Level level = body.level();
        AABB touches = AABB.ofSize(at, TOUCHES_BLOCKS, TOUCHES_BLOCKS, TOUCHES_BLOCKS);
        CollisionContext context = CollisionContext.of(body);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(touches.getMinPosition()), BlockPos.containing(touches.getMaxPosition()))) {
            for (AABB box : level.getBlockState(pos).getCollisionShape(level, pos, context).toAabbs()) {
                if (box.move(pos).intersects(touches)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The blade of this body has gone through something without harm.
     *
     * @param at where it first did; on a wall there is a slit already
     */
    public static void passed(LivingEntity body, Vec3 at) {
        if (Grains.levelNear(at) == null || touchesMatter(body, at)
                || body.level().getEntities(body, AABB.ofSize(at, AT_THE_PLACE_BLOCKS, AT_THE_PLACE_BLOCKS, AT_THE_PLACE_BLOCKS),
                        being -> being.isPickable() && being != Moods.holderOf(body)).isEmpty()) {
            return;
        }
        Vec3 toStriker = body.getEyePosition().subtract(at).normalize();
        int side = SwordHand.side(body, SwordHand.of(body));
        Vec3 along = body.getLookAngle().cross(new Vec3(0, 1, 0)).normalize().scale(-side).add(0, -STROKE_FALLS, 0).normalize()
                .scale(1.0 / CELLS_PER_BLOCK);
        Vec3 aside = toStriker.cross(along).normalize().scale(1.0 / CELLS_PER_BLOCK);
        Vec3 first = at.add(toStriker.scale(BEFORE_THE_SKIN_BLOCKS)).subtract(along.scale(CELLS_ON_A_BEING / 2.0)).subtract(aside.scale(0.5));
        List<Cell> cells = STROKES.computeIfAbsent(body, unused -> new Stroke()).onBeing.cells;
        cells.clear();
        for (int i = 0; i < CELLS_ON_A_BEING; i++) {
            cells.add(new Cell(first.add(along.scale(i)), along.toVector3f(), aside.toVector3f(), Moods.of(body).ticks(0)));
        }
    }

    // -- Drawing ------------------------------------------------------------------------------------------------------------------

    @SubscribeEvent
    static void onStage(RenderLevelStageEvent event) {
        if (STROKES.isEmpty()) return;
        boolean draw = WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES);
        boolean prune = event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (!draw && !prune) return;
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer veil = draw ? buffers.getBuffer(AnubisRenderTypes.VEIL) : null;
        Vec3 eye = event.getCamera().getPosition();
        STROKES.entrySet().removeIf(entry -> {
            LivingEntity body = entry.getKey();
            if (body.isRemoved() || body.level() != Minecraft.getInstance().level) {
                return prune;
            }
            float now = Moods.of(body).ticks(FxTime.partialOf(body));
            boolean seen = false;
            for (Row row : entry.getValue().rows()) {
                seen |= draw(row, now, eye, event.getPoseStack().last(), veil);
            }
            Sight last = entry.getValue().before;
            return prune && !seen && (last == null || Math.abs(now - last.ticks) > ALPHA.length);
        });
        if (draw) buffers.endBatch(AnubisRenderTypes.VEIL);
    }

    /** @return whether there is anything of it left */
    private static boolean draw(Row row, float now, Vec3 eye, PoseStack.Pose pose, @Nullable VertexConsumer veil) {
        boolean seen = false;
        List<Integer> tones = LookSettings.spirit().run();
        for (int i = 0; i < row.cells.size(); i++) {
            Cell cell = row.cells.get(i);
            float age = now - cell.bornAt;
            if (age < 0 || age >= ALPHA.length || !row.isOpen(i, age)) {
                continue;
            }
            if (veil == null) return true; // At the usual expiry stage only visibility matters.
            seen = true;
            int step = (int) age;
            int argb = Tones.argb(tones.get(step), ALPHA[step] * row.strength());
            int light = LightTexture.pack(LIGHT[step], 0);
            Vector3f corner = cell.corner.subtract(eye).toVector3f();
            Vector3f beside = new Vector3f(corner).add(cell.oneSide);
            point(corner, argb, light, pose, veil);
            point(beside, argb, light, pose, veil);
            point(beside.add(cell.otherSide), argb, light, pose, veil);
            point(new Vector3f(corner).add(cell.otherSide), argb, light, pose, veil);
        }
        return seen;
    }

    private static void point(Vector3f at, int argb, int light, PoseStack.Pose pose, VertexConsumer veil) {
        // As if lit from above, whichever way the wall looks: the light is its own.
        veil.addVertex(pose, at.x, at.y, at.z).setColor(argb).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(0, 1, 0);
    }
}
