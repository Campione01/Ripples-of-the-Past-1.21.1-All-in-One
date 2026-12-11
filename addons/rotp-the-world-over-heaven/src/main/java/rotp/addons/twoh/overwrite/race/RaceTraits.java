package rotp.addons.twoh.overwrite.race;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.core.JojoModConfig;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.JojoDefinitions;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class RaceTraits {
    private RaceTraits() {}

    static boolean susceptible(LivingEntity target, Operation operation) {
        return switch (operation) {
            case SUNLIGHT -> target.getType() != EntityType.WITHER && JojoDefinitions.isUndeadOrVampiric(target)
                    && (target instanceof Player || JojoModConfig.getCommonConfigInstance(false).undeadMobsSunDamage.get());
            case HAMON_HALF -> JojoDefinitions.isAffectedByHamon(target);
            default -> false;
        };
    }

    static void refreshSunlight(LivingEntity target) {
        if (RaceRecords.active(target, Operation.SUNLIGHT) && susceptible(target, Operation.SUNLIGHT)
                && !target.hasEffect(ModStatusEffects.SUN_RESISTANCE)) {
            // A short refresh expires by itself after restore and doesn't take away another add-on's resistance.
            target.addEffect(new MobEffectInstance(ModStatusEffects.SUN_RESISTANCE, 2, 0, true, false, false));
        }
    }

    @SubscribeEvent
    public static void sunlightTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity target && target.level() instanceof ServerLevel level) {
            RaceWeaknesses.importLegacy(target, level, Operation.SUNLIGHT, RaceWeaknesses.SUNLIGHT, RaceWeaknesses.FULL);
            RaceWeaknesses.importLegacy(target, level, Operation.HAMON_HALF, RaceWeaknesses.HAMON, RaceWeaknesses.HALF);
            if (EntityWeaknesses.activeGrade(target, RaceWeaknesses.SUNLIGHT) == null) refreshSunlight(target);
        }
    }

    @SubscribeEvent
    public static void hamonDamage(LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        if (!target.level().isClientSide() && event.getSource().is(ModDamageTypes.HAMON)
                && EntityWeaknesses.activeGrade(target, RaceWeaknesses.HAMON) == null
                && RaceRecords.active(target, Operation.HAMON_HALF) && susceptible(target, Operation.HAMON_HALF)) {
            event.setNewDamage(event.getNewDamage() * 0.5F);
        }
    }

}
