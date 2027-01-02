package rotp.addons.ger.state;

import java.util.Set;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionRise;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What the way back needs beside {@link GerRtzHolds}. A player's client goes the same way by itself and reports its places
 * between two ticks: they are let in, for that keeps its view smooth, and the server's own place and facing stand again before
 * a tick begins, which is what everybody else is sent.
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID)
public final class GerRtzWalk {
    private static final AttributeModifier MAY_HANG = new AttributeModifier(
            GoldExperienceRequiemAddon.id("return_to_zero_walk"), 1.0D, AttributeModifier.Operation.ADD_VALUE);
    /** What the places on the way do to a body. The blocks are back already, so the way can lead through them. */
    private static final Set<ResourceKey<DamageType>> HARM_OF_THE_PLACE = Set.of(
            DamageTypes.IN_WALL, DamageTypes.LAVA, DamageTypes.IN_FIRE, DamageTypes.CAMPFIRE, DamageTypes.HOT_FLOOR,
            DamageTypes.CACTUS, DamageTypes.SWEET_BERRY_BUSH, DamageTypes.FREEZE, DamageTypes.DROWN, DamageTypes.FALL,
            DamageTypes.STALAGMITE, DamageTypes.FLY_INTO_WALL);

    private GerRtzWalk() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Pre event) {
        GerRtzHistory history = GerRtzHistory.existing(event.getServer());
        if (history != null) {
            GerRtzPresentations.placeHeld(event.getServer(), history);
        }
    }

    /** The last of a player's tick before the next places of their client come in. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean led = GoldExperienceRequiemAddon.livingState(player).returnToZeroLeads();
        GerEvolutionRise.mayHang(player, MAY_HANG, led);
        if (led) {
            player.noPhysics = true;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHurt(LivingIncomingDamageEvent event) {
        LivingEntity living = event.getEntity();
        if (living.level().isClientSide() || !isHarmOfThePlace(event.getSource())) {
            return;
        }
        GerLivingState state = GoldExperienceRequiemAddon.livingState(living);
        if (state.returnToZeroLeads()) {
            event.setCanceled(true);
            if (event.getSource().is(DamageTypeTags.IS_FIRE)) {
                // it has been set alight just before
                living.setRemainingFireTicks(state.fireSample());
            }
        }
    }

    private static boolean isHarmOfThePlace(DamageSource source) {
        return HARM_OF_THE_PLACE.stream().anyMatch(source::is);
    }
}
