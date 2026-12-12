package rotp.addons.madeinheaven;

import rotp.addons.madeinheaven.api.UniverseEvent;
import rotp.addons.madeinheaven.state.CriticalPointService;
import rotp.addons.madeinheaven.state.ForgottenPersons;
import rotp.addons.madeinheaven.state.NatureRerollService;
import rotp.addons.madeinheaven.state.UniverseResetService;
import rotp.addons.madeinheaven.state.UniverseSavedData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDrownEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** The universe reset's events besides the acceleration's own (MadeInHeavenGameEvents). */
@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID)
public final class UniverseGameEvents {
    private UniverseGameEvents() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        UniverseResetService.onServerStarted(event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreathe(LivingBreatheEvent event) {
        CriticalPointService.onBreathe(event);
    }

    @SubscribeEvent
    public static void onDrown(LivingDrownEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && CriticalPointService.protects(player)) {
            event.setCanceled(true);
        }
    }

    // dead.keepItems: the drops of a death during the acceleration are held for the rebirth.
    @SubscribeEvent
    public static void onLivingDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && UniverseResetService.holdDrops(player, event.getDrops())) {
            if (event.getDrops().stream().anyMatch(drop -> drop.getItem().is(MadeInHeavenAddon.STAND_PROOF))) {
                event.getDrops().removeIf(drop -> !drop.getItem().is(MadeInHeavenAddon.STAND_PROOF));
            }
            else {
                event.setCanceled(true);
            }
        }
    }

    // The legacy cinematic shields its players. The critical crossing shields against the listed hazards.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (UniverseResetService.shieldsFromDamage(player)
                        || CriticalPointService.shieldsFromEnvironment(player, event.getSource()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamageApplied(LivingDamageEvent.Pre event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() >= player.getHealth()
                && CriticalPointService.protectsDuringWhite(player)) {
            event.setNewDamage(Math.max(0.0F, player.getHealth() - 1.0F));
        }
    }

    // A player reborn as a new person is a stranger also to the creatures loaded later; an animal of the old universe
    // loaded only now takes the new universe's small differences.
    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getLevel().getServer() != null) {
            UniverseSavedData data = UniverseSavedData.get(event.getLevel().getServer());
            ForgottenPersons.onJoin(event.getEntity(), event.loadedFromDisk(), data);
            NatureRerollService.onJoin(event.getEntity(), event.loadedFromDisk(), data);
        }
    }

    // The cut's step (f): the loaded animals of the old universe.
    @SubscribeEvent
    public static void onCut(UniverseEvent.Cut event) {
        NatureRerollService.onCut(event.server(), event.epoch());
    }
}
