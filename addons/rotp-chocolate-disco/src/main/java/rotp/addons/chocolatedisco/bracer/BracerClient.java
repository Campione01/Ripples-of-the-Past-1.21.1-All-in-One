package rotp.addons.chocolatedisco.bracer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.MapItem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import rotp.addons.chocolatedisco.ChocolateDiscoAddon;
import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.client.ModEntityTypeRenderers;
import rotp.core.client.entityrender.ModelUtil;

public final class BracerClient {
    static final ResourceLocation ANIMATIONS = id("chocolate_disco");
    static final float HAND_SCALE = 0.84F;
    /** Pixels the arm's frame is raised over its wrist point, putting the cuff, or the pressing arm's end, on the point. */
    static final float CUFF_CENTER_Y = 7;
    static final float PRESS_CENTER_Y = 12;
    /** The far end of the arm's cube (pixels below its pivot). */
    static final float ARM_END = 10;
    /** AnimationUtils.bobModelPart at age 0: cos(0) * 0.05 + 0.05 rad. */
    static final float ARM_SWAY = 0.1F;

    private BracerClient() {}

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ChocolateDiscoAddon.MOD_ID, path);
    }

    public static void register(IEventBus bus) {
        bus.addListener(BracerClient::definitions);
        bus.addListener(BracerClient::layers);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BracerClient::renderHands);
        AddonPlayerAnimations.register(id("bracer"), BracerPose::playerAnimation);
    }

    private static void definitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(BracerModel.LAYER, BracerModel::createLayer);
    }

    private static void layers(EntityRenderersEvent.AddLayers event) {
        BracerModel model = new BracerModel(event.getEntityModels().bakeLayer(BracerModel.LAYER));
        for (var type : event.getEntityTypes()) {
            ModEntityTypeRenderers.castToHumanoid(event.getRenderer(type))
                    .ifPresent(renderer -> renderer.addLayer(new BracerLayer<>(renderer, model)));
        }
        for (var skin : event.getSkins()) {
            ModEntityTypeRenderers.castToHumanoid(event.getSkin(skin))
                    .ifPresent(renderer -> renderer.addLayer(new BracerLayer<>(renderer, model)));
        }
    }

    private static void renderHands(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (event.isCanceled() || mc.gameMode == null || mc.level == null || player == null
                || mc.getCameraEntity() != player || !mc.options.getCameraType().isFirstPerson()
                || player.isScoping() || player.isUsingItem()
                || (player.getMainHandItem().getItem() instanceof MapItem && player.getOffhandItem().isEmpty())
                || player.getOffhandItem().getItem() instanceof MapItem) {
            return;
        }
        BracerPose pose = BracerPose.sample(player, event.getPartialTick());
        boolean main = event.getHand() == InteractionHand.MAIN_HAND;
        if (pose == null || pose.lift() <= 0
                || main && (!pose.pressing() || !event.getItemStack().isEmpty())
                || !(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) {
            return;
        }
        // Vanilla never draws an empty off arm. Render the player's actual arm so the
        // sleeve and all first-person layers (including our cuff) share its transform.
        HumanoidArm arm = main ? player.getMainArm() : player.getMainArm().getOpposite();
        PoseStack stack = event.getPoseStack();
        stack.pushPose();
        try {
            placeHand(stack, main, arm, ModelUtil.isSlimModel(player), pose.lift(), pose.tap(), pose.keyIndex(),
                    pose.keyZ());
            if (arm == HumanoidArm.LEFT) {
                renderer.renderLeftHand(stack, event.getMultiBufferSource(), event.getPackedLight(), player);
            }
            else {
                renderer.renderRightHand(stack, event.getMultiBufferSource(), event.getPackedLight(), player);
            }
            if (main) {
                event.setCanceled(true);
            }
        }
        finally {
            stack.popPose();
        }
    }

    /**
     * Places one arm for renderHand: the cuff arm raised into view, or the other one pressing the selected cap. The
     * stack ends where renderHand hangs the arm from.
     */
    static void placeHand(PoseStack stack, boolean main, HumanoidArm arm, boolean slim, float raised, float tap,
            int keyIndex, float keyZ) {
        float side = arm == HumanoidArm.LEFT ? -1 : 1;
        float lift = raised * raised * (3 - 2 * raised);
        float bracerSide = main ? -side : side;
        float roll = bracerSide * (28 + 29 * lift);
        float tilt = 24 + 4 * tap;
        float wristX = bracerSide * (0.57F - 0.11F * lift);
        float wristY = -1.16F + 0.87F * lift;
        float centerX = side * (slim ? 5.5F : 6);
        if (!main) {
            stack.translate(wristX, wristY, -0.94F);
            armFrame(stack, roll, 180, tilt, centerX, CUFF_CENTER_Y);
            return;
        }
        float angle = side * (40 - 6 * tap);
        float twist = side * 24 * tap;
        float pitch = 12 - 10 * tap;
        // Touch the near edge of the selected cap (the plate's middle with none) with the hand's leading corner,
        // keeping the palm off the dial. Both points go through the transforms the two arms are drawn with, the
        // arms' rest included.
        HumanoidArm cuffArm = arm.getOpposite();
        PoseStack cuff = new PoseStack();
        armFrame(cuff, roll, 180, tilt, -centerX, CUFF_CENTER_Y);
        armRest(cuff, cuffArm);
        BracerLayer.toCuff(cuff, cuffArm, slim, false, true);
        BracerModel.toPlate(cuff, slim);
        Vector3f key = keyIndex < 0 ? point(cuff, 0, 0, keyZ - 0.4F)
                : point(cuff, BracerPose.keyX(keyIndex) + side * 0.7F, BracerPose.keyY(keyIndex), keyZ - 0.4F);
        PoseStack hand = new PoseStack();
        armFrame(hand, angle, 180 + twist, pitch, centerX, PRESS_CENTER_Y);
        armRest(hand, arm);
        Vector3f tip = point(hand, side, ARM_END, 2);
        // Approach from below and to the outside, then settle on the key at full travel.
        float reach = 1.5F * HAND_SCALE / 16 * (1 - tap);
        stack.translate(Mth.lerp(tap, side * 0.49F, wristX + key.x - tip.x + side * reach),
                Mth.lerp(tap, -0.47F, wristY + key.y - tip.y - reach),
                Mth.lerp(tap, -0.68F, -0.94F + key.z - tip.z));
        armFrame(stack, angle, 180 + twist, pitch, centerX, PRESS_CENTER_Y);
    }

    /** An arm's frame from its wrist point on: its turn, the hand scale, then the arm's middle on the point. */
    private static void armFrame(PoseStack stack, float roll, float yaw, float pitch, float centerX, float centerY) {
        stack.mulPose(Axis.ZP.rotationDegrees(roll));
        stack.mulPose(Axis.YP.rotationDegrees(yaw));
        stack.mulPose(Axis.XP.rotationDegrees(pitch));
        stack.scale(HAND_SCALE, HAND_SCALE, HAND_SCALE);
        stack.translate(centerX / 16, -centerY / 16, 0);
    }

    /**
     * Where renderHand draws the arm: its setupAnim at age 0 hangs it from (+-5, 2) and AnimationUtils.bobModelPart
     * swings it out by ARM_SWAY (the right arm +, the left -).
     */
    private static void armRest(PoseStack stack, HumanoidArm arm) {
        float outward = arm == HumanoidArm.LEFT ? 1 : -1;
        stack.translate(outward * 5 / 16, 2.0F / 16, 0);
        stack.mulPose(Axis.ZP.rotation(-outward * ARM_SWAY));
    }

    /** A model point (pixels) through a posed stack. */
    private static Vector3f point(PoseStack stack, float x, float y, float z) {
        return stack.last().pose().transformPosition(x / 16, y / 16, z / 16, new Vector3f());
    }
}
