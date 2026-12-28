package rotp.addons.anubis.will;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.AnubisConfig.WillOverPlayers;
import rotp.addons.anubis.AnubisDamageTypes;
import rotp.addons.anubis.AnubisLine;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.Weight;
import rotp.addons.anubis.api.Will;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.ledger.HolderRecord;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.ledger.SpiritRecord;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;

/**
 * The sword's say in everything: for a player it asks the {@link Mind} it has made up about them, a creature it has for as long
 * as that holds it.
 */
final class AnubisWill implements Will {
    /** Health points; never the last ones. */
    private static final float CUT_POINTS = 1;

    @Override
    public void begin(Wielder wielder, boolean backAgain) {
        if (wielder.holder() instanceof ServerPlayer holder) {
            mind(wielder.grip()).begin(wielder, holder, backAgain);
        } else {
            wielder.grip().setPhase(WillPhase.FIT);
        }
    }

    @Override
    public void tick(Wielder wielder) {
        if (wielder.holder() instanceof ServerPlayer holder) {
            mind(wielder.grip()).tick(wielder, holder);
        }
    }

    @Override
    public void end(Wielder wielder, EndReason why) {
        if (wielder.holder() instanceof ServerPlayer) {
            mind(wielder.grip()).end(wielder, why);
        }
    }

    @Override
    public int ticksSinceFit(Wielder wielder) {
        return wielder.holder() instanceof ServerPlayer ? mind(wielder.grip()).ticksSinceFit() : 0;
    }

    @Override
    @Nullable
    public LivingEntity target(Wielder wielder) {
        return wielder.holder() instanceof Mob mob ? mob.getTarget() : mind(wielder.grip()).prey();
    }

    @Override
    public boolean isAfterSomebody(Wielder wielder) {
        return wielder.grip().phase() == WillPhase.OBEYING ? mind(wielder.grip()).theyFight() : target(wielder) != null;
    }

    @Override
    public boolean spares(Wielder wielder, LivingEntity being) {
        return Prey.spares(wielder, being);
    }

    @Override
    public float strokeScale(Wielder wielder) {
        return mind(wielder.grip()).strokeScale();
    }

    @Override
    @Nullable
    public Component refuses(LivingEntity holder, ItemStack sword, HolderAct act) {
        if (!(holder instanceof ServerPlayer player)) {
            return null;
        }
        Grip grip = Grips.of(player);
        if (grip == null) {
            // A Stand has a hand that it cannot cut.
            return act != HolderAct.LEND && sticks(player, sword) ? AnubisLine.STUCK.text() : null;
        }
        if (grip.phase() == WillPhase.FIT) {
            return AnubisLine.BODY_DISOBEYS.text();
        }
        if (grip.phase() == WillPhase.OBEYING || Mind.allowedOver(player) == WillOverPlayers.OFF) {
            return null;
        }
        boolean clings = switch (act) {
            // Whoever is stunned has not thrown it: it was knocked out of their hand.
            case DROP -> !ModStatusEffects.isStunned(player);
            case SWITCH_SLOT -> !mind(grip).letsTurnAway(grip);
            default -> false;
        };
        return clings ? AnubisLine.CLINGS.text() : null;
    }

    /**
     * An ordinary hand has to pull twice before it comes out, and is cut the first time; never again after that. Only our own
     * blade sticks, and only in its scabbard.
     */
    private static boolean sticks(ServerPlayer player, ItemStack sword) {
        HostKind kind = Hosts.kindOf(sword);
        SpiritRecord record = SpiritLedger.get(player.server).spirit();
        if (record == null || !kind.hasScabbard() || kind.isBare(sword) || Mind.allowedOver(player) == WillOverPlayers.OFF) {
            return false;
        }
        HolderRecord known = record.holder(player.getUUID());
        if (known.cut() || known.drawn() || known.tamed() || AnubisServices.attunement().weigh(player).atLeast(Weight.AT_ONCE)) {
            return false;
        }
        record.setHolder(player.getUUID(), known.withCut());
        if (player.getHealth() > CUT_POINTS) {
            player.hurt(player.damageSources().source(AnubisDamageTypes.OWN_BLADE), CUT_POINTS);
        }
        AnubisServices.cues().send(player, Cue.STUCK);
        return true;
    }

    @Override
    public boolean presses(LivingEntity holder, Ability ability) {
        Grip grip = Grips.of(holder);
        return grip != null && mind(grip).presses(ability);
    }

    static Mind mind(Grip grip) {
        return grip.state(Mind.class, Mind::new);
    }

    /**
     * Both sides, for every power of the holder: in a fit their body and their Stand are the sword's. The client knows the
     * phase from the view and shows the moves as out of reach; what the will presses itself only the server knows, and lets pass.
     */
    @Nullable
    static ConditionCheck refuseHolder(Ability ability, Power<?> power, LivingEntity user) {
        // A creature keeps its powers: only its own body is the sword's.
        if (!(user instanceof Player)) {
            return null;
        }
        boolean server = !user.level().isClientSide();
        Grip grip = server ? Grips.of(user) : null;
        GripView view = server ? null : GripView.of(user);
        boolean taken = server ? grip != null && grip.phase() == WillPhase.FIT : view != null && view.phase() == WillPhase.FIT;
        if (!taken || server && mind(grip).presses(ability)) {
            return null;
        }
        return ConditionCheck.createNegative(AnubisLine.BODY_DISOBEYS.text());
    }
}
