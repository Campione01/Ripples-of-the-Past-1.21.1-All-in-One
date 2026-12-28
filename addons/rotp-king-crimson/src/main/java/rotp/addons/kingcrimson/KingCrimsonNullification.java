package rotp.addons.kingcrimson;

import java.util.List;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.kingcrimson.entity.KingCrimsonTimeEraseDecoyEntity;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.replay.PuppetBinder.Binding;
import rotp.addons.kingcrimson.state.KingCrimsonAmnesia;
import rotp.addons.kingcrimson.state.KingCrimsonCreatureErase;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * King Crimson's rows of the Disabler table (R773), on the core's Stand nullification (Gold Experience Requiem's
 * Disabler):
 * <ul>
 * <li>KC1, KC7 (time): another user's erase in range is thrown out, as an answering ability throws it out: nothing of his
 * exit lands, his cost is kept and his cooldown starts (the coordinator, as Q5 for time stops), and what the erase
 * suspended on him comes back.</li>
 * <li>KC2 (time): another user's running time skip in range ends.</li>
 * <li>KC3 (time): the erase of a creature in range is thrown out the same way, with its fake and drift bodies; the decoys
 * of other users' erases in range go. The afterimages and Epitaph's phantom carriers live only on a client and go with
 * the erase or prediction that sent them.</li>
 * <li>KC4 (time): another user's prediction of Epitaph whose user, held bodies or told players meet the range is called
 * off. The visions of fate stay: only Time Erase and Return to Zero change them (DECISIONS round 2).</li>
 * <li>KC5: the wounds of King Crimson (bleeding, gaping wound, mangled body, half blindness) leave every creature in range
 * but the caster's own.</li>
 * <li>KC6: the creatures in range dazed by another user's erase think again.</li>
 * </ul>
 */
@EventBusSubscriber(modid = KingCrimsonAddon.MOD_ID)
public final class KingCrimsonNullification {
    private KingCrimsonNullification() {}

    @SubscribeEvent
    public static void onTime(StandNullificationEvent.Time event) {
        ServerLevel level = event.getLevel();
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (!event.isCastersOwn(player) && event.isInRange(player)) {
                KingCrimsonTemporalStateService.nullify(player);
                EpitaphClipFates.endFor(player, KingCrimsonAddon.id("disabler"));
            }
        }
        KingCrimsonCreatureErase.throwOutWithin(level, event.getRegion(), event::isCastersOwn);
        for (KingCrimsonTimeEraseDecoyEntity decoy : level.getEntitiesOfClass(KingCrimsonTimeEraseDecoyEntity.class,
                event.getRegion(), decoy -> !decoy.isRemoved() && !event.isCastersOwn(decoy.getOwner()))) {
            decoy.discard();
        }
        if (EpitaphSessions.any) {
            for (EpitaphSession session : EpitaphSessions.all()) {
                if (!session.isFate() && !session.ended() && !event.isCastersOwn(session.user()) && meets(session, event)) {
                    session.end(EpitaphEnd.CANCELLED);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        List<Holder<MobEffect>> wounds = List.of(KingCrimsonAddon.BLEEDING, KingCrimsonAddon.GAPING_WOUND,
                KingCrimsonAddon.MANGLED_BODY, KingCrimsonAddon.HALF_BLINDNESS_LEFT, KingCrimsonAddon.HALF_BLINDNESS_RIGHT);
        for (LivingEntity living : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && (living == event.getTarget() || !event.isCastersOwn(living)))) {
            for (Holder<MobEffect> wound : wounds) {
                living.removeEffect(wound);
            }
        }
        KingCrimsonAmnesia.wake(event::isInRange, event::isCaster);
    }

    private static boolean meets(EpitaphSession session, StandNullificationEvent event) {
        if (event.isInRange(session.user())) {
            return true;
        }
        for (Binding binding : session.binder().all()) {
            if (event.isInRange(binding.body)) {
                return true;
            }
        }
        for (ServerPlayer player : event.getLevel().players()) {
            if (event.isInRange(player) && session.tells(player)) {
                return true;
            }
        }
        return false;
    }
}
