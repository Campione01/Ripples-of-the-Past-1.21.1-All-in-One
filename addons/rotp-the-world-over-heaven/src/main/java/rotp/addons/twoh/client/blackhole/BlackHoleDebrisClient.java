package rotp.addons.twoh.client.blackhole;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.twoh.net.BlackHoleDebrisPayload;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * The client side of the black hole's terrain debris (black_hole_debris v1): the decoded packets go into one
 * {@link BlackHoleDebrisView}, and each frame the pieces this camera may see are drawn as the blocks they were torn
 * from (their full block state: a log keeps its axis), tumbling by their own seed, lit by the world where they are.
 * Drawn with the opaque world, before the lens copies its depth, so a piece in front of the hole hides it as any block
 * would. Points (48 to 64 blocks) are small cubes of the same block.
 */
public final class BlackHoleDebrisClient {
    public static final BlackHoleDebrisView VIEW = new BlackHoleDebrisView();
    private static long ticks;

    private BlackHoleDebrisClient() {}

    /** The hooks' receiver: one decoded packet into the view. */
    public static void accept(BlackHoleDebrisPayload p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        VIEW.dimension(level.dimension().location().toString());
        BlackHoleDebrisView.Kind kind;
        double[] centre = null;
        List<BlackHoleDebrisView.Birth> births = new ArrayList<>();
        List<BlackHoleDebrisView.Fix> fixes = new ArrayList<>();
        List<Integer> removals = new ArrayList<>();
        int hints = 0;
        switch (p.body()) {
            case BlackHoleDebrisPayload.Snapshot s -> {
                kind = BlackHoleDebrisView.Kind.SNAPSHOT;
                Vec3 c = s.hole().center();
                centre = new double[] {c.x, c.y, c.z, s.hole().yaw(), s.hole().spin()};
                s.entries().forEach(e -> births.add(birth(e)));
            }
            case BlackHoleDebrisPayload.Delta d -> {
                kind = BlackHoleDebrisView.Kind.DELTA;
                d.spawned().forEach(e -> births.add(birth(e)));
                d.corrected().forEach(c -> fixes.add(new BlackHoleDebrisView.Fix(c.id(), sample(c.motion()), c.remaining())));
                d.removed().forEach(r -> removals.add(r.id()));
                hints = d.terrainHints();
            }
            case BlackHoleDebrisPayload.End e -> kind = BlackHoleDebrisView.Kind.END;
            case BlackHoleDebrisPayload.Detach e -> kind = BlackHoleDebrisView.Kind.DETACH;
        }
        VIEW.accept(p.dimension().toString(), p.holeId(), p.generation(), p.sequence(), p.frozen(), p.ending(), kind,
                centre, births, fixes, removals, hints, ticks);
    }

    private static BlackHoleDebrisView.Birth birth(BlackHoleDebrisPayload.Spawn e) {
        return new BlackHoleDebrisView.Birth(e.id(), e.state(), sample(e.motion()), e.sizeInBlocks(), e.rotationSeed(),
                e.lifetime(), e.remaining());
    }

    private static BlackHoleDebrisView.Sample sample(BlackHoleDebrisPayload.Motion m) {
        Vec3 o = m.offset();
        Vec3 v = m.velocity();
        return new BlackHoleDebrisView.Sample(o.x, o.y, o.z, v.x, v.y, v.z, m.frozen());
    }

    /** Whether the server streams debris to this client: the old swallow ring's block fragment then stays out. */
    public static boolean negotiated() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(BlackHoleDebrisPayload.TYPE);
    }

    public static void tick() {
        ticks++;
    }

    public static void reset() {
        VIEW.clear();
    }

    /** With the opaque world (RenderLevelStageEvent AFTER_BLOCK_ENTITIES), before the lens takes its depth copy. */
    public static void render(ClientLevel level, MultiBufferSource.BufferSource buffers, @Nullable PoseStack stack,
            Camera camera, float partial) {
        if (!VIEW.any()) {
            return;
        }
        VIEW.dimension(level.dimension().location().toString());
        Vec3 cam = camera.getPosition();
        PoseStack pose = stack == null ? new PoseStack() : stack;
        var blocks = Minecraft.getInstance().getBlockRenderer();
        for (BlackHoleDebrisView.Shown s : VIEW.visible(cam.x, cam.y, cam.z, ticks, partial)) {
            if (!(s.piece().state instanceof BlockState state)) {
                continue;
            }
            float size = s.detail() == BlackHoleDebrisView.Detail.SOLID ? s.piece().size : 0.12F;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(s.x(), s.y(), s.z()));
            pose.pushPose();
            pose.translate(s.x() - cam.x, s.y() - cam.y, s.z() - cam.z);
            pose.mulPose(tumble(s.piece().rotationSeed, (float) s.age()));
            pose.scale(size, size, size);
            pose.translate(-0.5, -0.5, -0.5);
            blocks.renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
        }
        // only the block sheets renderSingleBlock writes to: the stage's other batches stay as the game leaves them
        buffers.endBatch(Sheets.solidBlockSheet());
        buffers.endBatch(Sheets.cutoutBlockSheet());
        buffers.endBatch(Sheets.translucentCullBlockSheet());
    }

    /** The piece's own tumble: an axis and a rate from its seed, the same in every camera and after re-tracking. */
    static Quaternionf tumble(int seed, float age) {
        float ax = ((seed & 0xFF) - 127.5F);
        float ay = (((seed >>> 8) & 0xFF) - 127.5F);
        float az = (((seed >>> 16) & 0xFF) - 127.5F);
        Vector3f axis = new Vector3f(ax, ay, az);
        if (axis.lengthSquared() < 1.0E-4F) {
            axis.set(0.3F, 0.9F, 0.3F);
        }
        axis.normalize();
        float rate = 0.08F + ((seed >>> 24) & 0xFF) / 255.0F * 0.22F;
        float start = ((seed >>> 4) & 0x3FF) / 1023.0F * (float) (Math.PI * 2.0);
        return new Quaternionf().rotateAxis(start + rate * age, axis.x, axis.y, axis.z);
    }
}
