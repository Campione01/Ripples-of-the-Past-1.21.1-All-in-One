package rotp.addons.beachboy;

import rotp.addons.beachboy.entity.BeachBoyHookEntity;
import rotp.addons.beachboy.util.BeachBoyCollapse;
import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Beach Boy's rows of the Disabler table (R773).
 * <ul>
 * <li>BB1: another user's hook on a host in range lets go of it and goes; the creature it steered is free.</li>
 * <li>BB2: another user's planted trap in range is disarmed and goes, on a block, an item or a creature.</li>
 * <li>BB3: Next Album's Collapse leaves creatures in range that are not players; the players' go in the core's clear.
 * The hooked slow stops by itself once the hook is gone, and the plain Slowness and Weakness a heart crush gives
 * without Next Album are vanilla effects nobody can attribute.</li>
 * </ul>
 */
@EventBusSubscriber(modid = BeachBoyAddon.MOD_ID)
public final class BeachBoyNullification {
    private BeachBoyNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (BeachBoyHookEntity hook : level.getEntitiesOfClass(BeachBoyHookEntity.class,
                event.getRegion().inflate(1.0D), hook -> hook.isAlive() && !event.isCastersOwn(hook))) {
            Entity host = hook.getHookedEntity();
            boolean hosted = host != null && event.isInRange(host);
            boolean trapped = hook.isTrapArmed()
                    && hook.getTrapBlockPos().map(pos -> event.isInRange(pos)).orElse(false);
            if (!hosted && !trapped) {
                continue;
            }
            hook.detachFromHost();
            hook.disarmTrap();
            hook.discard();
            if (hosted && host instanceof LivingEntity living) {
                event.protectLanding(living);
            }
        }
        BeachBoyCollapse.effect().ifPresent(collapse -> clearEffect(event, collapse));
    }

    /**
     * Takes one effect off the creatures in range that are not players and not the caster's own, and off the target of a
     * target nullification, a player too (the core clears no players there).
     */
    public static void clearEffect(StandNullificationEvent event, Holder<MobEffect> effect) {
        for (LivingEntity living : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> (living == event.getTarget() || !(living instanceof Player) && !event.isCastersOwn(living))
                        && living.hasEffect(effect))) {
            living.removeEffect(effect);
        }
    }
}
