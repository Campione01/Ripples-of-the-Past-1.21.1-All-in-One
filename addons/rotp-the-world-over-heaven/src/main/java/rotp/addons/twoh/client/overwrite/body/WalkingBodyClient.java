package rotp.addons.twoh.client.overwrite.body;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.addons.twoh.overwrite.conversion.body.BodyMining;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForms;
import rotp.core.client.util.functions.ClientUtil;

/** What the bearer of a walking block or portal sees of itself, and the edges, the sparks and the hum of one for everybody near it. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class WalkingBodyClient {
    /** The game's own swirl at the very start of a journey (Gui.renderPortalOverlay). */
    private static final float FAINTEST_VEIL = 0.2F;
    /** As dark as the edges of a block of the world under the cursor (LevelRenderer.renderHitOutline). */
    private static final float EDGE_ALPHA = 0.4F;

    private WalkingBodyClient() {}

    @SubscribeEvent
    public static void registerVeil(RegisterGuiLayersEvent event) {
        event.registerBelow(VanillaGuiLayers.CAMERA_OVERLAYS, TheWorldOverHeavenAddon.id("walking_block"), WalkingBodyClient::drawVeil);
    }

    /** Who looks out of a nether portal sees it only as a veil over the world. */
    private static void drawVeil(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.options.getCameraType().isFirstPerson() || !(minecraft.getCameraEntity() instanceof LivingEntity bearer)
                || !WalkingBodyRenderer.replaces(bearer) || !isAroundEyes(bearer)) return;
        WalkingForm form = WalkingForms.of(bearer);
        if (!form.isPortal()) return;
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        graphics.setColor(1, 1, 1, FAINTEST_VEIL);
        graphics.blit(0, 0, -90, graphics.guiWidth(), graphics.guiHeight(),
                minecraft.getBlockRenderer().getBlockModelShaper().getParticleIcon(form.block()));
        graphics.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** Whether its eyes are in the middle of its own block, so that it would see that from within and nothing else. */
    private static boolean isAroundEyes(LivingEntity bearer) {
        PortalForm portal = PortalForms.of(bearer);
        if (portal != null) return portal.kind() == PortalForm.Kind.NETHER && bearer.getEyeHeight() < portal.space().top();
        BlockState block = Walkers.shown(bearer).block();
        if (block.getBlock() instanceof BaseFireBlock || !block.getFluidState().isEmpty()) return true;
        VoxelShape shape = block.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return !shape.isEmpty() && shape.bounds().contains(0.5, bearer.getEyeHeight(), 0.5);
    }

    /** In first person the game does not draw the viewer: what is not all around its eyes is drawn here, before the game empties its buffers. */
    @SubscribeEvent
    public static void drawOwnBlock(RenderLevelStageEvent event) {
        Camera camera = event.getCamera();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || camera.isDetached()
                || !(camera.getEntity() instanceof LivingEntity bearer) || bearer.isSleeping()
                || !WalkingBodyRenderer.replaces(bearer) || isAroundEyes(bearer)) return;
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = ClientUtil.partialTick(bearer);
        Vec3 feet = bearer.getPosition(partialTick).subtract(camera.getPosition());
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(feet.x, feet.y, feet.z);
        WalkingBodyRenderer.draw(bearer, Mth.rotLerp(partialTick, bearer.yRotO, bearer.getYRot()), partialTick, pose,
                minecraft.renderBuffers().bufferSource(), minecraft.getEntityRenderDispatcher().getPackedLightCoords(bearer, partialTick), true);
        pose.popPose();
    }

    /** The edges of the walking block under the cursor, as the game draws those of its own blocks. */
    @SubscribeEvent
    public static void drawEdges(RenderHighlightEvent.Entity event) {
        WalkingBody body = Walkers.bodyOf(event.getTarget().getEntity());
        if (body == null || !BodyMining.isMinable(body.block()) || Minecraft.getInstance().options.hideGui) return;
        Vec3 corner = body.feet(ClientUtil.partialTick(body.being())).subtract(event.getCamera().getPosition())
                .subtract(0.5, 0, 0.5);
        PoseStack.Pose pose = event.getPoseStack().last();
        VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        for (Part part : body.parts()) {
            Vec3 at = corner.add(Vec3.atLowerCornerOf(part.pos()));
            part.state().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).forAllEdges((fromX, fromY, fromZ, toX, toY, toZ) -> {
                Vec3 along = new Vec3(toX - fromX, toY - fromY, toZ - fromZ).normalize();
                for (Vec3 end : new Vec3[] {new Vec3(fromX, fromY, fromZ), new Vec3(toX, toY, toZ)}) {
                    lines.addVertex(pose, end.add(at).toVector3f()).setColor(0, 0, 0, EDGE_ALPHA)
                            .setNormal(pose, (float) along.x, (float) along.y, (float) along.z);
                }
            });
        }
    }

    /** Only its own hands: while it looks through its Stand, the hands in the picture are the Stand's. */
    @SubscribeEvent
    public static void hideHand(RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getCameraEntity() == minecraft.player && ownBlock() != null) event.setCanceled(true);
    }

    /** A block has neither health nor breath. */
    @SubscribeEvent
    public static void hideHearts(RenderGuiLayerEvent.Pre event) {
        if ((event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH) || event.getName().equals(VanillaGuiLayers.AIR_LEVEL))
                && ownBlock() != null) event.setCanceled(true);
    }

    /** What the player of this client is while he walks about as a block or a portal, else null. */
    @Nullable
    public static BlockState ownBlock() {
        Minecraft minecraft = Minecraft.getInstance();
        WalkingForm form = minecraft.player == null ? null : WalkingForms.of(minecraft.player);
        return form == null ? null : form.block();
    }

    @SubscribeEvent
    public static void animate(EntityTickEvent.Post event) {
        Level level = event.getEntity().level();
        if (!level.isClientSide || !(event.getEntity() instanceof LivingEntity bearer) || !WalkingBodyRenderer.replaces(bearer)
                || !bearer.isAlive() || bearer.isInvisible()) return;
        PortalForm portal = PortalForms.of(bearer);
        if (portal != null) {
            BlockState state = portal.kind().state();
            for (Vec3 cell : portal.cells(bearer.position(), bearer.getYRot())) {
                if (BodyParticles.areDue(level, cell)) state.getBlock().animateTick(state, level, BlockPos.containing(cell), level.random);
            }
            return;
        }
        WalkingBody body = Walkers.bodyOf(bearer);
        if (body != null && !body.isDrawnByWorld()) BodyPicture.of(body).tick(bearer, body.feet(1));
    }

    /**
     * What this client puts into a cell of its world for this block of the server: where its own player has settled only the light
     * of that. It would hold him fast, and he could neither look nor reach out of it.
     */
    public static BlockState aroundItself(ClientLevel level, BlockPos pos, BlockState block) {
        LocalPlayer player = Minecraft.getInstance().player;
        WalkingForm form = player == null || player.level() != level ? null : WalkingForms.of(player);
        if (form == null || !form.cells().contains(pos)) return block;
        int light = block.getLightEmission(level, pos);
        return light == 0 ? Blocks.AIR.defaultBlockState() : Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, light);
    }

    /** The block may have been there before he heard that it is his, and a chunk that comes whole brings it along. */
    @SubscribeEvent
    public static void clearOwnCells(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        WalkingForm form = minecraft.player == null ? null : WalkingForms.of(minecraft.player);
        if (form == null || form.settled() == null) return;
        for (BlockPos cell : form.cells()) {
            BlockState block = minecraft.level.getBlockState(cell);
            if (aroundItself(minecraft.level, cell, block) != block) {
                minecraft.level.setServerVerifiedBlockState(cell, block, Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelLeft(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) BodyPicture.forgetAll();
    }
}
