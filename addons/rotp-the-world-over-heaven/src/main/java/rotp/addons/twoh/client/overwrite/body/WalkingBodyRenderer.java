package rotp.addons.twoh.client.overwrite.body;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;
import rotp.addons.twoh.client.overwrite.portal.WalkingPortalRenderer;
import rotp.addons.twoh.overwrite.conversion.body.BodyShape;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;

/** A being that walks about as a block looks like that block, which the game's own renderers draw, so that shader packs show it as they show those. */
public final class WalkingBodyRenderer {
    /** A bed lies a whole block out of the box of its bearer. */
    private static final double DRAWN_BESIDE_BLOCKS = 1;

    private WalkingBodyRenderer() {}

    /** Whether nothing of this entity's own body, name, shadow and flames is to be seen. A look put on it later lies over the block. */
    public static boolean replaces(Entity entity) {
        return WalkingForms.of(entity) != null && !entity.isSpectator() && !LookRenderer.replaces(entity);
    }

    public static boolean isInView(Entity bearer, Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        if (WalkingForms.of(bearer).isPortal()) return WalkingPortalRenderer.isInView(bearer, frustum, cameraX, cameraY, cameraZ);
        return bearer.shouldRender(cameraX, cameraY, cameraZ) && frustum.isVisible(bearer.getBoundingBox().inflate(DRAWN_BESIDE_BLOCKS));
    }

    /**
     * Draws the block of this bearer with its feet at the origin of the pose. One that has died is a broken block.
     *
     * @param yaw     where the bearer looks, in degrees
     * @param light   the packed light at the bearer
     * @param inWorld false for its picture on a screen
     */
    public static void draw(Entity bearer, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
            boolean inWorld) {
        Minecraft minecraft = Minecraft.getInstance();
        WalkingForm form = WalkingForms.of(bearer);
        if (!(bearer instanceof LivingEntity being) || !being.isAlive()
                || minecraft.player != null && being.isInvisibleTo(minecraft.player)) return;
        if (form.isPortal()) {
            WalkingPortalRenderer.draw(being, yaw, pose, buffers, light);
        }
        else if (inWorld) {
            WalkingBody body = Walkers.shown(being);
            // The world draws the block of a settled one, but not the glow around it.
            if (body.isDrawnByWorld() && !(buffers instanceof OutlineBufferSource)) return;
            Vec3 aside = body.feet(partialTick).subtract(being.getPosition(partialTick));
            pose.pushPose();
            pose.translate(aside.x, aside.y, aside.z);
            BodyPicture.of(body).draw(being, pose, buffers, partialTick);
            pose.popPose();
        }
        else {
            drawOnScreen(being, form.block(), pose, buffers, light);
        }
        if (inWorld && minecraft.getEntityRenderDispatcher().shouldRenderHitBoxes() && !minecraft.showOnlyReducedInfo()) {
            LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), being.getBoundingBox().move(being.position().reverse()),
                    1, 1, 1, 1);
        }
    }

    /**
     * Draws only the block with its feet at the origin of the pose, for an effect that shows this bearer once more: also when the
     * world draws it where it stands, and when it is broken by now.
     *
     * @param yaw   where the bearer looks, in degrees
     * @param light the packed light at the bearer
     */
    public static void drawBare(LivingEntity being, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && being.isInvisibleTo(minecraft.player)) return;
        if (WalkingForms.of(being).isPortal()) WalkingPortalRenderer.draw(being, yaw, pose, buffers, light);
        else BodyPicture.of(Walkers.shown(being)).draw(being, pose, buffers, partialTick);
    }

    /**
     * Draws a block for a being that is none and only looks like it: as large and as bright as one that walks about, turning
     * with the being like that, its feet at the origin of the pose. Whether the being is to be seen at all is the caller's to ask.
     *
     * @param look    the block; not a portal
     * @param light   packed, for a screen; in the world each cell of the block has the light of its own place
     * @param inWorld false for its picture on a screen
     */
    public static void drawAs(LivingEntity being, BlockState look, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
            boolean inWorld) {
        if (inWorld) BodyPicture.of(being, look).draw(being, pose, buffers, partialTick);
        else drawOnScreen(being, look, pose, buffers, light);
    }

    /** Once in every client tick of a being that is drawn by {@link #drawAs}: now and then a flame, some smoke, a crackle. */
    public static void animateAs(LivingEntity being, BlockState look) {
        BodyPicture.of(being, look).tick(being, being.position());
    }

    /** Whoever looks at a screen sees the front. */
    private static void drawOnScreen(LivingEntity being, BlockState block, PoseStack pose, MultiBufferSource buffers, int light) {
        BodyPicture.drawFlat(being.level(), being.blockPosition(), BodyShape.turned(block, Direction.NORTH), pose, buffers, light);
    }
}
