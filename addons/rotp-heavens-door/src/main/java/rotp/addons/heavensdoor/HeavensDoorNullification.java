package rotp.addons.heavensdoor;

import java.util.UUID;
import java.util.function.Predicate;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.heavensdoor.network.BookCommand;
import rotp.addons.heavensdoor.state.BookCommandLeaseService;
import rotp.addons.heavensdoor.state.BookState;
import rotp.addons.heavensdoor.state.BookStateService;
import rotp.addons.heavensdoor.state.WrittenCommandService;
import rotp.addons.heavensdoor.state.WrittenCommandState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Heaven's Door's rows of the Disabler table (R773). HD1: the book and the torn pages of another writer on a creature in
 * range end per target, so a writer's books out of range stay. HD2: the written commands, the combat and behavior leases
 * of other writers on creatures in range are released, and the creatures that are not players lose Cannot Move and
 * Self Harm that no writer keeps.
 */
@EventBusSubscriber(modid = HeavensDoorAddon.MOD_ID)
public final class HeavensDoorNullification {
    private HeavensDoorNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        Predicate<UUID> others = writer -> !event.isCaster(writer);
        for (LivingEntity target : level.getEntitiesOfClass(
                LivingEntity.class, event.getRegion(), LivingEntity::isAlive)) {
            endBookAndPages(event, target);
            WrittenCommandService.releaseOn(target, others);
            BookCommandLeaseService.releaseSubjectOf(target, others);
            if (!(target instanceof Player)) {
                removeUnwrittenEffects(target);
            }
        }
    }

    private static void endBookAndPages(
            StandNullificationEvent event, LivingEntity target) {
        if (!target.hasData(HeavensDoorAddon.BOOK_STATE)) {
            return;
        }
        BookState state = HeavensDoorAddon.bookState(target);
        boolean otherBook = state.active() && !event.isCaster(state.ownerUuid());
        boolean otherPages = state.hasPages() && !event.isCaster(state.pageOwnerUuid());
        if (otherBook) {
            BookStateService.clear(target);
        }
        if (otherPages) {
            BookStateService.clearPages(target);
        }
    }

    private static void removeUnwrittenEffects(LivingEntity target) {
        WrittenCommandState written = target.hasData(HeavensDoorAddon.WRITTEN_COMMAND_STATE)
                ? target.getData(HeavensDoorAddon.WRITTEN_COMMAND_STATE)
                : null;
        if (target.hasEffect(HeavensDoorAddon.CANNOT_MOVE)
                && (written == null || !written.has(BookCommand.FREEZE))) {
            target.removeEffect(HeavensDoorAddon.CANNOT_MOVE);
        }
        if (target.hasEffect(HeavensDoorAddon.KYS_EFFECT)
                && (written == null || !written.has(BookCommand.SELF_HARM_TOGGLE))) {
            target.removeEffect(HeavensDoorAddon.KYS_EFFECT);
        }
    }
}
