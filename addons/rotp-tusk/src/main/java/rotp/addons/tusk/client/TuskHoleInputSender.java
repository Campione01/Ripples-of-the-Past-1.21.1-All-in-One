package rotp.addons.tusk.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.network.TuskHoleInputPayload;
import rotp.addons.tusk.state.HoleControl;
import rotp.addons.tusk.util.HoleSurfaceFrame;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.client.input.InputHandler;

@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class TuskHoleInputSender {
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final Quaternionf SURFACE_FRAME = new Quaternionf();
    private static NailHoleEntity inputHole;
    private static Direction inputNormal = Direction.UP;
    private static boolean variationLatch;

    private TuskHoleInputSender() {}

    private static void reset() {
        inputHole = null;
        inputNormal = Direction.UP;
        variationLatch = false;
    }

    /** The piloted hole of a level that is gone: no movement input may come to replace it. */
    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    @SubscribeEvent
    public static void respawn(ClientPlayerNetworkEvent.Clone event) {
        reset();
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || event.getEntity() != minecraft.player) {
            return;
        }
        HoleControl control = TuskAddon.state(minecraft.player).holes();
        if (!TuskAddon.isTuskUser(minecraft.player) || !control.active()) {
            inputHole = null;
            variationLatch = false;
            return;
        }

        Input input = event.getInput();
        NailHoleEntity hole = control.hole();
        boolean variation = InputHandler.getInstance().isVariationKeyHeld();
        if (hole != null && !TimeStopRestrictions.isHeldByAbsoluteStop(minecraft.player)) {
            Direction normal = hole.getSurfaceNormal();
            if (hole != inputHole) {
                inputHole = hole;
                variationLatch = control.selfEntry() && variation;
                SURFACE_FRAME.set(HoleSurfaceFrame.turn(Direction.UP, normal, FORWARD));
            } else if (inputNormal != normal) {
                Vec3 tangent = HoleSurfaceFrame.rotate(SURFACE_FRAME, FORWARD);
                SURFACE_FRAME.premul(HoleSurfaceFrame.turn(inputNormal, normal, tangent)).normalize();
            }
            inputNormal = normal;
            if (!variation) {
                variationLatch = false;
            }

            boolean free = minecraft.screen == null;
            float yaw = minecraft.player.getYRot();
            float pitch = minecraft.player.getXRot();
            Vec3 motion = HoleSurfaceFrame.movement(SURFACE_FRAME, yaw,
                    free ? input.forwardImpulse : 0, free ? input.leftImpulse : 0);
            Vec3 look = HoleSurfaceFrame.rotate(new Quaternionf(SURFACE_FRAME)
                    .rotateY((float) Math.toRadians(-yaw)).rotateX((float) Math.toRadians(pitch)), FORWARD);
            PacketDistributor.sendToServer(new TuskHoleInputPayload(motion, normal, look,
                    free && input.jumping, free && variation && !variationLatch));
        }
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = input.jumping = false;
    }
}
