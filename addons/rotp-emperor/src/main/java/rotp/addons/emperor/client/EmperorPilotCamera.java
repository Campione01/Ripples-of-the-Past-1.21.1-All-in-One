package rotp.addons.emperor.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.emperor.EmperorAddon;
import rotp.addons.emperor.entity.EmperorBulletEntity;
import rotp.addons.emperor.network.EmperorPilotInput;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityController;

@EventBusSubscriber(modid = EmperorAddon.MOD_ID, value = Dist.CLIENT)
public final class EmperorPilotCamera {
    private static int cameraId;
    private static int exitingId;
    private static boolean jumpHeld;

    private EmperorPilotCamera() {}

    private static EmperorBulletEntity pilot(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || player.level() != mc.level || !player.isAlive()
                || mc.getConnection() == null || ClientEntityController.getInstance() != null
                || !player.hasData(EmperorAddon.EMPEROR_MODE_STATE)) {
            return null;
        }
        // The owner's sync can arrive before the entity spawn. Resolve it afresh each tick.
        EmperorBulletEntity bullet = EmperorAddon.modeState(player).flight().camera(player);
        Entity camera = mc.getCameraEntity();
        if (camera != null && camera != player && camera != bullet && !ownsCamera(mc)) {
            return null;
        }
        return bullet;
    }

    private static boolean ownsCamera(Minecraft mc) {
        return cameraId != 0 && mc.getCameraEntity() instanceof EmperorBulletEntity bullet
                && bullet.getId() == cameraId;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        EmperorBulletEntity bullet = pilot(mc);
        if (bullet == null) {
            reset(mc);
            return;
        }
        if (exitingId == bullet.getId()) {
            return; // Wait for the server to clear the pilot without reattaching the camera.
        }
        boolean jump = mc.options.keyJump.isDown();
        if (mc.getCameraEntity() != bullet || cameraId != bullet.getId()) {
            cameraId = bullet.getId();
            exitingId = 0;
            jumpHeld = jump;
            mc.setCameraEntity(bullet);
        } else if (!mc.isPaused() && !mc.player.isPassenger()) {
            // Vanilla skips position packets with a remote camera. Keep falls and knockback in sync.
            ClientEntityController.sendLocalPlayerPosition(mc.player);
        }
        boolean exit = jump && !jumpHeld && mc.screen == null;
        jumpHeld = jump;
        if (!mc.isPaused()) {
            PacketDistributor.sendToServer(new EmperorPilotInput(
                    bullet.getId(), mc.player.getYRot(), mc.player.getXRot(), exit));
            if (exit) {
                reset(mc);
                exitingId = bullet.getId();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void look(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (ownsCamera(mc) && mc.getCameraEntity() == pilot(mc)) {
            // The mouse turns the local player. Projectile rotation trails the incoming aim.
            event.setYaw(mc.player.getYRot());
            event.setPitch(mc.player.getXRot());
        }
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (ownsCamera(mc) && mc.getCameraEntity() == pilot(mc)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void movement(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        EmperorBulletEntity bullet = pilot(mc);
        if (event.getEntity() == mc.player && bullet != null && bullet.getId() != exitingId) {
            ClientEntityController.clearInput(event.getInput());
            mc.player.xxa = mc.player.yya = mc.player.zza = 0;
            mc.player.setJumping(false);
            mc.player.setSprinting(false);
        }
    }

    private static void reset(Minecraft mc) {
        if (ownsCamera(mc)) {
            mc.setCameraEntity(mc.player);
        }
        cameraId = exitingId = 0;
        jumpHeld = false;
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof EmperorBulletEntity bullet
                && (bullet.getId() == cameraId || bullet.getId() == exitingId)) {
            reset(Minecraft.getInstance());
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            reset(Minecraft.getInstance());
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(Minecraft.getInstance());
    }
}
