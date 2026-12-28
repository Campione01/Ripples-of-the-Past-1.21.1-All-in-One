package rotp.addons.twoh.client.selfoverwrite;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwritePlaces.Eyes;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteShows.Show;

/** The light of the acts in squares, for whoever has the realistic skill effects off. */
@OnlyIn(Dist.CLIENT)
public final class SelfOverwriteClassicLight {
    private SelfOverwriteClassicLight() {}

    /** Takes the star at each write: a number of its own, where it is in the world, ticks since the write, its scale. */
    public interface Stars {
        void star(long seed, Vec3 at, float age, float scale);
    }

    private static Eyes eyes(Camera camera, Matrix4f projection) {
        Vec3 right = SelfOverwriteLightItem.vec(camera.getLeftVector()).reverse();
        Vec3 up = SelfOverwriteLightItem.vec(camera.getUpVector());
        return new Eyes(camera.getPosition(), right, up, SelfOverwriteLightItem.vec(camera.getLookVector()),
                Eyes.handToWorld(1.0 / projection.m11(), SelfOverwriteHand.halfFovTangent()));
    }

    /** The stars of the writes that are to be seen in this frame; at any stage of it. */
    public static void stars(ClientLevel level, Camera camera, Matrix4f projection, float partialTick, Stars stars) {
        if (!SelfOverwriteShows.any()) {
            return;
        }
        Eyes eyes = eyes(camera, projection);
        for (Show show : SelfOverwriteShows.all()) {
            SelfOverwriteScene scene = SelfOverwriteScene.of(show, level, eyes, partialTick);
            if (scene != null && scene.starSize() > 0.0 && show.moment().sinceWrite() >= 0.0F) {
                stars.star(show.seed(), eyes.at().lerp(scene.starAt(eyes.at()), scene.nearness()), show.moment().sinceWrite(),
                        (float) (SelfOverwriteLight.STAR_SCALE * scene.starSize() * scene.nearness()));
            }
        }
    }

    /** AFTER_PARTICLES, into the frame's translucent type, which stays open. */
    public static void draw(FxDraw.Ctx ctx, ClientLevel level, Camera camera, Matrix4f projection, float partialTick) {
        if (!SelfOverwriteShows.any()) {
            return;
        }
        Eyes eyes = eyes(camera, projection);
        VertexConsumer out = ctx.translucent();
        SquareSink.Squares square = (x, y, z, half, rgb, alpha) ->
                FxDraw.squareAt(out, ctx, x, y, z, half, FxDraw.argb(rgb, alpha));
        SquareSink world = new SquareSink(square, SquareSink.LINE_TEXEL_BLOCKS);
        SquareSink own = new SquareSink(square, SquareSink.OWN_EYES_TEXEL_BLOCKS);
        for (Show show : SelfOverwriteShows.all()) {
            SelfOverwriteScene scene = SelfOverwriteScene.of(show, level, eyes, partialTick);
            if (scene != null) {
                scene.draw(scene.ownEyes() ? NearSink.before(own, eyes.at()) : world);
            }
        }
    }
}
