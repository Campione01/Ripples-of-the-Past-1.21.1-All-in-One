package rotp.addons.anubis.will;

import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * A Stand nullification drives the spirit out of a player it does not obey, whoever nullifies, themself too, and the sword
 * goes to sleep in their hand. One that obeys is its holder's own power: it goes to sleep with the powers of others. On mere
 * contact only its hold on them ends, or The World Over Heaven could never keep the sword drawn.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class WillNullification {
    private WillNullification() {}

    @SubscribeEvent
    static void onOthers(StandNullificationEvent.Others event) {
        List<? extends LivingEntity> reached = event.isContact() ? event.getContactBodies()
                : event.getLevel().getEntitiesOfClass(ServerPlayer.class, event.getRegion(), LivingEntity::isAlive);
        for (LivingEntity holder : reached) {
            Wielder wielder = Wielders.of(holder);
            if (wielder == null || wielder.holder() != holder || !(holder instanceof ServerPlayer)) {
                continue;
            }
            boolean freed = holder == event.getCaster() || holder == event.getTarget();
            if (event.isCaster(holder) && !freed) {
                continue;
            }
            boolean obeys = AnubisServices.attunement().obeys(wielder);
            if (!obeys) {
                AnubisWill.mind(wielder.grip()).driveOut(wielder);
            }
            boolean contact = event.isContact() && !event.isTargetMode();
            if (!contact && (!obeys || !freed) && Grips.sheathe(holder) != Outcome.DONE) {
                Grips.release(holder, EndReason.SHEATHED);
            }
        }
    }
}
