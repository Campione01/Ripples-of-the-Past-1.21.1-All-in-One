package rotp.addons.lonesomeme.client;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.lonesomeme.LonesomeEvents;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.lonesomeme.arm.ArmInputPayload;
import rotp.addons.lonesomeme.arm.RopeArmEntity;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.core.client.util.functions.ClientUtil;

/** Donor ClientEventHandler. */
@EventBusSubscriber(modid = LonesomeMeAddon.MOD_ID, value = Dist.CLIENT)
public final class LonesomeClientEvents {
    private static boolean lastAttackHeld;
    private static boolean lastUseHeld;
    @Nullable private static UUID lastArm;
    @Nullable private static HiddenArm hidden;

    private LonesomeClientEvents() {}

    private record HiddenArm(ModelPart arm, ModelPart sleeve, boolean armVisible, boolean sleeveVisible) {
        void restore() {
            arm.visible = armVisible;
            sleeve.visible = sleeveVisible;
        }
    }

    private static void restoreHidden() {
        HiddenArm stash = hidden;
        hidden = null;
        if (stash != null) stash.restore();
    }

    /** The held item of the detached arm is hidden by PlayerItemInHandLayerMixin, not by emptying the inventory slot. */
    public static boolean hidesMainHandItem(AbstractClientPlayer player) {
        return RopeArmEntity.getArmOf(player) != null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void renderPlayerPre(RenderPlayerEvent.Pre event) {
        restoreHidden();
        if (event.isCanceled() || !(event.getEntity() instanceof AbstractClientPlayer player)) return;
        BodyTravelEffect travel = BodyTravelEffect.current(player);
        if (travel != null) {
            event.setCanceled(true);
            Vec3 headTop = PlayerPartsRenderer.renderTravel(player, travel, event.getRenderer().getModel(),
                    event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
            renderTravelNameTag(event, player, headTop);
        }
        else if (RopeArmEntity.getArmOf(player) != null) {
            PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
            boolean left = player.getMainArm() == HumanoidArm.LEFT;
            ModelPart arm = left ? model.leftArm : model.rightArm;
            ModelPart sleeve = left ? model.leftSleeve : model.rightSleeve;
            hidden = new HiddenArm(arm, sleeve, arm.visible, sleeve.visible);
            arm.visible = false;
            sleeve.visible = false;
        }
    }

    private static void renderTravelNameTag(RenderPlayerEvent.Pre event, AbstractClientPlayer player, Vec3 headTop) {
        float partialTick = event.getPartialTick();
        Vec3 originalAnchor = player.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, player.getViewYRot(partialTick));
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            if (originalAnchor != null) {
                Vec3 offset = headTop.subtract(originalAnchor);
                poseStack.translate(offset.x, offset.y, offset.z);
            }
            ((PlayerPartsRenderer.NameTagRenderer) event.getRenderer()).rotp_lonesomeme$renderTravelNameTag(player,
                    partialTick, poseStack, event.getMultiBufferSource(), event.getPackedLight());
        }
        finally {
            poseStack.popPose();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderPlayerPost(RenderPlayerEvent.Post event) {
        restoreHidden();
    }

    @SubscribeEvent
    public static void renderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !mc.options.getCameraType().isFirstPerson()) return;

        if (mc.getCameraEntity() == player) {
            if (BodyTravelEffect.isTravelling(player)
                    || event.getHand() == InteractionHand.MAIN_HAND && RopeArmEntity.getArmOf(player) != null) {
                event.setCanceled(true);
            }
        }
        else if (mc.getCameraEntity() instanceof RopeArmEntity arm && arm.isViewing() && !arm.isReturning()
                && RopeArmEntity.getArmOf(player) == arm) {
            event.setCanceled(true);
        }
    }

    private static boolean viewingThroughArm(Minecraft mc) {
        if (mc.player == null) return false;
        RopeArmEntity arm = RopeArmEntity.getArmOf(mc.player);
        return arm != null && arm.isViewing() && !arm.isReturning() && mc.player.isAlive();
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        restoreHidden();
        lastAttackHeld = lastUseHeld = false;
        lastArm = null;
    }

    @SubscribeEvent
    public static void movementInput(MovementInputUpdateEvent event) {
        if (LonesomeEvents.cannotMove(event.getEntity()) || viewingThroughArm(Minecraft.getInstance())) {
            Input input = event.getInput();
            input.forwardImpulse = 0.0F;
            input.leftImpulse = 0.0F;
            input.up = input.down = input.left = input.right = false;
            input.jumping = false;
            input.shiftKeyDown = false;
        }
    }

    // After the core's own LMB/RMB hotbar handling, which cancels the click itself when it performs an ability. The arm
    // takes attack and use only; pick-block stays the body's.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void clickInput(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && LonesomeHudRules.cancelsClick(LonesomeEvents.cannotMove(mc.player),
                RopeArmEntity.getArmOf(mc.player) != null, event.isPickBlock())) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void clientTick(ClientTickEvent.Post event) {
        restoreHidden();
        Minecraft mc = Minecraft.getInstance();
        RopeArmEntity arm = mc.player != null && mc.level != null ? RopeArmEntity.getArmOf(mc.player) : null;
        // Whoever dies while looking through the arm sees on through what the game or their soul gives them.
        boolean viewing = arm != null && arm.isViewing() && !arm.isReturning() && mc.player.isAlive();
        if (viewing && mc.getCameraEntity() != arm) {
            ClientUtil.setCameraEntityPreventShaderSwitch(arm);
        }
        else if (!viewing && mc.getCameraEntity() instanceof RopeArmEntity && mc.player != null) {
            ClientUtil.setCameraEntityPreventShaderSwitch(mc.player);
        }

        boolean attack = false;
        boolean use = false;
        if (arm != null && !arm.isReturning() && mc.screen == null) {
            attack = mc.options.keyAttack.isDown();
            use = mc.options.keyUse.isDown();
        }
        UUID armId = arm != null ? arm.getUUID() : null;
        if (attack != lastAttackHeld || use != lastUseHeld || !Objects.equals(armId, lastArm)) {
            lastAttackHeld = attack;
            lastUseHeld = use;
            lastArm = armId;
            if (armId != null && mc.getConnection() != null) {
                PacketDistributor.sendToServer(new ArmInputPayload(armId, attack, use));
            }
        }
    }
}
