package rotp.addons.twoh.client.canonfx.bend;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.HeldClock;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.overwrite.fx.EraseFx;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;
import rotp.addons.twoh.client.overwrite.fx.StruckSurface;
import rotp.core.api.client.render.EntityMaskCompositeContext;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.shader.ModShaders;

/**
 * The show of a first mark (MarkShow), on its target and nowhere else. The server sends it to everyone who tracks the target,
 * with the point struck and a seed made for the event; a touch on a target that has a mark already sends nothing. Whoever sees
 * through the target's own eyes sees nothing of it, on their arm neither (owner, 2026-12-31). Client, render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class MarkFx {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** At most so many are remembered, the newest; how many are drawn is BendFx's. */
    private static final int CAP = 16;
    /** From where a blow without its author in sight is taken to come. */
    private static final double FROM_AFAR_BLOCKS = 3.0;
    /** Of the author's height and width: where the arm that strikes begins. */
    private static final double SHOULDER_HEIGHT = 0.75;
    private static final double SHOULDER_ASIDE = 0.6;

    /** One first mark. */
    private static final class Mark extends BendFx.Bent {
        final int targetId;
        final int authorId;
        final Vec3 named;
        final long seed;
        private final long start;
        /** A mark set in stopped time is seen by whoever sets it; one that time stops on stands still with its target. */
        private final HeldClock clock = new HeldClock(true);
        /** With the body's turn taken out. Measured as it is drawn first, null until then and for a body that draws nothing. */
        @Nullable private StruckSurface.Point struck;
        private boolean measured;
        @Nullable private DynamicTexture paths;
        private float pathsSize;
        private int parts;
        /** Of the frame being drawn. */
        private LivingEntity target;
        private float seconds;
        private Vector3f towardsAuthor = new Vector3f();

        private Mark(int targetId, int authorId, Vec3 named, long seed, long start) {
            this.targetId = targetId;
            this.authorId = authorId;
            this.named = named;
            this.seed = seed;
            this.start = start;
        }

        /** Since the touch. */
        float seconds(Entity target, double now) {
            return (float) (now - start - clock.stood(now, StoppedTime.holds(target))) / 20.0F;
        }

        @Override
        double distance() {
            return target.getBoundingBox().getCenter().distanceTo(BendView.eye());
        }

        @Override
        boolean isMark() {
            return true;
        }

        @Override
        float size() {
            return MarkShow.bodySize(target.getBbWidth(), target.getBbHeight());
        }

        @Override
        void queue(EntityMaskPostEffect effect) {
            effect.queue(target, this, BendFx.reach(MarkShow.AIR_BLOCKS));
        }

        @Override
        void draw(EntityMaskCompositeContext context) {
            MarkFx.draw(this, context);
        }

        private void close() {
            if (paths != null) {
                paths.close();
                paths = null;
            }
        }
    }

    private static final List<Mark> MARKS = new ArrayList<>();
    @Nullable private static ShaderInstance program;
    private static boolean measuringFailed;

    private MarkFx() {}

    static void loadShader(RegisterShadersEvent event) {
        ModShaders.loadPrivateTargetCoreShader(event, TheWorldOverHeavenAddon.id("bend_mark"), DefaultVertexFormat.POSITION_TEX,
                shader -> program = shader);
    }

    /** The server's event, which only a touch or a hit that sets a new mark sends (OverwriteMarks.commit). */
    public static void firstMark(ClientLevel level, int targetId, int authorId, Vec3 named, long seed) {
        for (int k = MARKS.size() - 1; k >= 0; k--) {
            if (MARKS.get(k).targetId == targetId) {
                MARKS.remove(k).close();
            }
        }
        if (MARKS.size() >= CAP) {
            MARKS.removeFirst().close();
        }
        MARKS.add(new Mark(targetId, authorId, named, seed, FxClock.ticks(level)));
    }

    static void tick(ClientLevel level) {
        if (MARKS.isEmpty()) {
            return;
        }
        long ticks = FxClock.ticks(level);
        for (int k = MARKS.size() - 1; k >= 0; k--) {
            Mark mark = MARKS.get(k);
            Entity target = level.getEntity(mark.targetId);
            if (target == null || mark.seconds(target, ticks) >= MarkShow.SECONDS || ticks < mark.start) {
                MARKS.remove(k).close();
            }
        }
    }

    static void clear() {
        MARKS.forEach(Mark::close);
        MARKS.clear();
    }

    /** How many play now. */
    static int active() {
        return MARKS.size();
    }

    static boolean isSeenFromInside(Entity target) {
        Minecraft minecraft = Minecraft.getInstance();
        return target == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
    }

    /** Those to draw in this frame. {@code now}: FxClock ticks with the partial tick. */
    static void collect(ClientLevel level, Frustum frustum, double now, float partialTick, List<BendFx.Bent> into) {
        if (program == null) {
            return;
        }
        Vec3 eye = BendView.eye();
        for (Mark mark : MARKS) {
            if (!(level.getEntity(mark.targetId) instanceof LivingEntity target) || isSeenFromInside(target)
                    || EraseFx.hides(target)
                    || !Minecraft.getInstance().getEntityRenderDispatcher().shouldRender(target, frustum, eye.x, eye.y, eye.z)) {
                continue;
            }
            float seconds = mark.seconds(target, now);
            if (seconds < 0.0F || seconds >= MarkShow.SECONDS) {
                continue;
            }
            if (!mark.measured) {
                mark.measured = true;
                measure(level, mark, target, partialTick);
            }
            if (mark.struck != null) {
                mark.target = target;
                mark.seconds = seconds;
                into.add(mark);
            }
        }
    }

    /** Where on the body as it is drawn the blow lands, and from which side the arm comes. */
    private static void measure(ClientLevel level, Mark mark, LivingEntity target, float partialTick) {
        Entity author = level.getEntity(mark.authorId) == target ? null : level.getEntity(mark.authorId);
        Vec3 from = author != null ? author.getEyePosition(FxShapes.drawnTick(author, partialTick))
                : mark.named.add(mark.named.subtract(target.getBoundingBox().getCenter()).multiply(1.0, 0.0, 1.0).normalize()
                        .scale(FROM_AFAR_BLOCKS));
        try {
            float drawn = FxShapes.drawnTick(target, partialTick);
            StruckSurface.Point struck = StruckSurface.of(target, drawn, from, mark.named);
            float turn = turn(target, drawn);
            mark.struck = struck != null ? new StruckSurface.Point(turned(struck.at(), turn), turned(struck.inwards(), turn)) : null;
            mark.towardsAuthor = (author != null ? shoulder(author, partialTick) : from).subtract(mark.named).toVector3f();
        } catch (RuntimeException failure) {
            if (!measuringFailed) {
                measuringFailed = true;
                LOGGER.warn("Could not find where a first mark struck {}; such marks are set without their show.", target.getType(), failure);
            }
        }
    }

    private static Vec3 shoulder(Entity author, float partialTick) {
        float drawn = FxShapes.drawnTick(author, partialTick);
        double aside = author.getBbWidth() * SHOULDER_ASIDE
                * (author instanceof LivingEntity living && living.getMainArm() == HumanoidArm.LEFT ? 1 : -1);
        float yaw = author.getViewYRot(drawn) * Mth.DEG_TO_RAD;
        return author.getPosition(drawn).add(Mth.cos(yaw) * aside, author.getBbHeight() * SHOULDER_HEIGHT, Mth.sin(yaw) * aside);
    }

    /** The turn of its body, in radians. */
    private static float turn(LivingEntity body, float partialTick) {
        return Mth.rotLerp(partialTick, body.yBodyRotO, body.yBodyRot) * Mth.DEG_TO_RAD;
    }

    /** Out of the world's axes into those of a body turned so. */
    private static Vector3f turned(Vector3f at, float turn) {
        float cos = Mth.cos(turn);
        float sin = Mth.sin(turn);
        return new Vector3f(at.x * cos + at.z * sin, at.y, at.z * cos - at.x * sin);
    }

    private static Vector3f turnedBack(Vector3f at, float turn) {
        return turned(at, -turn);
    }

    // ---------------------------------------------------------------------------------------------- the picture

    private static void draw(Mark mark, EntityMaskCompositeContext context) {
        ShaderInstance shader = program;
        if (shader == null || mark.struck == null) {
            return;
        }
        float drawn = context.partialTick();
        float turn = turn(mark.target, drawn);
        Vector3f struck = turnedBack(mark.struck.at(), turn).add(BendView.fromEye(mark.target.getPosition(drawn)));
        BendView.Spot at = BendView.spot(struck);
        if (!at.isAhead()) {
            return;
        }
        float size = mark.size();
        float seconds = mark.seconds;
        preparePaths(mark, size);
        context.copyScene();
        EntityMaskCompositeContext.Sources from = context.sources();
        BendField.Body body = BendFx.body(from, at, false);
        BendField.Field[] made = new BendField.Field[1];
        RealFxGl.saving(() -> made[0] = BendFx.FIELD.mark(body, size, seconds, (int) mark.seed));
        BendField.Field field = made[0];
        BendView.Spot author = BendView.spot(new Vector3f(mark.towardsAuthor).normalize(1.0E-3F).add(struck));
        float fistX = author.pixelX(from.width()) - body.originX();
        float fistY = author.pixelY(from.height()) - body.originY();
        float fist = Math.max((float) Math.hypot(fistX, fistY), 1.0E-6F);
        context.draw(shader, (active, its) -> {
            active.setSampler("uShift", BendFx.FIELD.shift());
            active.setSampler("uAir", BendFx.FIELD.air());
            active.setSampler("uPaths", mark.paths.getId());
            BendView.set(active);
            BendView.set(active, "uDepthRange", from.near(), from.nearOverFar());
            BendView.set(active, "uHidden", BendField.HIDES_BLOCKS, BendField.HIDES_PER_BLOCK);
            BendView.set(active, "uField", field.width(), field.height());
            BendView.set(active, "uFirst", body.left(), body.bottom());
            BendView.set(active, "uTexelPixels", field.texelPixels());
            BendView.set(active, "uTexelBlocks", field.texelBlocks());
            BendView.set(active, "uStruck", struck);
            BendView.set(active, "uBlow", turnedBack(mark.struck.inwards(), turn));
            BendView.set(active, "uStruckAt", new Vector3f(body.originX(), body.originY(), at.ahead()));
            BendView.set(active, "uBlockPixels", body.blockPixels());
            BendView.set(active, "uFist", fistX / fist, fistY / fist);
            BendView.set(active, "uSize", size);
            BendView.set(active, "uParts", mark.parts);
            BendView.set(active, "uReach", MarkShow.reach(seconds));
            BendView.set(active, "uOpened", MarkShow.opened(seconds));
            BendView.set(active, "uShade", MarkPaths.SHADE);
            BendView.set(active, "uSheetWidth", MarkPaths.SHEET_WIDTH_RADIANS);
            int arcTick = MarkShow.arcTick(seconds);
            BendView.set(active, "uSpark", MarkShow.spark(seconds));
            BendView.set(active, "uArcTick", arcTick);
            BendView.set(active, "uArcs", MarkPaths.arcCount(arcTick));
            BendView.set(active, "uInk", MarkShow.ink(seconds));
            BendView.set(active, "uSeconds", seconds);
            // as many bits of it as a float holds
            BendView.set(active, "uSeed", mark.seed & 0xFFFF);
        });
    }

    /** {@code size}: the body's; one that changes it meanwhile, by crouching for one, gets them anew. */
    private static void preparePaths(Mark mark, float size) {
        if (mark.paths != null && mark.pathsSize == size) {
            return;
        }
        mark.close();
        mark.pathsSize = size;
        List<MarkPaths.Part> parts = MarkPaths.crack(mark.seed, size);
        int[] texels = new MarkPaths.Sheet(mark.seed, parts).texels;
        mark.paths = new DynamicTexture(MarkPaths.Sheet.WIDTH, MarkPaths.Sheet.HEIGHT, true);
        for (int at = 0; at < texels.length; at++) {
            mark.paths.getPixels().setPixelRGBA(at % MarkPaths.Sheet.WIDTH, at / MarkPaths.Sheet.WIDTH, texels[at]);
        }
        mark.paths.upload();
        mark.parts = parts.size();
    }
}
