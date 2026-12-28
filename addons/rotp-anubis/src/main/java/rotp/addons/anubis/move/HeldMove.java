package rotp.addons.anubis.move;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.Moving;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.core.init.ModStatusEffects;

/**
 * The holder lays the blades across each other and keeps the button down until the spirit has gone over. Until its last moment
 * nothing has changed: letting go, a blow, a stun or another thing in either hand breaks it off. Server thread only.
 */
final class HeldMove implements Moving {
    /** Lies on the grip, so that it is gone with it. */
    private static final class Crossing {
        private boolean underWay;
        private ItemStack from = ItemStack.EMPTY;
        private ItemStack into = ItemStack.EMPTY;
        private int ticks;

        void begin(Wielder wielder) {
            underWay = true;
            from = wielder.sword();
            into = inOtherHand(wielder);
            ticks = 0;
        }

        void end() {
            underWay = false;
            from = ItemStack.EMPTY;
            into = ItemStack.EMPTY;
        }

        /** The very same two, each where it was. */
        boolean areCrossed(Wielder wielder) {
            return wielder.sword() == from && inOtherHand(wielder) == into;
        }
    }

    private final HostTrail trail;

    HeldMove(HostTrail trail) {
        this.trail = trail;
    }

    @Override
    public Outcome start(Wielder wielder) {
        Crossing crossing = crossing(wielder);
        if (crossing.underWay) {
            return Outcome.BUSY;
        }
        Outcome check = Grips.checkMoveOver(wielder.holder());
        if (check.done()) {
            crossing.begin(wielder);
            AnubisServices.cues().send(wielder.body(), Cue.MOVE_BEGINS);
        }
        return check;
    }

    @Override
    public void release(Wielder wielder) {
        stop(wielder);
    }

    @Override
    public void tick(Wielder wielder) {
        Crossing crossing = crossing(wielder);
        if (!crossing.underWay) {
            return;
        }
        LivingEntity holder = wielder.holder();
        if (!crossing.areCrossed(wielder) || ModStatusEffects.isStunned(holder)) {
            stop(wielder);
            return;
        }
        crossing.ticks++;
        if (crossing.ticks < HOLD_TICKS) {
            return;
        }
        crossing.end();
        if (Grips.moveOver(holder).tell(holder).done()) {
            trail.moved(wielder.sword(), inOtherHand(wielder), holder.getUUID());
        } else {
            AnubisServices.cues().send(wielder.body(), Cue.MOVE_BROKEN_OFF);
        }
    }

    @Override
    public void stop(Wielder wielder) {
        Crossing crossing = crossing(wielder);
        if (crossing.underWay) {
            crossing.end();
            AnubisServices.cues().send(wielder.body(), Cue.MOVE_BROKEN_OFF);
        }
    }

    /** Hunger, poison and fire do not break it off: only what somebody or something has struck them with. */
    void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer struck)) {
            return;
        }
        DamageSource source = event.getSource();
        boolean landed = event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0;
        Wielder wielder = landed && (source.getDirectEntity() != null || source.getEntity() != null) ? Wielders.of(struck) : null;
        if (wielder != null) {
            stop(wielder);
        }
    }

    private static Crossing crossing(Wielder wielder) {
        return wielder.grip().state(Crossing.class, Crossing::new);
    }

    private static ItemStack inOtherHand(Wielder wielder) {
        InteractionHand other = Wielders.other(wielder.hand());
        return wielder.holder().getItemInHand(other);
    }
}
