package rotp.addons.twoh.overwrite.taken;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.event.RewindAppliedEvent;

/**
 * The last blow a holder of the Stand took, for the write that it never landed. Only for the server thread. Nothing is
 * kept for anybody else, and nothing is saved: ten seconds do not outlive a session.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TakenHits {
    private static final Map<UUID, TakenHitTracker> TRACKERS = new HashMap<>();
    private static final String OPERATION = TakenHitWrite.OPERATION.toString();

    private TakenHits() {}

    /** The blow that can be taken back now: the held one, else the last. Its price is for what would come back now. */
    public static Optional<TakenHitView> offer(ServerPlayer player) {
        var tracker = of(player);
        return tracker == null ? Optional.empty() : tracker.offer();
    }

    /**
     * Fixes the blow at the press, so that a new one does not replace it.
     *
     * @param id the {@link TakenHitView#id()} the player saw when they pressed
     * @return empty when that blow is over, used, or was replaced longer ago than a press is on its way
     */
    public static Optional<TakenHitView> hold(ServerPlayer player, int id) {
        var tracker = of(player);
        return tracker == null ? Optional.empty() : tracker.hold(id);
    }

    /** The charge ended without the write. The blow is on offer again, unless a newer one came or its time is over. */
    public static void release(ServerPlayer player) {
        var tracker = of(player);
        if (tracker != null) tracker.release();
    }

    /**
     * Takes back everything of the held blow, else of the last one, and uses it up. The caller has asked for the souls of
     * the offer before, and takes the result's price. Empty when nothing changed: then nothing may be paid.
     */
    public static Optional<TakenHitResult> undo(ServerPlayer player) {
        var tracker = player.isAlive() ? of(player) : null;
        return tracker == null ? Optional.empty() : tracker.undo();
    }

    @Nullable
    static TakenHitTracker of(Entity entity) {
        if (!(entity instanceof ServerPlayer player) || !TwohConfig.enabled() || !TheWorldOverHeavenAddon.isTwoh(player)
                || TwohConfig.value(TwohConfig.DISABLED_OPERATIONS).contains(OPERATION)) return null;
        var known = TRACKERS.get(player.getUUID());
        if (known != null && known.player() == player) return known;
        // Fake players and bodies out of the game have no end that would clear their record.
        if (player.server.getPlayerList().getPlayer(player.getUUID()) != player) return null;
        var tracker = new TakenHitTracker(player);
        TRACKERS.put(player.getUUID(), tracker);
        return tracker;
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            var tracker = of(player);
            if (tracker != null) {
                tracker.tickEnd();
            } else {
                var over = TRACKERS.remove(player.getUUID());
                if (over != null) over.end();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    static void onIncoming(LivingIncomingDamageEvent event) {
        var tracker = of(event.getEntity());
        if (tracker != null) tracker.incoming(event.getSource());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onLanded(LivingDamageEvent.Post event) {
        var tracker = of(event.getEntity());
        if (tracker != null) tracker.landed(event.getSource());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onBlocked(LivingShieldBlockEvent event) {
        var tracker = event.getBlocked() ? of(event.getEntity()) : null;
        if (tracker != null) {
            var player = tracker.player();
            tracker.wears(LivingEntity.getSlotForHand(player.getUsedItemHand()), player.getUseItem(), false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onTotem(LivingUseTotemEvent event) {
        var tracker = of(event.getEntity());
        if (tracker != null) tracker.wears(LivingEntity.getSlotForHand(event.getHandHolding()), event.getTotem(), true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onKnockback(LivingKnockBackEvent event) {
        var tracker = of(event.getEntity());
        // The event also comes to a body that stands firm.
        if (tracker != null) {
            tracker.pushed(event.getStrength() * (1 - tracker.player().getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onJump(LivingEvent.LivingJumpEvent event) {
        var tracker = of(event.getEntity());
        if (tracker != null) tracker.jumped();
    }

    @SubscribeEvent
    static void onEffect(MobEffectEvent.Added event) {
        var tracker = of(event.getEntity());
        if (tracker == null) return;
        Entity source = event.getEffectSource();
        var user = StandNullificationEvent.standUserOf(source);
        tracker.given(event.getEffectInstance().getEffect(), user != null ? user.getUUID() : source != null ? source.getUUID() : null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void beforeOverwrite(RealityOverwriteEvent.Pre event) {
        var tracker = of(event.user());
        if (tracker != null) tracker.look();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void afterOverwrite(RealityOverwriteEvent.Post event) {
        var tracker = of(event.user());
        if (tracker != null) tracker.overlook();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        var tracker = of(event.getEntity());
        if (tracker != null) tracker.clear();
    }

    @SubscribeEvent
    static void onRewind(RewindAppliedEvent event) {
        for (var tracker : TRACKERS.values()) {
            var player = tracker.player();
            if (player.level() == event.getLevel() && !event.isExcluded(player) && event.getRegion().contains(player.position())) {
                tracker.clear();
            }
        }
    }

    @SubscribeEvent
    static void onWorldRewind(WorldRewindEvent.Post event) {
        TRACKERS.keySet().retainAll(event.getRequest().untouched());
        event.getServer().getPlayerList().getPlayers().forEach(TakenHits::tellAgain);
    }

    @SubscribeEvent
    static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        tellAgain(event.getEntity());
    }

    /** Also the way out of the End makes a new body. */
    @SubscribeEvent
    static void onClone(PlayerEvent.Clone event) {
        forget(event.getOriginal());
    }

    /** The new body has no record, but its client may still show the old one's. */
    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        tellAgain(event.getEntity());
    }

    private static void tellAgain(Entity player) {
        var tracker = of(player);
        if (tracker != null) tracker.tellAgain();
    }

    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity());
    }

    private static void forget(Entity player) {
        var tracker = TRACKERS.remove(player.getUUID());
        if (tracker != null) tracker.clear();
    }

    @SubscribeEvent
    static void onStop(ServerStoppedEvent event) {
        TRACKERS.clear();
    }
}
