package rotp.addons.shadowtheworld;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.resolve.ResolveCounter;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Owner rule (R773): Shadow The World levels its Resolve about twice as fast as The World. The core has no per-Stand
 * gain rate (its attacker tiers only change hits on Stand users), so the Resolve a Shadow The World user gained since
 * the last tick is added once more, below the top level and outside the Resolve effect. Decay and the Resolve effect
 * itself are left to the core.
 */
@EventBusSubscriber(modid = ShadowTheWorldAddon.MOD_ID)
public final class ShadowResolveGrowth {
    public static final float RESOLVE_GAIN_MULTIPLIER = 2.0F;
    private static final Map<UUID, Float> OBSERVED = new HashMap<>();

    private ShadowResolveGrowth() {}

    // after the core's own Resolve tick (PlayerTickEvent.Pre)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        StandPower power = StandPower.get(player);
        if (power == null
                || !power.hasPower()
                || power.getPowerType()
                        != ShadowTheWorldAddon.SHADOW_THE_WORLD.get()
                || !power.usesResolve()) {
            OBSERVED.remove(player.getUUID());
            return;
        }
        ResolveCounter counter = power.getResolveCounter();
        float value = counter.getResolveValue();
        Float last = OBSERVED.get(player.getUUID());
        if (last != null
                && value > last
                && power.getResolveLevel() < power.getMaxResolveLevel()
                && !player.hasEffect(ModStatusEffects.RESOLVE)) {
            counter.setResolveValue(power,
                    value + (value - last) * (RESOLVE_GAIN_MULTIPLIER - 1.0F),
                    -1);
            value = counter.getResolveValue();
        }
        OBSERVED.put(player.getUUID(), value);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(
            PlayerEvent.PlayerLoggedOutEvent event) {
        OBSERVED.remove(event.getEntity().getUUID());
    }
}
