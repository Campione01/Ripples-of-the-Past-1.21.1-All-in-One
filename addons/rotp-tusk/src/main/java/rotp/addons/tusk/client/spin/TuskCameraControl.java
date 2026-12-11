package rotp.addons.tusk.client.spin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.compat.TuskLoveTrain;
import rotp.addons.tusk.time.TuskTimeStop;

/**
 * The two camera rules of 0.8.0's FrozenCameraLockMixin and FrozenCameraRotationMixin, without mixins: a Love Train
 * breach victim cannot turn his view (the core's stun sensitivity), and a golden ACT4 user frozen in another Stand's
 * time stop turns it at a quarter of the mouse speed, against the core's per-frame rotation lock.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class TuskCameraControl {
    private static final double FROZEN_SENSITIVITY = -1.0 / 3.0;
    private static final float SLOW_TURN = 0.25F;
    private static boolean tracking;
    private static float trackedYaw;
    private static float trackedPitch;

    private TuskCameraControl() {}

    /** 0.8.0 TuskTimeStopCamera.active. */
    public static boolean slowTurnActive() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && TuskTimeStop.powered(mc.player) && TuskTimeStop.frozen(mc.player)
                && mc.getCameraEntity() == mc.player;
    }

    @SubscribeEvent
    public static void turn(CalculatePlayerTurnEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (hasTrackingWorld(mc) && TuskLoveTrain.inputLocked(mc.player)) {
            event.setMouseSensitivity(FROZEN_SENSITIVITY);
        }
    }

    private static boolean hasTrackingWorld(Minecraft mc) {
        if (mc.gameMode == null || mc.level == null || mc.player == null || !TuskConfig.SPEC.isLoaded()) {
            tracking = false;
            return false;
        }
        return true;
    }

    /** Before the core restores its locked rotation: take this frame's mouse turn at a quarter. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeLock(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!hasTrackingWorld(mc)) {
            return;
        }
        LocalPlayer player = mc.player;
        if (TuskLoveTrain.inputLocked(player) || !slowTurnActive()) {
            tracking = false;
            return;
        }
        if (!tracking) {
            tracking = true;
            trackedYaw = player.getYRot();
            trackedPitch = player.getXRot();
            return;
        }
        trackedYaw += (player.getYRot() - trackedYaw) * SLOW_TURN;
        trackedPitch = Mth.clamp(trackedPitch + (player.getXRot() - trackedPitch) * SLOW_TURN, -90.0F, 90.0F);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterLock(RenderFrameEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!tracking || player == null) {
            return;
        }
        player.setYRot(trackedYaw);
        player.setXRot(trackedPitch);
        player.yRotO = trackedYaw;
        player.xRotO = trackedPitch;
    }
}
