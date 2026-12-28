package rotp.addons.twoh.client.overwrite.portal;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TheEndPortalBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;
import org.apache.commons.lang3.mutable.MutableBoolean;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForms;
import rotp.core.api.client.render.ClientRenderCompatibility;

/** A walking portal looks like its block, which the game's own renderers draw, so that shader packs show it as they show those. */
public final class WalkingPortalRenderer {
    private WalkingPortalRenderer() {}


    public static boolean isInView(Entity bearer, Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        return bearer.shouldRender(cameraX, cameraY, cameraZ)
                && frustum.isVisible(PortalForms.of(bearer).space().around(bearer.position(), bearer.getYRot()).inflate(0.5));
    }

    /**
     * Draws the portal of this bearer with its feet at the origin of the pose.
     *
     * @param yaw   where the bearer looks, in degrees
     * @param light the packed light at the bearer
     */
    public static void draw(Entity bearer, float yaw, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft minecraft = Minecraft.getInstance();
        PortalForm form = PortalForms.of(bearer);
        // The end portals of the world throw no shadow; a being would, since a shader pack asks for beings apart from blocks.
        if (form.kind() == PortalForm.Kind.END && ClientRenderCompatibility.isIrisShadowPass()) return;
        BlockState state = form.kind().state();
        int glow = LightTexture.pack(Math.max(LightTexture.block(light), state.getLightEmission(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)),
                LightTexture.sky(light));
        // A new one for each drawing, so that none is left that holds the level.
        TheEndPortalBlockEntity end = form.kind() == PortalForm.Kind.END ? endAtCamera(bearer.level(), state) : null;
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            pose.translate(-form.width() / 2.0, 0, -form.depth() / 2.0);
            for (BlockPos cell : BlockPos.betweenClosed(0, 0, 0, form.width() - 1, form.height() - 1, form.depth() - 1)) {
                pose.pushPose();
                try {
                    pose.translate(cell.getX(), cell.getY(), cell.getZ());
                    if (end != null) drawEnd(end, pose, buffers, glow);
                    else minecraft.getBlockRenderer().renderSingleBlock(state, pose, buffers, glow, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
                }
                finally {
                    pose.popPose();
                }
            }
        }
        finally {
            pose.popPose();
        }
    }

    private static TheEndPortalBlockEntity endAtCamera(Level level, BlockState state) {
        Camera camera = Minecraft.getInstance().getBlockEntityRenderDispatcher().camera;
        TheEndPortalBlockEntity end = new TheEndPortalBlockEntity(camera == null ? BlockPos.ZERO : camera.getBlockPosition(), state);
        end.setLevel(level);
        return end;
    }

    /**
     * Draws one block of an end portal by way of the game's dispatcher, from which a shader pack learns what block it is. That draws
     * only what lies near the camera, and in the light of its place: so the block is said to lie where the camera is, and keeps the
     * light of its bearer. Where the blocks of the world are hidden from a viewer it draws none, but beings are still to be seen
     * there: such a block is drawn without it.
     *
     * @param light packed
     */
    private static void drawEnd(TheEndPortalBlockEntity portal, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        MutableBoolean drawn = new MutableBoolean();
        if (dispatcher.camera != null) {
            dispatcher.render(portal, 0, pose, type -> {
                drawn.setTrue();
                return new VertexConsumerWrapper(buffers.getBuffer(type)) {
                    @Override
                    public VertexConsumer setUv2(int u, int v) {
                        parent.setLight(light);
                        return this;
                    }
                };
            });
        }
        if (drawn.isFalse()) dispatcher.getRenderer(portal).render(portal, 0, pose, buffers, light, OverlayTexture.NO_OVERLAY);
    }

    /** Its picture on a screen, 16 wide and 16 high, as the game shows it while a world loads. */
    public static void picture(GuiGraphics graphics, PortalForm.Kind kind, int x, int y) {
        if (kind == PortalForm.Kind.END) {
            graphics.fillRenderType(RenderType.endPortal(), x, y, x + 16, y + 16, 0);
            return;
        }
        RenderSystem.disableBlend();
        graphics.blit(x, y, 0, 16, 16, swirl());
    }

    private static TextureAtlasSprite swirl() {
        return Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(PortalForm.Kind.NETHER.state());
    }
}
