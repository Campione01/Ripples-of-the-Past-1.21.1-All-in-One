package rotp.addons.stonefree;

import java.util.List;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.stonefree.entity.StoneFreeStringEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Stone Free's rows of the Disabler table (R773).
 * <ul>
 * <li>SFR1: the core's sweep discards the strings of other users, and StoneFreeStringEntity.remove clears the user's
 * state (released string, open barrier, user grapple). The sweep runs after this phase, while the strings still hold
 * what they hold, so the creatures they keep in the air are asked to land here.</li>
 * <li>SFR2: String Shortage and the Mobius Strip effect leave the creatures in range but the caster; the inversion
 * the Mobius Strip works against goes with them.</li>
 * </ul>
 */
@EventBusSubscriber(modid = StoneFreeAddon.MOD_ID)
public final class StoneFreeNullification {
    private StoneFreeNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (StoneFreeStringEntity string : level.getEntitiesOfClass(
                StoneFreeStringEntity.class,
                event.getRegion(),
                string -> string.isAlive()
                        && !event.isCastersOwn(string))) {
            LivingEntity held = string.getEntityAttachedTo();
            if (held != null) {
                event.protectLanding(held);
            }
            // The user the grapple pulls flies on its string.
            if (string.kind() == StoneFreeStringEntity.Kind.USER_GRAPPLE
                    && (held != null || string.isAttachedToBlock())) {
                LivingEntity user =
                        StandNullificationEvent.standUserOf(string);
                if (user != null) {
                    event.protectLanding(user);
                }
            }
        }

        List<LivingEntity> creatures = level.getEntitiesOfClass(
                LivingEntity.class,
                event.getRegion(),
                creature -> creature.isAlive()
                        && !event.isCastersOwn(creature));
        for (LivingEntity creature : creatures) {
            StoneFreeServices.removeInversion(creature);
            creature.removeEffect(StoneFreeAddon.STRING_DECOMPOSITION);
            creature.removeEffect(StoneFreeAddon.MOBIUS_STRIP);
        }
    }
}
