package rotp.addons.tusk.client.spin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.MountedSkillClient;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.client.execution.ExecutionVisuals;

/**
 * Infinite Spin on screen: the victim turns faster and faster, a spinning player's own camera turns with him, and a
 * Mounted Assault target lies prone (0.8.0 InfiniteSpinVisuals; InfiniteSpinCameraMixin became the camera event).
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class InfiniteSpinVisuals {
    // the server's starts (TuskSpinVisualPayload): the one store that makes a victim spin without its effect
    private static final Map<UUID, Long> STARTS = new HashMap<>();
    // a start of the client's own for a victim whose effect came without a start; it never makes one spin
    private static final Map<UUID, Long> LOCAL_STARTS = new HashMap<>();
    private static final Map<EnderDragon, double[]> DRAGON_YAW = new IdentityHashMap<>();
    private static Level rememberedLevel;

    private InfiniteSpinVisuals() {}

    private static void world() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != rememberedLevel) {
            STARTS.clear();
            LOCAL_STARTS.clear();
            rememberedLevel = level;
        }
    }

    /** The TuskSpinVisualPayload hook: {@code Long.MIN_VALUE} ends the victim's spin. */
    public static void receive(UUID victim, long startedAt) {
        world();
        LOCAL_STARTS.remove(victim);
        if (startedAt == Long.MIN_VALUE) {
            STARTS.remove(victim);
        } else {
            STARTS.put(victim, startedAt);
        }
    }

    public static boolean hasStart(LivingEntity entity) {
        world();
        return STARTS.containsKey(entity.getUUID());
    }

    public static float angle(LivingEntity entity, float partial) {
        world();
        if (ExecutionVisuals.targetFacingActive(entity)) {
            return 0.0F;
        }
        Long start = STARTS.get(entity.getUUID());
        if (start == null) {
            start = LOCAL_STARTS.computeIfAbsent(entity.getUUID(), id -> entity.level().getGameTime());
        }
        return (float) (SpinVisualTiming.angle(entity.level().getGameTime() - start + partial) % 360.0);
    }

    public static boolean active(LivingEntity entity) {
        return entity.isAlive() && (entity.hasEffect(TuskAddon.INFINITE_SPIN) || hasStart(entity));
    }

    /** In the living render's own scope (LivingRenderTransforms), closed whether or not the render is cancelled. */
    public static void place(LivingEntity entity, float partial, PoseStack pose) {
        float prone = MountedSkillClient.proneAmount(entity, partial);
        if (active(entity)) {
            pose.mulPose(Axis.YP.rotationDegrees(angle(entity, partial)));
        } else if (!LOCAL_STARTS.isEmpty()) {
            LOCAL_STARTS.remove(entity.getUUID());
        }
        if (prone > 0.0F) {
            pose.translate(0.0, 0.18 * prone, 0.0);
            pose.mulPose(Axis.XP.rotationDegrees(90.0F * prone));
            pose.translate(0.0, -entity.getBbHeight() * 0.5 * prone, 0.0);
        }
    }

    /**
     * A victim the client stops tracking: the end of its spin is sent only to its trackers, so the start is dropped
     * here, and the server sends a new one when tracking resumes (InfiniteSpinEffect.onStartTracking).
     */
    @SubscribeEvent
    public static void untrack(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            UUID id = event.getEntity().getUUID();
            STARTS.remove(id);
            LOCAL_STARTS.remove(id);
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        STARTS.clear();
        LOCAL_STARTS.clear();
        DRAGON_YAW.clear();
        rememberedLevel = null;
    }

    /** The dragon's parts follow its yaw history, so the spin goes into that history for the frame. */
    @SubscribeEvent
    public static void dragonBefore(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (EnderDragon dragon : TuskSceneIndex.dragons()) {
            if (TuskSceneIndex.live(dragon) && active(dragon)) {
                double[] old = new double[dragon.positions.length];
                double angle = angle(dragon, partial);
                for (int i = 0; i < old.length; i++) {
                    old[i] = dragon.positions[i][0];
                    dragon.positions[i][0] += angle;
                }
                DRAGON_YAW.put(dragon, old);
            }
        }
    }

    @SubscribeEvent
    public static void dragonAfter(RenderFrameEvent.Post event) {
        DRAGON_YAW.forEach((dragon, old) -> {
            for (int i = 0; i < old.length; i++) {
                dragon.positions[i][0] = old[i];
            }
        });
        DRAGON_YAW.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && event.getCamera().getEntity() == player && active(player)) {
            event.setYaw(event.getYaw() - angle(player, (float) event.getPartialTick()));
        }
    }
}
