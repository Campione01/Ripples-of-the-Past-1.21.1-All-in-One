package rotp.addons.anubis.breaking;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.AnubisVoice;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.StandLists;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.HeldFast;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.stand.StandHands;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * A Stand like Star Platinum catches the blade between its palms: whoever raises its guard in the very moment in which the blade
 * comes down does it, and holds the guard for nothing if they were too early. For a moment nobody moves; then the antique sword breaks,
 * and any other sword is torn out of the hand. The spirit falls for it once with each of them.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class BladeCatch {
    /** From the moment in which the guard is up. */
    private static final int CATCHES_WITHIN_TICKS = 8;
    /** Long enough to see that it was caught. A blow or a stun cuts it short. */
    private static final int HOLDS_TICKS = 4;

    private static final double FLIES_OFF_BLOCKS_PER_TICK = 0.35;
    private static final double FLIES_UP_BLOCKS_PER_TICK = 0.35;
    /** Past whoever has struck, not back into their face. */
    private static final float FLIES_ASIDE_DEGREES = 60;
    private static final double PALMS_BEFORE_THE_BODY_BLOCKS = 0.6;
    private static final double PALMS_AT_HEIGHT_SHARE = 0.75;

    /** A blade between two palms. What becomes of it happens at the end of a tick: whoever strikes may still be in the middle of the blow. */
    private static final class Caught {
        private final LivingEntity holder;
        private final Grip grip;
        private final StandEntity stand;
        private final LivingEntity rival;
        private final Vec3 fliesOff;
        private int ticksLeft = HOLDS_TICKS;

        private Caught(Wielder wielder, StandEntity stand, LivingEntity rival) {
            holder = wielder.holder();
            grip = wielder.grip();
            this.stand = stand;
            this.rival = rival;
            fliesOff = wayPast(wielder.body(), stand);
        }

        private boolean isAtOneEnd(LivingEntity being) {
            LivingEntity user = StandUtil.getStandUser(being);
            return user == holder || user == rival;
        }

        /** Whether the sword is still out, and theirs. Whoever has left the world has taken it along. */
        private boolean isStillHeld() {
            return !holder.isRemoved() && Grips.of(holder) == grip;
        }

        private boolean isOver() {
            if (!isStillHeld()) {
                return true;
            }
            Wielder wielder = Wielders.of(holder);
            // Whoever has just turned to another slot is turned back first.
            return wielder != null && (ticksLeft <= 0 || !stand.isAlive() || !rival.isAlive() || ModStatusEffects.isStunned(stand)
                    || ModStatusEffects.isStunned(rival) || ModStatusEffects.isStunned(holder)
                    || ModStatusEffects.isStunned(wielder.body()));
        }
    }

    private static final List<Caught> CAUGHT = new ArrayList<>();

    /** For one hold: that it knows the trick it says once. */
    private static final class Mockery {
        private boolean spoken;
    }

    private BladeCatch() {}

    /** After the core has settled whom a blow hits, a user or their Stand. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onBlow(LivingIncomingDamageEvent event) {
        Wielder wielder = event.getEntity().level().isClientSide() ? null : strikerOf(event.getSource());
        if (wielder == null) {
            return;
        }
        if (HeldFast.is(wielder.holder())) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getEntity() instanceof StandEntity stand) || !catches(stand, event.getSource())) {
            return;
        }
        LivingEntity rival = StandUtil.getStandUser(stand);
        if (StoppedTime.holds(rival)) {
            return;
        }
        if (wielder.record().wasCaughtBy(rival.getUUID())) {
            mock(wielder);
            return;
        }
        wielder.record().setCaughtBy(rival.getUUID());
        event.setCanceled(true);
        CAUGHT.add(new Caught(wielder, stand, rival));
        HeldFast.begin(wielder.holder(), HOLDS_TICKS);
        HeldFast.begin(rival, HOLDS_TICKS);
        AnubisServices.cues().send(wielder.body(), Cue.CAUGHT, stand.position()
                .add(stand.getLookAngle().multiply(1, 0, 1).normalize().scale(PALMS_BEFORE_THE_BODY_BLOCKS))
                .add(0, stand.getBbHeight() * PALMS_AT_HEIGHT_SHARE, 0));
    }

    /** Whoever strikes this blow with the spirit's blade itself; null for every other harm. */
    @Nullable
    private static Wielder strikerOf(DamageSource source) {
        if (!(source.getDirectEntity() instanceof LivingEntity body) || source.getEntity() != body) {
            return null;
        }
        Wielder wielder = Wielders.of(body);
        // A Stand has another hand, feet, and Silver Chariot its rapier: the blade is only in the blows of the hand that has it.
        return wielder != null && wielder.body() == body && (wielder.lent() ? StandHands.strikesWith((StandEntity) body, wielder.hand())
                : source.getWeaponItem() == wielder.sword()) ? wielder : null;
    }

    private static boolean catches(StandEntity stand, DamageSource blow) {
        EntityActionInstance guard = stand.getCurStandAction();
        return StandLists.RIVAL.contains(stand.getStandType()) && guard != null && stand.isStandBlocking() && !stand.isAutoGuarding()
                && guard.getPhaseTick() <= CATCHES_WITHIN_TICKS && stand.canBlockDamage(blow)
                && stand.canBlockFromAngle(blow.getSourcePosition()) && !DefencePiercing.piercesGuard(blow);
    }

    private static void mock(Wielder wielder) {
        Mockery mockery = wielder.grip().state(Mockery.class, Mockery::new);
        if (!mockery.spoken) {
            mockery.spoken = true;
            AnubisServices.cues().speak(wielder.holder(), AnubisVoice.ONLY_ONCE.text());
        }
    }

    private static Vec3 wayPast(LivingEntity striker, LivingEntity rival) {
        return striker.position().subtract(rival.position()).multiply(1, 0, 1).normalize()
                .yRot((float) Math.toRadians(FLIES_ASIDE_DEGREES)).scale(FLIES_OFF_BLOCKS_PER_TICK).add(0, FLIES_UP_BLOCKS_PER_TICK, 0);
    }

    /** Whoever strikes either of them now ends it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onOtherBlow(LivingIncomingDamageEvent event) {
        for (Caught caught : CAUGHT) {
            if (caught.isAtOneEnd(event.getEntity())) {
                caught.ticksLeft = 0;
            }
        }
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        for (Caught caught : List.copyOf(CAUGHT)) {
            // Were one of them moving, they would be held fast for as long as the stop lasts.
            if (StoppedTime.holds(caught.holder) && StoppedTime.holds(caught.rival)) {
                continue;
            }
            if (!caught.isOver()) {
                caught.ticksLeft--;
                continue;
            }
            CAUGHT.remove(caught);
            HeldFast.end(caught.holder);
            HeldFast.end(caught.rival);
            if (caught.isStillHeld()) {
                breakOrTearAway(caught);
            }
        }
    }

    /** The antique sword breaks between the palms; any other sword, and what is left of a broken one, is only torn out of the hand. */
    private static void breakOrTearAway(Caught caught) {
        if (!Grips.breakBlade(caught.holder, caught.fliesOff)) {
            Grips.disarm(caught.holder, caught.fliesOff);
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        CAUGHT.clear();
    }
}
