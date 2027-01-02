package rotp.addons.anubis.will;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.AnubisConfig;
import rotp.addons.anubis.AnubisConfig.WillOverPlayers;
import rotp.addons.anubis.AnubisVoice;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.ledger.HolderRecord;
import rotp.addons.anubis.ledger.SpiritRecord;
import rotp.core.api.control.PlayerSteering;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;

/**
 * What the sword makes of one player for as long as its hold on them lasts: it whispers, pulls at them, takes them for a few
 * seconds and rests. The state of it that others may see stands in the {@link Grip}; how far it has come with them is written
 * into the ledger as it changes, for a body that dies takes everything else along. One for each grip.
 */
final class Mind {
    /** After a fit it can start nothing for so long, and gains nothing either. */
    static final int REST_TICKS = 240;
    private static final int LOOKS_ROUND_EVERY_TICKS = 5;
    private static final int KEEPS_UNSEEN_PREY_TICKS = 40;
    private static final int WRITES_DOWN_EVERY_TICKS = 20;
    /** From the first sign of a fit to the fit. */
    private static final int WARNS_TICKS = 20;
    /** So long it waits after that for a body in the air to come down. */
    private static final int WAITS_FOR_THE_GROUND_TICKS = 40;
    private static final int WARNS_AGAIN_AFTER_TICKS = 100;
    private static final int STROKE_COUNTS_EVERY_TICKS = 8;
    private static final int BLOW_TAKEN_COUNTS_EVERY_TICKS = 10;
    /** From the last blow dealt or taken. */
    private static final int A_FIGHT_GOES_ON_TICKS = 100;
    private static final int HAND_STAYS_LOOSE_TICKS = 60;
    private static final int CHATS_EVERY_TICKS = 1200;

    private final StandDriver driver = new StandDriver();
    private final Pull pull = new Pull();
    @Nullable
    private Fit fit;
    private int ticksSinceFit = Integer.MAX_VALUE;
    private int restTicks;
    private int comingTicks;

    @Nullable
    private LivingEntity prey;
    private int preyUnseenTicks;

    /** Ticks of this grip; whatever happens again only after a while is counted in them. */
    private int now;
    private int warnsAgainAt;
    private int strokeCountsAt;
    private int blowTakenCountsAt;
    private int fightsUntil;
    private int handLooseUntil;
    private int chatsAt;
    private float writtenErosion;

    /** How far it may go with this player now. */
    static WillOverPlayers allowedOver(ServerPlayer holder) {
        return holder.isCreative() || holder.isSpectator() || isProof(holder) ? WillOverPlayers.OFF
                : AnubisConfig.settings().willOverPlayers();
    }

    /** Whether another power keeps them from being taken. Only asks: a will that lies in wait is no attack to be answered. */
    private static boolean isProof(ServerPlayer holder) {
        return PowerEffectImmunity.test(new PowerEffectImmunity.Query(holder, null, PowerClass.STAND, AnubisAddon.id("will"),
                PowerEffectImmunity.Kind.CONTROL, PowerEffectImmunity.Intent.HARMFUL, false, null))
                != PowerEffectImmunity.Verdict.PASS;
    }

    void begin(Wielder wielder, ServerPlayer holder, boolean backAgain) {
        Grip grip = wielder.grip();
        HolderRecord known = wielder.record().holder(holder.getUUID());
        grip.setErosion(Erosion.left(known, holder.level().getGameTime()));
        if (AnubisServices.attunement().obeys(wielder)) {
            grip.setPhase(WillPhase.OBEYING);
        } else {
            restTicks = backAgain ? REST_TICKS : Math.max(0, REST_TICKS - PlayerSteering.ticksSinceHeld(holder));
            grip.setPhase(restTicks > 0 ? WillPhase.REST : WillPhase.WHISPER);
            if (known.erosionAtGameTick() == 0) {
                say(holder, AnubisVoice.MASTER_OF_THE_SWORD);
            }
        }
        writeDown(wielder);
    }

    void tick(Wielder wielder, ServerPlayer holder) {
        now++;
        Grip grip = wielder.grip();
        boolean obeys = AnubisServices.attunement().obeys(wielder);
        if (obeys || allowedOver(holder) == WillOverPlayers.OFF || BladeBonds.willShare(holder, wielder.sword()) == 0) {
            standBack(wielder, obeys ? WillPhase.OBEYING : WillPhase.WHISPER);
            return;
        }
        lookRound(wielder);
        if (fit != null) {
            EndReason over = fit.tick(wielder, holder, prey);
            if (over != null) {
                endFit(wielder, over);
            }
            return;
        }
        ticksSinceFit += ticksSinceFit == Integer.MAX_VALUE ? 0 : 1;
        if (restTicks > 0) {
            restTicks--;
            grip.setPhase(WillPhase.REST);
            return;
        }
        if (prey != null && holder.getHealth() < holder.getMaxHealth() * Erosion.BADLY_HURT_SHARE) {
            grow(wielder, Erosion.A_TICK_BADLY_HURT);
        }
        pullOrWhisper(wielder, holder);
        comeOver(wielder, holder);
        if (now % WRITES_DOWN_EVERY_TICKS == 0 && grip.erosion() != writtenErosion) {
            writeDown(wielder);
        }
    }

    /** Ends a fit if there is one; a reason that ends the grip ends everything it had begun with this holder. */
    void end(Wielder wielder, EndReason why) {
        if (fit != null) {
            endFit(wielder, why);
        }
        if (why.endsGrip()) {
            pull.letGo();
            writeDown(wielder);
        }
    }

    /** Driven out of them: nothing is left of how far it had come with them. */
    void driveOut(Wielder wielder) {
        standBack(wielder, WillPhase.WHISPER);
        wielder.grip().setErosion(0);
        writeDown(wielder);
    }

    private void standBack(Wielder wielder, WillPhase phase) {
        end(wielder, EndReason.NOT_ALLOWED);
        pull.letGo();
        prey = null;
        comingTicks = 0;
        wielder.grip().setPhase(phase);
    }

    private void lookRound(Wielder wielder) {
        LivingEntity holder = wielder.holder();
        if (prey != null && (!prey.isAlive() || prey.level() != holder.level())) {
            prey = null;
        }
        preyUnseenTicks++;
        if (now % LOOKS_ROUND_EVERY_TICKS != 0) {
            return;
        }
        LivingEntity seen = Prey.look(wielder, prey);
        if (seen != null) {
            prey = seen;
            preyUnseenTicks = 0;
        } else if (prey != null && (preyUnseenTicks > KEEPS_UNSEEN_PREY_TICKS || !Prey.wants(wielder, prey))) {
            prey = null;
        }
    }

    private void pullOrWhisper(Wielder wielder, ServerPlayer holder) {
        Grip grip = wielder.grip();
        float pullsFrom = grip.phase() == WillPhase.PULL ? Erosion.PULLS_FROM - Erosion.SLACK : Erosion.PULLS_FROM;
        if (grip.erosion() < pullsFrom) {
            grip.setPhase(WillPhase.WHISPER);
            pull.letGo();
            return;
        }
        grip.setPhase(WillPhase.PULL);
        if (prey == null) {
            pull.letGo();
        } else {
            pull.toward(holder, prey, Erosion.pullShare(grip.erosion()));
            chat(holder, AnubisVoice.THAT_ONE);
        }
    }

    /** A fit gives a sign first: they and whoever stands near have that long to do something about it. */
    private void comeOver(Wielder wielder, ServerPlayer holder) {
        if (comingTicks == 0 && now < warnsAgainAt) {
            return;
        }
        if (!wantsToComeOver(wielder.grip()) || !Fit.couldBegin(wielder, holder, prey)) {
            if (comingTicks > 0) {
                breakOffTheSign();
            }
            return;
        }
        if (comingTicks == 0) {
            AnubisServices.cues().send(holder, Cue.FIT_COMING);
            say(holder, AnubisVoice.LET_ME);
        }
        if (++comingTicks <= WARNS_TICKS || !holder.onGround() && comingTicks <= WARNS_TICKS + WAITS_FOR_THE_GROUND_TICKS) {
            return;
        }
        fit = holder.onGround() ? Fit.begin(wielder, holder, driver) : null;
        if (fit == null) {
            breakOffTheSign();
            return;
        }
        comingTicks = 0;
        pull.letGo();
        wielder.grip().setPhase(WillPhase.FIT);
        AnubisServices.cues().send(holder, Cue.FIT_BEGINS);
    }

    /** Its hold is strong enough, and there is somebody whom they can see as well. */
    private boolean wantsToComeOver(Grip grip) {
        return grip.erosion() >= Erosion.TAKES_FROM && prey != null && preyUnseenTicks < LOOKS_ROUND_EVERY_TICKS;
    }

    private void breakOffTheSign() {
        comingTicks = 0;
        warnsAgainAt = now + WARNS_AGAIN_AFTER_TICKS;
    }

    private void endFit(Wielder wielder, EndReason why) {
        LivingEntity holder = wielder.holder();
        fit.stop(holder);
        fit = null;
        ticksSinceFit = 0;
        restTicks = REST_TICKS;
        Grip grip = wielder.grip();
        grip.setPhase(WillPhase.REST);
        boolean tornFree = why == EndReason.STRUGGLED_FREE;
        grip.setErosion(grip.erosion() + (tornFree ? Erosion.AFTER_A_STRUGGLE : Erosion.AFTER_A_FIT));
        writeDown(wielder);
        AnubisServices.cues().send(holder, tornFree ? Cue.STRUGGLED_FREE : Cue.FIT_ENDS);
        if (tornFree) {
            say(holder, AnubisVoice.STUBBORN_BODY);
            AnubisServices.attunement().brokeFree(wielder);
        } else if (why == EndReason.TIME_UP) {
            say(holder, AnubisVoice.NEXT_TIME);
            AnubisServices.attunement().gaveIn(wielder);
        }
    }

    // -- The fight --------------------------------------------------------------------------------------------------------

    /** A blow of the body that has the blade has landed. */
    void hasStruck(Wielder wielder) {
        fightsUntil = now + A_FIGHT_GOES_ON_TICKS;
        if (now < strokeCountsAt) {
            return;
        }
        strokeCountsAt = now + STROKE_COUNTS_EVERY_TICKS;
        if (fit == null) {
            grow(wielder, Erosion.FOR_A_STROKE);
        } else if (fit.theyStrikeAlong()) {
            wielder.grip().setErosion(wielder.grip().erosion() + Erosion.FOR_STRIKING_ALONG);
        }
    }

    void hasKilled(Wielder wielder) {
        grow(wielder, Erosion.FOR_A_KILL);
        if (wielder.grip().phase() != WillPhase.OBEYING && wielder.grip().phase() != WillPhase.REST) {
            chat(wielder.holder(), AnubisVoice.ANOTHER_ONE);
        }
    }

    /** Somebody has struck the holder, or the Stand that has the blade. */
    void wasStruck(Wielder wielder) {
        fightsUntil = now + A_FIGHT_GOES_ON_TICKS;
        if (now >= blowTakenCountsAt) {
            blowTakenCountsAt = now + BLOW_TAKEN_COUNTS_EVERY_TICKS;
            grow(wielder, Erosion.FOR_A_BLOW_TAKEN);
        }
    }

    private void grow(Wielder wielder, float points) {
        Grip grip = wielder.grip();
        boolean free = grip.phase() == WillPhase.WHISPER || grip.phase() == WillPhase.PULL;
        if (free && wielder.holder() instanceof ServerPlayer holder && allowedOver(holder) != WillOverPlayers.OFF) {
            float added = points * BladeBonds.willShare(holder, wielder.sword());
            grip.setErosion(Erosion.grown(grip.erosion(), added, AnubisServices.attunement().weigh(holder)));
        }
    }

    private void writeDown(Wielder wielder) {
        writtenErosion = wielder.grip().erosion();
        SpiritRecord record = wielder.record();
        UUID holder = wielder.holder().getUUID();
        record.setHolder(holder, record.holder(holder).withErosion(writtenErosion, wielder.holder().level().getGameTime()));
    }

    // -- What others ask --------------------------------------------------------------------------------------------------

    /** They turn to another slot: while it pulls at them the hand sticks once and is loose for a moment then. */
    boolean letsTurnAway(Grip grip) {
        if (grip.phase() != WillPhase.PULL || now < handLooseUntil) {
            return true;
        }
        handLooseUntil = now + HAND_STAYS_LOOSE_TICKS;
        return false;
    }

    int ticksSinceFit() {
        return fit != null ? 0 : ticksSinceFit;
    }

    @Nullable
    LivingEntity prey() {
        return prey;
    }

    boolean theyFight() {
        return now < fightsUntil;
    }

    float strokeScale() {
        return fit == null ? 1 : fit.strokeScale();
    }

    boolean presses(Ability ability) {
        return driver.presses(ability);
    }

    // -- Its voice --------------------------------------------------------------------------------------------------------

    private void say(LivingEntity holder, AnubisVoice line) {
        chatsAt = now + CHATS_EVERY_TICKS;
        AnubisServices.cues().speak(holder, line.text());
    }

    /** What it does not have to say comes only when it has been silent for a while. */
    private void chat(LivingEntity holder, AnubisVoice line) {
        if (now >= chatsAt) {
            say(holder, line);
        }
    }
}
