package rotp.addons.twoh.client.canonfx.bend;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.HeldClock;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.pixel.PixelFx;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.overwrite.fx.BodyMiddle;
import rotp.addons.twoh.client.overwrite.fx.EraseFx;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;
import rotp.core.api.client.render.EntityMaskCompositeContext;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.MaskSubject;
import rotp.core.client.shader.ModShaders;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Every overwriting but the first mark (PetalShow): on whatever it is written, a body, a thing or a block, that one's own
 * colours are drawn to its middle and back inside its own outline; an erased body closes there and is gone. What has gone from
 * this client has nothing to bend. Client, render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class PetalFx {
    /** At most so many writes are remembered, the newest; how many are drawn is BendFx's. */
    private static final int CAP = 32;
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final float TURN = (float) (2.0 * Math.PI);
    private static final float GOLDEN = 0.618034F;

    /** What is left of a body that is gone (EraseFx). */
    public interface LastPicture {
        /** In the world, in blocks. */
        AABB bounds();

        /** In the world: what it closes to. */
        Vec3 middle();

        /** Draws it whole, where it stood. {@code camera}: in the world; the places given on are seen from there. */
        void draw(Vec3 camera, MultiBufferSource buffers);
    }

    private static final List<Written> WRITTEN = new ArrayList<>();
    private static final List<Erased> ERASED = new ArrayList<>();
    /** Of the writes: taken anew for each in every frame. */
    private static final BodyLayer SHARED = new BodyLayer();
    @Nullable private static ShaderInstance program;

    private PetalFx() {}

    static void loadShader(RegisterShadersEvent event) {
        ModShaders.loadPrivateTargetCoreShader(event, TheWorldOverHeavenAddon.id("bend_petals"), DefaultVertexFormat.POSITION_TEX,
                shader -> program = shader);
    }

    /** A write on a body or a thing that this client has. */
    public static void written(Entity target) {
        WRITTEN.removeIf(old -> old instanceof WrittenBody body && body.target == target);
        add(new WrittenBody(target));
    }

    /** A write on a block, as it is changed or before that. */
    public static void written(ClientLevel level, BlockPos pos) {
        WRITTEN.removeIf(old -> old instanceof WrittenBlock block && block.pos.equals(pos));
        add(new WrittenBlock(level, pos.immutable()));
    }

    private static void add(Written written) {
        if (WRITTEN.size() >= CAP) {
            WRITTEN.removeFirst();
        }
        WRITTEN.add(written);
    }

    /**
     * A body erased since {@code start}, in FxClock ticks. Its copy has to be in the world, whole, in every frame in which
     * {@link Erased#isInTheWorld}.
     *
     * @param size {@link MarkShow#bodySize}
     */
    public static Erased erased(LastPicture picture, int id, float size, long start) {
        Erased erased = new Erased(picture, seed(id), size, start);
        ERASED.add(erased);
        return erased;
    }

    static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        WRITTEN.removeIf(written -> written.isOver(level, now));
        for (int k = ERASED.size() - 1; k >= 0; k--) {
            if (now >= ERASED.get(k).start + PetalShow.VANISH_TICKS || now < ERASED.get(k).start) {
                ERASED.remove(k).layer.release();
            }
        }
    }

    static void clear() {
        WRITTEN.clear();
        ERASED.forEach(erased -> erased.layer.release());
        ERASED.clear();
    }

    static void close() {
        SHARED.release();
    }

    static boolean isActive() {
        return !WRITTEN.isEmpty() || !ERASED.isEmpty();
    }

    /** Those to draw in this frame. {@code now}: FxClock ticks with the partial tick. */
    static void collect(ClientLevel level, Frustum frustum, double now, float partialTick, List<BendFx.Bent> into) {
        ERASED.forEach(erased -> erased.queued = false);
        if (program == null) {
            return;
        }
        for (Written written : WRITTEN) {
            if (written.appears(level, frustum, now, partialTick)) {
                into.add(written);
            }
        }
        for (Erased erased : ERASED) {
            if (erased.appears(frustum, now)) {
                into.add(erased);
            }
        }
    }

    /** Uneven petals, another way with each target and the same on every client. */
    private static float seed(int id) {
        float turns = id * GOLDEN;
        return (turns - (float) Math.floor(turns)) * TURN;
    }

    // ---------------------------------------------------------------------------------------------- writes

    private abstract static class Written extends BendFx.Bent {
        private final long start;
        /** One written in stopped time is seen by whoever writes it; one that time stops on stands still with its target. */
        private final HeldClock clock = new HeldClock(true);
        private final float seed;
        float turned;

        Written(ClientLevel level, float seed) {
            this.start = FxClock.ticks(level);
            this.seed = seed;
        }

        abstract boolean isHeld();

        abstract boolean isThere(ClientLevel level);

        /** In the world. */
        abstract Vec3 middle();

        double age(double now) {
            return now - start - clock.stood(now, isHeld());
        }

        boolean isOver(ClientLevel level, long now) {
            return !isThere(level) || now < start || age(now) >= PetalShow.WRITE_TICKS;
        }

        boolean appears(ClientLevel level, Frustum frustum, double now, float partialTick) {
            turned = isThere(level) ? PetalShow.written(age(now)) : 0.0F;
            return turned > 0.0F;
        }

        @Override
        double distance() {
            return middle().distanceTo(BendView.eye());
        }

        void draw(EntityMaskCompositeContext context, boolean mayBeGone) {
            BendView.Spot middle = BendView.spot(BendView.fromEye(middle()));
            if (!middle.isAhead()) {
                return;
            }
            take(context, middle, mayBeGone, SHARED);
            petals(context, SHARED, middle, 0.0F, size(), turned, 0.0F, seed);
        }
    }

    private static final class WrittenBody extends Written {
        private final Entity target;
        /** From where it is drawn, in blocks. */
        private final Vec3 middle;
        private float drawn;

        WrittenBody(Entity target) {
            super((ClientLevel) target.level(), seed(target.getId()));
            this.target = target;
            drawn = FxShapes.drawnTick(target, 0.0F);
            middle = BodyMiddle.of(target, drawn);
        }

        @Override
        boolean isHeld() {
            return StoppedTime.holds(target);
        }

        @Override
        boolean isThere(ClientLevel level) {
            return target.level() == level && !target.isRemoved();
        }

        @Override
        boolean appears(ClientLevel level, Frustum frustum, double now, float partialTick) {
            Vec3 eye = BendView.eye();
            drawn = FxShapes.drawnTick(target, partialTick);
            return super.appears(level, frustum, now, partialTick) && !MarkFx.isSeenFromInside(target) && !EraseFx.hides(target)
                    && Minecraft.getInstance().getEntityRenderDispatcher().shouldRender(target, frustum, eye.x, eye.y, eye.z);
        }

        @Override
        Vec3 middle() {
            return target.getPosition(drawn).add(middle);
        }

        @Override
        float size() {
            return MarkShow.bodySize(target.getBbWidth(), target.getBbHeight());
        }

        @Override
        void queue(EntityMaskPostEffect effect) {
            if (target instanceof StandEntity) {
                effect.queueOverStands(target, this, BendFx.reach(0.0F));
            } else {
                effect.queue(target, this, BendFx.reach(0.0F));
            }
        }

        @Override
        void draw(EntityMaskCompositeContext context) {
            draw(context, false);
        }
    }

    private static final class WrittenBlock extends Written implements MaskSubject {
        private final ClientLevel level;
        private final BlockPos pos;
        private final BlockState before;

        WrittenBlock(ClientLevel level, BlockPos pos) {
            super(level, seed(pos.hashCode()));
            this.level = level;
            this.pos = pos;
            this.before = level.getBlockState(pos);
        }

        /** What stands there now; where that is nothing one sees, what stood there: its picture may still go. */
        private BlockState state() {
            BlockState now = level.getBlockState(pos);
            return now.getRenderShape() == RenderShape.INVISIBLE ? before : now;
        }

        @Override
        boolean isHeld() {
            return StoppedTime.holds(level, pos);
        }

        @Override
        boolean isThere(ClientLevel level) {
            return this.level == level;
        }

        @Override
        boolean appears(ClientLevel level, Frustum frustum, double now, float partialTick) {
            return super.appears(level, frustum, now, partialTick) && state().getRenderShape() != RenderShape.INVISIBLE
                    && frustum.isVisible(bounds());
        }

        @Override
        public AABB bounds() {
            VoxelShape shape = state().getShape(level, pos);
            return (shape.isEmpty() ? new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0) : shape.bounds()).move(pos);
        }

        @Override
        Vec3 middle() {
            return bounds().getCenter();
        }

        @Override
        float size() {
            AABB box = bounds();
            return MarkShow.bodySize(Math.max(box.getXsize(), box.getZsize()), box.getYsize());
        }

        @Override
        public void draw(PoseStack pose, Vec3 camera, MultiBufferSource buffers) {
            Minecraft minecraft = Minecraft.getInstance();
            BlockState state = state();
            Vec3 at = Vec3.atLowerCornerOf(pos).subtract(camera);
            pose.translate(at.x, at.y, at.z);
            BlockEntity own = level.getBlockEntity(pos);
            BlockEntityRenderer<BlockEntity> renderer = own == null ? null : minecraft.getBlockEntityRenderDispatcher().getRenderer(own);
            // the block alone, not what a beacon sends up from it
            if (renderer != null && !(state.getRenderShape() == RenderShape.MODEL && renderer.shouldRenderOffScreen(own))) {
                pose.pushPose();
                renderer.render(own, minecraft.getTimer().getGameTimeDeltaPartialTick(false), pose, buffers,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
            if (state.getRenderShape() == RenderShape.MODEL) {
                Vec3 off = state.getOffset(level, pos);
                pose.translate(off.x, off.y, off.z);
                minecraft.getBlockRenderer().renderSingleBlock(state, pose, buffers, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, level.getModelData(pos), null);
            }
        }

        @Override
        void queue(EntityMaskPostEffect effect) {
            effect.queue(this, this, BendFx.reach(0.0F));
        }

        @Override
        void draw(EntityMaskCompositeContext context) {
            draw(context, true);
        }
    }

    // ---------------------------------------------------------------------------------------------- erased bodies

    /** One erased body: as it was seen in its first frame, a layer of its own from the next one on. */
    public static final class Erased extends BendFx.Bent implements MaskSubject {
        /** A body first seen later than this has begun to go: it is not shown whole once more, to be taken. */
        private static final double TAKEN_BY_TICKS = 2.0;
        /** How far a Stand's blow reaches out of its box. */
        private static final double STAND_ARM_BLOCKS = 1.0;

        private final LastPicture picture;
        private final float seed;
        private final float size;
        private final long start;
        private final BodyLayer layer = new BodyLayer();
        private double now;
        /** Of the frame, as {@link #now}. */
        private Frustum frustum;
        private boolean queued;
        /** When its layer was taken, and how far ahead its middle was then, in blocks. */
        private double taken;
        private float takenAhead;

        private Erased(LastPicture picture, float seed, float size, long start) {
            this.picture = picture;
            this.seed = seed;
            this.size = size;
            this.start = start;
        }

        /** Whether its copy has to be drawn in the world in this frame, asked after BendFx.queue. */
        public boolean isInTheWorld() {
            return !layer.isTaken();
        }

        /**
         * The size of that copy, 1 to 0: whole while it is taken, and closing by itself where it cannot be bent.
         *
         * @param now FxClock ticks with the partial tick
         */
        public float copySize(double now) {
            return queued ? 1.0F : PetalShow.left(now - start);
        }

        private boolean appears(Frustum frustum, double now) {
            this.now = now;
            this.frustum = frustum;
            double age = now - start;
            return age >= 0.0 && age < PetalShow.VANISH_TICKS && (layer.isTaken() || age < TAKEN_BY_TICKS)
                    && frustum.isVisible(picture.bounds());
        }

        /** Its show begins when its layer is there, from the whole body, and ends with the others' whenever that was. */
        private double shown() {
            return PetalShow.caughtUp(now - start, taken - start);
        }

        @Override
        boolean isToBeTaken() {
            return !layer.isTaken();
        }

        @Override
        void waits() {
            queued = true;
        }

        @Override
        double distance() {
            return picture.middle().distanceTo(BendView.eye());
        }

        @Override
        float size() {
            return size;
        }

        /** Nothing of it is left in the world: it cannot be left out any more. */
        @Override
        boolean goesOn() {
            return layer.isTaken();
        }

        @Override
        public AABB bounds() {
            return picture.bounds();
        }

        @Override
        void queue(EntityMaskPostEffect effect) {
            queued = layer.isTaken() && !isBehindAStand() ? effect.queueOverStands(this, this, BendFx.reach(0.0F))
                    : effect.queue(this, this, BendFx.reach(0.0F));
        }

        /** Whether a Stand nearer than it stands so close to the line of sight that some of it may be seen before it. */
        private boolean isBehindAStand() {
            Vec3 eye = BendView.eye();
            Vec3 middle = picture.middle();
            AABB box = picture.bounds();
            double room = 0.5 * Math.max(box.getYsize(), Math.max(box.getXsize(), box.getZsize())) + STAND_ARM_BLOCKS;
            Camera view = Minecraft.getInstance().gameRenderer.getMainCamera();
            for (StandEntity stand : Minecraft.getInstance().level.getEntitiesOfClass(StandEntity.class,
                    new AABB(eye, middle).inflate(room))) {
                // one's own waits behind one's shoulder, next to the eye; and the one one looks out of is not drawn
                if (!frustum.isVisible(stand.getBoundingBox()) || !view.isDetached() && stand == view.getEntity()) {
                    continue;
                }
                AABB near = stand.getBoundingBox().inflate(room);
                if (stand.getBoundingBox().getCenter().distanceToSqr(eye) < middle.distanceToSqr(eye)
                        && (near.contains(eye) || near.clip(eye, middle).isPresent())) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void draw(PoseStack pose, Vec3 camera, MultiBufferSource buffers) {
            if (!layer.isTaken()) {
                picture.draw(camera, buffers);
                return;
            }
            // as large as the layer can become when it turns, and with room to spare no larger than it still is as it closes
            Camera view = Minecraft.getInstance().gameRenderer.getMainCamera();
            float closing = (float) Math.hypot(layer.wide(), layer.high()) * (1.0F - 0.9F * PetalShow.closed(shown()));
            float half = Math.min(Math.max(layer.wide(), layer.high()), closing);
            Vector3f middle = picture.middle().subtract(camera).toVector3f();
            Vector3f across = new Vector3f(view.getLeftVector()).mul(half);
            Vector3f up = new Vector3f(view.getUpVector()).mul(half);
            VertexConsumer plane = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
            corner(plane, pose, new Vector3f(middle).add(across).sub(up));
            corner(plane, pose, new Vector3f(middle).sub(across).sub(up));
            corner(plane, pose, new Vector3f(middle).sub(across).add(up));
            corner(plane, pose, new Vector3f(middle).add(across).add(up));
        }

        private static void corner(VertexConsumer into, PoseStack pose, Vector3f at) {
            into.addVertex(pose.last(), at.x, at.y, at.z).setColor(-1).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        }

        @Override
        void draw(EntityMaskCompositeContext context) {
            BendView.Spot middle = BendView.spot(BendView.fromEye(picture.middle()));
            if (!middle.isAhead()) {
                return;
            }
            if (!layer.isTaken()) {
                take(context, middle, false, layer);
                taken = now;
                takenAhead = middle.ahead();
                return;
            }
            // with Fabulous graphics the Stand before it is in the depth of the copied picture alone
            context.copyScene();
            petals(context, layer, middle, middle.ahead() - takenAhead, size, PetalShow.turned(shown()), PetalShow.closed(shown()), seed);
        }
    }

    // ---------------------------------------------------------------------------------------------- the picture

    private static void take(EntityMaskCompositeContext context, BendView.Spot middle, boolean mayBeGone, BodyLayer into) {
        context.copyScene();
        EntityMaskCompositeContext.Sources from = context.sources();
        BendField.Body body = BendFx.body(from, middle, mayBeGone);
        RealFxGl.saving(() -> BendFx.FIELD.layer(body, from.sceneColor(), into, BendView.rays(), PixelFx.fronts()));
    }

    /** {@code farther}: than the body was when its layer was taken, in blocks. */
    private static void petals(EntityMaskCompositeContext context, BodyLayer layer, BendView.Spot middle, float farther, float size,
            float turned, float closed, float seed) {
        ShaderInstance shader = program;
        if (shader == null) {
            return;
        }
        context.draw(shader, (active, its) -> {
            active.setSampler("uLayer", layer.colour());
            active.setSampler("uLies", layer.lies());
            BendView.set(active, "uHidden", BendField.HIDES_BLOCKS, BendField.HIDES_PER_BLOCK);
            BendView.set(active, "uMiddle", middle.pixelX(its.sourceWidth()), middle.pixelY(its.sourceHeight()));
            BendView.set(active, "uBlockPixels", middle.blockPixels(its.sourceHeight()));
            BendView.set(active, "uLayerMiddle", layer.middleX(), layer.middleY());
            BendView.set(active, "uLayerBlockPixels", layer.blockPixels());
            BendView.set(active, "uLayerUsed", layer.usedWide(), layer.usedHigh());
            BendView.set(active, "uFartherBlocks", farther);
            BendView.set(active, "uExtent", layer.wide(), layer.high());
            BendView.set(active, "uSize", size);
            BendView.set(active, "uTurned", turned);
            BendView.set(active, "uClosed", closed);
            BendView.set(active, "uSeed", seed);
        });
    }
}
