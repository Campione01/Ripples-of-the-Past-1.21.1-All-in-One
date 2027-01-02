package rotp.addons.oasis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.ground.OwnGround;
import rotp.addons.oasis.ground.Sunken;
import rotp.core.api.client.render.WorldRenderBuffers;

/** What one sees with one's eyes in the ground: brown, and the nearest blocks just to be made out. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID, value = Dist.CLIENT)
public final class InGroundView {
    private static final int BROWN = 0x5C3E24;
    private static final float FOG_FAR_BLOCKS = 6;
    /** The hollow the view has to itself, and how far beyond it blocks are drawn. */
    private static final double HOLLOW_BLOCKS = 2.6;
    private static final int DRAWN_BLOCKS = 5;
    /** So near to his eyes the camera sees his head from inside. */
    private static final double IN_HEAD_BLOCKS = 0.75;

    private static boolean inWorld;

    private InGroundView() {}

    private static boolean eyesInGround() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!OwnGround.isBusy() || player == null || minecraft.level == null || !(Sunken.find(player) instanceof Sunken sunken)) {
            return false;
        }
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        BlockPos at = BlockPos.containing(camera);
        // Whose eyes are only just under may stand in a path or a slab, and the camera behind him may stick out of the ground.
        return minecraft.level.getBlockState(at).isSolidRender(minecraft.level, at)
                || sunken.eyesUnder() && player.getEyePosition().distanceToSqr(camera) < IN_HEAD_BLOCKS * IN_HEAD_BLOCKS;
    }

    // While the world draws its figures, and not a menu.
    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            inWorld = true;
        }
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            inWorld = false;
        }
    }

    // The ground leaves the camera behind him no room and keeps it in his head, which would fill the picture from inside.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onOwnBody(RenderPlayerEvent.Pre event) {
        if (inWorld && event.getEntity() == Minecraft.getInstance().player && eyesInGround()
                && event.getEntity().getEyePosition(event.getPartialTick()).distanceToSqr(
                        Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < IN_HEAD_BLOCKS * IN_HEAD_BLOCKS) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (eyesInGround()) {
            event.setRed((BROWN >> 16 & 255) / 255F);
            event.setGreen((BROWN >> 8 & 255) / 255F);
            event.setBlue((BROWN & 255) / 255F);
        }
    }

    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog event) {
        if (eyesInGround()) {
            event.setNearPlaneDistance(0);
            event.setFarPlaneDistance(FOG_FAR_BLOCKS);
            // Only a cancelled event is heeded.
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onBlockOverlay(RenderBlockScreenEffectEvent event) {
        if (event.getOverlayType() == RenderBlockScreenEffectEvent.OverlayType.BLOCK && Sunken.find(event.getPlayer()) != null) {
            event.setCanceled(true);
        }
    }

    // The game draws no face between two full blocks, so the walls of the hollow are drawn here.
    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (!WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_ENTITIES) || !eyesInGround()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        Vec3 camera = event.getCamera().getPosition();
        BlockPos middle = BlockPos.containing(camera);
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = WorldRenderBuffers.ordered(minecraft.renderBuffers().bufferSource());
        RenderType walls = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
        VertexConsumer to = buffers.getBuffer(walls);
        for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-DRAWN_BLOCKS, -DRAWN_BLOCKS, -DRAWN_BLOCKS),
                middle.offset(DRAWN_BLOCKS, DRAWN_BLOCKS, DRAWN_BLOCKS))) {
            BlockState state = level.getBlockState(pos);
            if (hollow(pos, camera) || !state.isSolidRender(level, pos)) {
                continue;
            }
            BakedModel model = null;
            for (Direction side : Direction.values()) {
                if (!hollow(pos.relative(side), camera)) {
                    continue;
                }
                if (model == null) {
                    model = minecraft.getBlockRenderer().getBlockModel(state);
                    poseStack.pushPose();
                    poseStack.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
                }
                for (BakedQuad quad : model.getQuads(state, side, RandomSource.create(state.getSeed(pos)))) {
                    int tint = quad.isTinted() ? minecraft.getBlockColors().getColor(state, level, pos, quad.getTintIndex()) : -1;
                    to.putBulkData(poseStack.last(), quad, (tint >> 16 & 255) / 255F, (tint >> 8 & 255) / 255F, (tint & 255) / 255F, 1,
                            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                }
            }
            if (model != null) {
                poseStack.popPose();
            }
        }
        buffers.endBatch(walls);
    }

    private static boolean hollow(BlockPos pos, Vec3 camera) {
        return Vec3.atCenterOf(pos).distanceToSqr(camera) < HOLLOW_BLOCKS * HOLLOW_BLOCKS;
    }
}
