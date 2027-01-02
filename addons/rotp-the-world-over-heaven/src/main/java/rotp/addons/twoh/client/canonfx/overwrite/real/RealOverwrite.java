package rotp.addons.twoh.client.canonfx.overwrite.real;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;
import rotp.addons.twoh.client.canonfx.bolt.real.FrameSink;
import rotp.addons.twoh.client.canonfx.hit.RealTrueHit;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.real.RealFxView;
import rotp.addons.twoh.client.mixin.env.EntityShadowAccess;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;
import rotp.addons.twoh.client.overwrite.fx.HeldItemStar;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.fx.Written;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteShows;
import rotp.addons.twoh.client.selfoverwrite.VioletSink;
import rotp.core.api.client.render.WorldRenderBuffers;

/**
 * The moment reality is overwritten, realistic. Whatever is written, the Stand's aura flares up on the one it is written on
 * ({@link AuraFlare}); over a block, and where a thing is taken away, runs a front of the same violet black. Which releases
 * run, and where, is {@link OwFx}'s; it leaves out the squares of what is drawn here. The nearest are drawn whole; what is
 * farther off in a crowd is made simpler and never left out. While someone overwrites themself their own view is twisted for
 * a moment, and what they hold and write on has its star before the hand. It also draws, last of all, the flames the lasting
 * effects have asked for ({@link AuraFlames}).
 */
@OnlyIn(Dist.CLIENT)
public final class RealOverwrite implements RealFxItem {
    public static final RealOverwrite INSTANCE = new RealOverwrite();
    /** By the budget's step: how many of the nearest have the whole flame, and how many have its darkness on the surfaces. */
    private static final int[] WHOLE_FLAMES = {4, 2};
    private static final int[] WHOLE_FEET = {12, 8};
    private static final ResourceLocation SHADOW_PICTURE = ResourceLocation.withDefaultNamespace("textures/misc/shadow.png");

    /** So many of the nearest changed blocks keep their old look before the front. */
    private static final int OLD_BLOCKS = 24;

    private final List<OldBlock> oldBlocks = new ArrayList<>();
    /** The write on the one who looks, in the frame being drawn: their hands are lit after it. */
    @Nullable private WrittenBody onViewer;
    /** Ticks since the viewer last overwrote themself, in the frame being drawn; negative without such a write. */
    private float sinceOwnWrite = -1.0F;

    private RealOverwrite() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.OVERWRITE;
    }

    @Override
    public boolean ready() {
        return true;
    }

    /** The last of all items: by now those before it have said in this frame where a flame is to stand. */
    @Override
    public boolean active() {
        return OwFx.anyWritten() || bends(OwFx.sinceOwnWrite(0.0F)) || HeldItemStar.any() || AuraFlames.any();
    }

    private static boolean bends(float since) {
        return since >= 0.0F && since < OverwritePasses.BEND_TICKS;
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return OverwritePasses.PROGRAMS;
    }

    @Override
    public void tick(ClientLevel level) {
        if (!active()) {
            BlockColours.clear();
            oldBlocks.clear();
        }
    }

    @Override
    public void clear() {
        BlockColours.clear();
        oldBlocks.clear();
        onViewer = null;
        AuraFlames.clear();
        sinceOwnWrite = -1.0F;
    }

    @Override
    public void hands() {
        if (onViewer != null) {
            RealFx.overHands(OverwritePasses.HAND, OverwritePasses.onHand(onViewer));
        }
        Minecraft mc = Minecraft.getInstance();
        if (bends(sinceOwnWrite) && mc.screen == null && mc.options.getCameraType().isFirstPerson()) {
            float amount = OverwritePasses.push(sinceOwnWrite) * mc.options.screenEffectScale().get().floatValue();
            if (amount > 0.0F) {
                RealFx.overFrame(OverwritePasses.BEND, OverwritePasses.bend(amount));
            }
        }
        if (HeldItemStar.any()) {
            RealFx.inFrontOfHands(RealOverwrite::starsOnHeldItems);
        }
    }

    /** The star that a written item has anywhere else, too, on what the viewer holds. */
    private static void starsOnHeldItems(RealFxFrame frame) {
        RealFxView view = frame.view();
        ElectricSink out = VioletSink.over(new FrameSink(frame));
        for (HeldItemStar.Star star : HeldItemStar.stars(frame.partial())) {
            Vec3 at = frame.camera().add(new Vec3(view.through(star.x(), star.y(), HeldItemStar.AHEAD)));
            RealTrueHit.hit(out, at, frame.camera(), axis(view.right()), axis(view.up()), HeldItemStar.SIZE, star.age(), star.seed());
        }
    }

    /** The old blocks before the front; {@link #collect} lays the front over them, by a depth that is copied right after this. */
    @Override
    public void solids(FxDraw.Ctx ctx, ClientLevel level, float partial) {
        MultiBufferSource source = ctx.buffers() instanceof MultiBufferSource.BufferSource shared ? WorldRenderBuffers.ordered(shared)
                : ctx.buffers();
        oldBlocks(new FxDraw.Ctx(source, ctx.pose(), ctx.camera(), ctx.left(), ctx.up(), ctx.glass()), level, partial, Written::age);
    }

    /**
     * The nearest old blocks, each as far as the front has not passed it. It needs nothing of the realistic step: while that
     * does not draw, the pixel pictures call it at the same stage, once a frame. Render thread.
     *
     * @param age the age in ticks at which a write's front is shown in this frame
     */
    public void oldBlocks(FxDraw.Ctx ctx, ClientLevel level, float partial, ToDoubleFunction<Written> age) {
        List<Written> changes = new ArrayList<>();
        for (Written written : OwFx.written(partial)) {
            if (written.block() != null && written.was() != null && becomes(written.was(), level.getBlockState(written.block()))) {
                changes.add(written);
            }
        }
        changes.sort(Comparator.comparingDouble(written -> written.feet().distanceToSqr(ctx.camera())));
        List<Written> near = changes.subList(0, Math.min(changes.size(), OLD_BLOCKS));
        oldBlocks.removeIf(old -> near.stream().noneMatch(written -> old.is(written.block(), written.seed())));
        Set<RenderType> used = new LinkedHashSet<>();
        for (Written written : near) {
            old(level, written).draw(ctx, (float) age.applyAsDouble(written), used);
        }
        if (ctx.buffers() instanceof MultiBufferSource.BufferSource buffers) {
            used.forEach(buffers::endBatch);
        }
    }

    /** Only what is still there afterwards: what has been erased is gone at once, as it is for everybody. */
    private static boolean becomes(BlockState was, BlockState now) {
        return now != was && !now.isAir() && !was.isAir();
    }

    private OldBlock old(ClientLevel level, Written written) {
        for (OldBlock old : oldBlocks) {
            if (old.is(written.block(), written.seed())) {
                return old;
            }
        }
        RealBlockChange.Change change = block(level, written, written.block(), written.was());
        OldBlock old = new OldBlock(level, written.block(), written.was(), written.seed(), change,
                new BlockFront(change, written.seenFrom().x, written.seenFrom().y, written.seenFrom().z));
        oldBlocks.add(old);
        return old;
    }

    @Override
    public void collect(RealFxFrame frame) {
        onViewer = null;
        sinceOwnWrite = OwFx.sinceOwnWrite(frame.partial());
        List<Written> all = new ArrayList<>(OwFx.written(frame.partial()));
        all.sort(Comparator.comparingDouble(written -> written.feet().distanceToSqr(frame.camera())));
        ElectricSink out = new FrameSink(frame);
        int step = frame.budget().step();
        for (int rank = 0; rank < all.size(); rank++) {
            Written written = all.get(rank);
            boolean foot = rank < WHOLE_FEET[step];
            // of the dust all, half or a quarter
            int share = rank < WHOLE_FLAMES[step] ? 1 : foot ? 2 : 4;
            if (written.flares()) {
                flare(frame, out, written, foot, rank < WHOLE_FLAMES[step], share);
            } else {
                change(frame, out, written, foot, share);
            }
        }
        AuraFlames.draw(frame);
    }

    private void flare(RealFxFrame frame, ElectricSink out, Written written, boolean foot, boolean whole, int share) {
        WrittenBody body = bodyOf(frame.level(), written);
        OwnView own = own(frame, written);
        if (own != null) {
            onViewer = body;
        }
        if (foot) {
            OverwritePasses.foot(frame.batch(), body, shadow(frame, written), own != null, frame.underPack());
        } else {
            lamp(frame, out, body);
        }
        // whatever the crowd: flares() has promised it
        AuraFlames.write(written.entityId(), body, own != null, whole);
        RealHealing.dust(out, body, own, eye(frame), (own != null ? RealHealing.OWN_DUST_COUNT : RealHealing.DUST_COUNT) / share);
    }

    /** Whether a write lets the flame of this body flare up in this frame ({@link AuraFlames#claimed}). */
    static boolean flares(int entityId, float partial) {
        for (Written written : OwFx.written(partial)) {
            if (written.flares() && !written.ownEyes() && written.entityId() == entityId) {
                return true;
            }
        }
        return false;
    }

    private static double[] eye(RealFxFrame frame) {
        return new double[] {frame.camera().x, frame.camera().y, frame.camera().z};
    }

    private static void change(RealFxFrame frame, ElectricSink out, Written written, boolean front, int share) {
        RealBlockChange.Change change = changeOf(frame.level(), written);
        if (front) {
            OverwritePasses.front(frame.batch(), change, written.seenFrom().x, written.seenFrom().y, written.seenFrom().z);
        }
        RealBlockChange.dust(out, change, RealBlockChange.DUST_COUNT / share);
    }

    /** In a crowd, in place of the darkness on the surfaces: one plain light at the chest, on the side of the viewer. */
    private static void lamp(RealFxFrame frame, ElectricSink out, WrittenBody body) {
        float strength = body.strength() * RealHealing.smooth(body.age() / 1.5F)
                * (1.0F - RealHealing.smooth((body.age() - 0.35F * RealHealing.TICKS) / (0.6F * RealHealing.TICKS)));
        Vec3 chest = new Vec3(body.x(), body.y() + 0.62 * body.height(), body.z());
        Vec3 toEye = frame.camera().subtract(chest).multiply(1.0, 0.0, 1.0).normalize();
        Vec3 at = chest.add(toEye.scale(0.9 * body.reach()));
        float[] c = WriteHues.VIOLET;
        out.light(at.x, at.y, at.z, c[0], c[1], c[2], 0.35F * strength, 0.5F * body.size(), 1.6F * body.reach());
    }

    /** What the flare of a write is worked out from, for one that {@link Written#flares}. Render thread. */
    public static WrittenBody bodyOf(ClientLevel level, Written written) {
        float flare = SelfOverwriteShows.flare(level.getEntity(written.entityId()));
        return new WrittenBody(written.feet().x, written.feet().y, written.feet().z, written.width(), written.height(),
                written.seed(), written.age(), written.share(), written.share() * (1.0F - flare));
    }

    /** As EntityRenderDispatcher draws it this frame; none in one's own view, and a shader pack has shadows of its own. */
    private static GroundShadow shadow(RealFxFrame frame, Written written) {
        Minecraft mc = Minecraft.getInstance();
        Entity entity = frame.level().getEntity(written.entityId());
        if (written.ownEyes() || frame.underPack() || entity == null || entity.isInvisible()
                || !mc.options.entityShadows().get()) {
            return GroundShadow.NONE;
        }
        EntityShadowAccess renderer = (EntityShadowAccess) mc.getEntityRenderDispatcher().getRenderer(entity);
        float radius = Math.min(renderer.twoh$shadowRadius(entity), GroundShadow.MOST_BLOCKS);
        float weight = (float) (1.0 - mc.getEntityRenderDispatcher().distanceToSqr(entity) / GroundShadow.GONE_AT_SQR)
                * renderer.twoh$shadowStrength();
        BlockPos at = BlockPos.containing(entity.getPosition(FxShapes.drawnTick(entity, frame.partial())).add(0.0, 1.0E-3, 0.0));
        int brightness = frame.level().getMaxLocalRawBrightness(at);
        if (radius <= 0.0F || weight <= 0.0F || brightness <= GroundShadow.DARK) {
            return GroundShadow.NONE;
        }
        return new GroundShadow(radius, weight, 0.5F * LightTexture.getBrightness(frame.level().dimensionType(), brightness),
                mc.getTextureManager().getTexture(SHADOW_PICTURE).getId());
    }

    @Nullable
    private static OwnView own(RealFxFrame frame, Written written) {
        if (!written.ownEyes()) {
            return null;
        }
        RealFxView view = frame.view();
        Vec3 eye = frame.camera();
        return new OwnView(eye.x, eye.y, eye.z, axis(view.right()), axis(view.up()), axis(view.fwd()));
    }

    private static double[] axis(Vector3f v) {
        return new double[] {v.x, v.y, v.z};
    }

    /**
     * What the front runs over, for a write that does not flare: the written block, or the thing that is taken away. The box may
     * grow while the new block has not come yet: asked for in every frame. Render thread.
     */
    public static RealBlockChange.Change changeOf(ClientLevel level, Written written) {
        return written.block() != null && written.was() != null ? block(level, written, written.block(), written.was()) : thing(written);
    }

    /** The box takes in both blocks, the old and the new, so that the front does not jump as the one gives way to the other. */
    private static RealBlockChange.Change block(ClientLevel level, Written written, BlockPos pos, BlockState was) {
        AABB old = bounds(was.getShape(level, pos));
        AABB there = bounds(level.getBlockState(pos).getShape(level, pos));
        AABB box = old == null ? there : there == null ? old : old.minmax(there);
        if (box == null) {
            box = new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);
        }
        boolean[] open = new boolean[6];
        for (Direction side : Direction.values()) {
            BlockPos beside = pos.relative(side);
            open[side.get3DDataValue()] = !level.getBlockState(beside).isSolidRender(level, beside);
        }
        return new RealBlockChange.Change(pos.getX() + box.minX, pos.getY() + box.minY, pos.getZ() + box.minZ, box.getXsize(),
                box.getYsize(), box.getZsize(), open, BlockColours.of(level, pos, was), written.seed(), written.age());
    }

    @Nullable
    private static AABB bounds(VoxelShape shape) {
        return shape.isEmpty() ? null : shape.bounds();
    }

    private static RealBlockChange.Change thing(Written written) {
        float w = written.width();
        Vec3 at = written.feet();
        return new RealBlockChange.Change(at.x - 0.5 * w, at.y, at.z - 0.5 * w, w, written.height(), w,
                new boolean[] {false, true, true, true, true, true}, WriteHues.INK, written.seed(), written.age());
    }
}
