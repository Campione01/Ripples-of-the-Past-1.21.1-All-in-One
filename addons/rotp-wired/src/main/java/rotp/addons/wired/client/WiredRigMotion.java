package rotp.addons.wired.client;

import java.util.IdentityHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.addons.wired.WiredAddon;
import rotp.addons.wired.WiredData;
import rotp.addons.wired.WiredHook;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;

/** Each tracked player owns a drum, two independently seated hooks and one jaw. */
@EventBusSubscriber(modid = WiredAddon.MOD_ID, value = Dist.CLIENT)
public final class WiredRigMotion {
    private static final Map<Player, WiredRigMotion> PLAYERS = new IdentityHashMap<>();
    private static final int SLAP_TICKS = 9;
    private static final float TURN_PER_TICK = Mth.TWO_PI / 8;
    private final double[] cableLengths = new double[2];
    private int slapping;
    private int slapSlot;
    private int slapAge = SLAP_TICKS;
    private float prevOpen;
    private float open;
    private float prevAngle;
    private float angle;
    boolean mouth;
    boolean leftSeated;
    boolean rightSeated;

    private WiredRigMotion() {}

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) {
            return;
        }
        if (!WiredData.activeFor(player)) {
            PLAYERS.remove(player);
            return;
        }
        PLAYERS.computeIfAbsent(player, ignored -> new WiredRigMotion()).advance(player, WiredData.of(player));
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof AbstractClientPlayer player) {
            PLAYERS.remove(player);
        }
    }

    // A dimension change swaps the client level without a leave event for each player in the old one.
    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            PLAYERS.keySet().removeIf(player -> player.level() == event.getLevel());
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        PLAYERS.clear();
    }

    @Nullable
    static WiredRigMotion forPlayer(Player player) {
        return WiredData.activeFor(player) ? PLAYERS.get(player) : null;
    }

    @Nullable
    static PlayerAnimationState slap(Player player, float partialTick) {
        WiredRigMotion motion = forPlayer(player);
        if (motion == null || motion.slapAge >= SLAP_TICKS) {
            return null;
        }
        return new PlayerAnimationState(WiredRig.SLAP,
                motion.slapSlot == 0 ? "player_wired_slap_left" : "player_wired_slap_right",
                motion.slapAge + partialTick);
    }

    private void advance(Player player, WiredData data) {
        mouth = data.mouth();
        leftSeated = !data.deployed(0);
        rightSeated = !data.deployed(1);
        prevOpen = open;
        open = Mth.approach(open, leftSeated && rightSeated ? 0 : 1, 0.2F);
        if (slapAge < SLAP_TICKS) {
            slapAge++;
        }
        int mask = 0;
        double feed = 0.0;
        for (int slot = 0; slot < 2; slot++) {
            WiredHook hook = data.hook(slot);
            if (hook != null && hook.slapping()) {
                mask |= 1 << slot;
                if ((slapping & (1 << slot)) == 0) {
                    slapSlot = slot;
                    slapAge = 0;
                }
            }
            if (!data.deployed(slot)) {
                cableLengths[slot] = 0;
                continue;
            }
            double length = 0;
            Vec3 surface = data.surface();
            if (data.remote(slot) && surface != null) {
                length = player.getEyePosition().distanceTo(surface);
            }
            if (hook != null) {
                Vec3 origin = hook.getOriginPoint(1.0F);
                if (origin != null) {
                    length += hook.position().distanceTo(origin);
                }
            }
            double delta = length - cableLengths[slot];
            cableLengths[slot] = length;
            if (data.reeling(slot) && Math.abs(delta) < 0.05) {
                delta = -1.1;
            }
            // Opposite inputs on the shared spool must not cancel its movement.
            if (Math.abs(delta) > Math.abs(feed)) {
                feed = delta;
            }
        }
        slapping = mask;
        prevAngle = angle % Mth.TWO_PI;
        angle = prevAngle + TURN_PER_TICK * (float) Mth.clamp(feed / 1.1, -1.5, 1.5);
    }

    float opening(float partialTick) {
        float t = Mth.lerp(partialTick, prevOpen, open);
        return t * t * (3 - 2 * t);
    }

    float rotation(float partialTick) {
        return Mth.lerp(partialTick, prevAngle, angle);
    }
}
