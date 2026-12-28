package rotp.addons.anubis.taming;

import java.util.Objects;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Attunement;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.Weight;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.ledger.HolderRecord;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Whom the spirit obeys. Before some it bows as they draw it, its rival it resists once, and others have to win it over in a trial
 * of several rounds: a round is won by tearing oneself out of a fit or by slaying somebody strong with the blade, and lost by
 * letting a fit run its full time. How far each player has come, and that it obeys them, stands in the ledger and stays there
 * while others have the sword. Server thread only.
 */
final class Taming implements Attunement {
    static final int SHORT_TRIAL_ROUNDS = 3;
    static final int LONG_TRIAL_ROUNDS = 6;
    /** From here on a creature is somebody to boast about whatever it is: 20 is a zombie, 100 a ravager. */
    private static final float STRONG_FROM_HEALTH_POINTS = 80;

    @Override
    public Weight weigh(LivingEntity holder) {
        return holder instanceof Player player ? Weighing.weigh(player) : Weight.NONE;
    }

    @Override
    public boolean obeys(Wielder wielder) {
        return known(wielder).tamed() || wielder.holder() instanceof Player player && Weighing.commandsInResolve(player);
    }

    @Override
    public void drawn(Wielder wielder) {
        HolderRecord known = known(wielder);
        if (!(wielder.holder() instanceof ServerPlayer holder) || known.tamed()) {
            return;
        }
        if (Weighing.isRival(holder) && !Weighing.isObeyedByBlood(holder)) {
            // Whatever else speaks for them: this one it does not follow without having tried.
            if (known.rivalResisted()) {
                obey(wielder, TamingVoice.CANNOT_BEAT_YOU);
            } else {
                resist(wielder, holder);
            }
            return;
        }
        Weight weight = weigh(holder);
        if (weight == Weight.AT_ONCE) {
            obey(wielder, Weighing.isSwornTo(holder) ? TamingVoice.SWORN_TO_THE_WORLD : TamingVoice.SUCH_STRENGTH);
        } else if (isOnTrial(weight) && known.trialPoints() >= rounds(weight, wielder)) {
            // They have grown stronger since they won their rounds, and fewer are enough for it now.
            obey(wielder, TamingVoice.YOU_WIN);
        }
    }

    private static void resist(Wielder wielder, ServerPlayer holder) {
        long now = holder.level().getGameTime();
        write(wielder, known(wielder).withRivalResisted().withErosion(Grip.MAX_EROSION, now));
        AnubisServices.cues().send(wielder.body(), Cue.SPIRIT);
        StandPower power = Objects.requireNonNull(StandPower.get(holder));
        AnubisServices.cues().speak(holder, TamingVoice.IT_CANNOT_BE.text(power.getPowerType().getName(power)));
    }

    @Override
    public void brokeFree(Wielder wielder) {
        winRound(wielder);
    }

    @Override
    public void gaveIn(Wielder wielder) {
        HolderRecord known = known(wielder);
        write(wielder, known.withTrialPoints(known.trialPoints() - 1));
    }

    /** To be asked last, and only for a death that nothing has prevented. */
    void onDeath(LivingDeathEvent event) {
        DamageSource source = event.getSource();
        LivingEntity slain = event.getEntity();
        if (slain.level().isClientSide() || BladeBonds.applying() || !(source.getDirectEntity() instanceof LivingEntity body)) {
            return;
        }
        Wielder wielder = Wielders.of(body);
        // In a fit it is the sword that slays them.
        if (wielder != null && wielder.body() == body && wielder.grip().phase() != WillPhase.FIT && isByTheBlade(source, wielder)
                && isStrong(slain)) {
            winRound(wielder);
        }
    }

    /** Whoever has it in their off hand can also strike with the other. */
    private static boolean isByTheBlade(DamageSource source, Wielder wielder) {
        return wielder.lent() || source.getWeaponItem() == wielder.sword();
    }

    private static boolean isStrong(LivingEntity being) {
        if (being instanceof StandEntity || CreatureBonds.isBonded(being) || being instanceof IronGolem golem && golem.isPlayerCreated()) {
            return false;
        }
        StandPower stand = StandPower.get(being);
        return stand != null && stand.hasPower() || Weighing.byPower(being) != Weight.NONE || BossLikeEntities.is(being)
                || being.getMaxHealth() >= STRONG_FROM_HEALTH_POINTS;
    }

    private void winRound(Wielder wielder) {
        HolderRecord known = known(wielder);
        if (!(wielder.holder() instanceof ServerPlayer holder) || known.tamed()) {
            return;
        }
        Weight weight = weigh(holder);
        if (Weighing.isRival(holder) || weight == Weight.AT_ONCE) {
            obey(wielder, TamingVoice.CANNOT_BEAT_YOU);
        } else if (isOnTrial(weight)) {
            int won = known.trialPoints() + 1;
            write(wielder, known.withTrialPoints(won));
            if (won >= rounds(weight, wielder)) {
                obey(wielder, TamingVoice.YOU_WIN);
            } else {
                AnubisServices.cues().send(wielder.body(), Cue.SPIRIT);
                AnubisServices.cues().speak(holder, TamingVoice.NOT_BAD.text());
            }
        }
    }

    private static boolean isOnTrial(Weight weight) {
        return weight == Weight.LONG_TRIAL || weight == Weight.SHORT_TRIAL;
    }

    private static int rounds(Weight trial, Wielder wielder) {
        int rounds = trial == Weight.LONG_TRIAL ? LONG_TRIAL_ROUNDS : SHORT_TRIAL_ROUNDS;
        return Math.max(1, (int) Math.ceil(rounds * BladeBonds.willShare(wielder.holder(), wielder.sword())));
    }

    /** For good. */
    private static void obey(Wielder wielder, TamingVoice line) {
        write(wielder, known(wielder).withTamed(true));
        AnubisServices.cues().send(wielder.body(), Cue.TAMED);
        AnubisServices.cues().speak(wielder.holder(), line.text());
    }

    private static HolderRecord known(Wielder wielder) {
        return wielder.record().holder(wielder.holder().getUUID());
    }

    private static void write(Wielder wielder, HolderRecord known) {
        wielder.record().setHolder(wielder.holder().getUUID(), known);
    }
}
