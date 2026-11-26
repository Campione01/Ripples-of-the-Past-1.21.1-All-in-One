package rotp.core.impl.stands.goldexperience;

import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.UserStandEffects;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Tells a Gold Experience user's record of a lifeform where it came into a level, loaded or not. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class GELifeformRecordEvents {

    private GELifeformRecordEvents() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLifeformArrives(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide()) {
            GECreatedLifeformEffect.noteArrival(event.getEntity());
        }
    }

    // 1.16 GameplayEventHandler.cancelXpDrop: a creature Gold Experience gave life to drops no experience
    @SubscribeEvent
    public static void onLifeformExperienceDrop(LivingExperienceDropEvent event) {
        if (!event.getEntity().level().isClientSide()
                && (GECreatedLifeformEffect.hasBirthStamp(event.getEntity())
                        || UserStandEffects.getEffectsTargetedBy(event.getEntity(), ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                                .anyMatch(lifeform -> !lifeform.isStopped()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            StandPower power = StandPower.get(player);
            if (power != null) {
                power.userStandEffects.getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                        .filter(record -> !record.isStopped()).forEach(GECreatedLifeformEffect::detachOnLogout);
            }
        }
    }

    // a world closed in single player leaves its records behind; the next one indexes its own
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        GECreatedLifeformEffect.forgetServerRecords();
    }
}
