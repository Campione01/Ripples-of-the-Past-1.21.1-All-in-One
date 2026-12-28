package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.past.PastDeed.Blocks;
import rotp.addons.twoh.overwrite.past.PastDeed.Born;
import rotp.addons.twoh.overwrite.past.PastDeed.Built;
import rotp.addons.twoh.overwrite.past.PastDeed.Caught;
import rotp.addons.twoh.overwrite.past.PastDeed.Cause;
import rotp.addons.twoh.overwrite.past.PastDeed.Chased;
import rotp.addons.twoh.overwrite.past.PastDeed.Converted;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectLeft;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectTook;
import rotp.addons.twoh.overwrite.past.PastDeed.Exploded;
import rotp.addons.twoh.overwrite.past.PastDeed.Fed;
import rotp.addons.twoh.overwrite.past.PastDeed.Fell;
import rotp.addons.twoh.overwrite.past.PastDeed.Healed;
import rotp.addons.twoh.overwrite.past.PastDeed.Killed;
import rotp.addons.twoh.overwrite.past.PastDeed.Milked;
import rotp.addons.twoh.overwrite.past.PastDeed.Moved;
import rotp.addons.twoh.overwrite.past.PastDeed.Named;
import rotp.addons.twoh.overwrite.past.PastDeed.Shorn;
import rotp.addons.twoh.overwrite.past.PastDeed.StandGained;
import rotp.addons.twoh.overwrite.past.PastDeed.Stopped;
import rotp.addons.twoh.overwrite.past.PastDeed.Tamed;
import rotp.addons.twoh.overwrite.past.PastDeed.Thing;
import rotp.addons.twoh.overwrite.past.PastDeed.Traded;
import rotp.addons.twoh.overwrite.past.PastDeed.Wound;
import rotp.addons.twoh.overwrite.past.PastOption.Asks;
import rotp.addons.twoh.overwrite.past.PastSubject.Live;
import rotp.addons.twoh.overwrite.race.RaceChange;

/**
 * What can be said instead of a line of one being's past. What makes no sense for the line is not among it; whether the rest
 * can be done at the moment is up to the plan, see {@link PastList#of}.
 */
final class PastChoices {
    private static final ResourceLocation ERASE = TheWorldOverHeavenAddon.id("erase");
    private static final ResourceLocation REVIVE = TheWorldOverHeavenAddon.id("revive");
    private static final ResourceLocation STAND_ERASE = TheWorldOverHeavenAddon.id("stand_erase");
    private static final ResourceLocation STAND_AWAKENING = TheWorldOverHeavenAddon.id("stand_awakening");

    private final ServerPlayer reader;
    private final LivingEntity being;
    private final PastLog log;
    /** Those that can be taken in as well, when they hold or suffered the same. */
    private final List<Mob> near;
    // Of the line that is looked at just now.
    private PastSubject subject;
    private PastFact shown;
    private List<PastChoice> offered;

    PastChoices(ServerPlayer reader, LivingEntity being, PastLog log) {
        this.reader = reader;
        this.being = being;
        this.log = log;
        near = PastHunts.near(being);
    }

    /**
     * @param shown what the past says of the entry now
     * @param tells the line of the present that it stands for, whose own choices come along; null for none
     */
    List<PastChoice> of(PastEntry entry, PastFact shown, @Nullable Live tells) {
        begin(PastSubject.entry(entry.key()), shown);
        PastOption said = PastOption.of(shown.form());
        if (said == null || !said.isLastWord()) entry(entry, tells);
        return offered;
    }

    /** Of a line that the game itself shows. */
    List<PastChoice> of(PastSubject line, PastFact shown) {
        begin(line, shown);
        live(line.live());
        return offered;
    }

    private void begin(PastSubject line, PastFact says) {
        subject = line;
        shown = says;
        offered = new ArrayList<>();
    }

    private void offer(PastOption option) {
        offer(option, option.fact(), false);
    }

    private void offer(PastOption option, PastFact says, boolean together) {
        // It says so already.
        if (option.asks() == Asks.NOTHING && shown.form().equals(option.id())) return;
        offered.add(new PastChoice(subject, option, says, together, Optional.empty()));
    }

    private void elsewhere(PastOption option, PastFact says, ResourceLocation through) {
        offered.add(new PastChoice(subject, option, says, false, Optional.of(through)));
    }

    /** What is offered here is written on the line of the present and not on the entry. */
    private void onLine(Live line, Runnable offers) {
        PastSubject entry = subject;
        subject = line.subject();
        offers.run();
        subject = entry;
    }

    private void live(Live line) {
        switch (line) {
            case ORIGIN -> origin(null);
            case OWNER -> {
                masters((Mob) being, PastOption.OWNER_YOU, PastOption.OWNER_OTHER, PastOption.OWNER_NEVER_TAMED);
                nobodys((Mob) being);
            }
            case NAME -> name();
            case CONVERSION -> PastPresent.converted((Mob) being).ifPresent(this::conversion);
            case GRUDGE -> {
                PastRewrite rewrite = PastOption.of(shown.form()) == null ? null : log.rewriteOf(subject);
                hunt(rewrite == null ? shown.who() : rewrite.was().flatMap(PastFact::who), PastOption.GRUDGE_NEVER, PastOption.GRUDGE_OTHER);
                offer(PastOption.GRUDGE_NEARBY);
            }
            case TRADE -> offer(PastOption.TRADE_FORGOTTEN);
            case AGE -> age((Mob) being);
            case RIDING -> {
                offer(PastOption.RIDING_NO_ONE);
                if (PastTiePlans.canCarry((Mob) being)) offer(PastOption.RIDING_BY);
            }
            case LEASH -> {
                offer(PastOption.LEASH_UNTIED);
                if (((Mob) being).canBeLeashed()) offer(PastOption.LEASH_BY);
            }
            case STAND -> stand();
            case RACE -> elsewhere(PastOption.POWERS_NEVER_THIS_PATH, PastOption.POWERS_NEVER_THIS_PATH.fact(), RaceChange.ID);
        }
    }

    private void entry(PastEntry entry, @Nullable Live tells) {
        switch (entry.deed()) {
            case Built built -> origin(entry);
            case Born born -> origin(entry);
            // Only the last name, the last master and the Stand it has can still be other ones.
            case Named named -> {
                if (tells != null) name();
            }
            case Converted change -> conversion(change);
            case Traded traded -> offer(PastOption.TRADE_FORGOTTEN);
            case StandGained gained -> {
                if (tells != null) stand();
            }
            case Wound wound -> wound(entry.other());
            case Healed healed -> {
                if (being != reader) offer(PastOption.HEALING_NEVER);
                offer(PastOption.HEALING_MORE);
            }
            case EffectTook took -> {
                offer(PastOption.EFFECT_NEVER, PastOption.EFFECT_NEVER.fact(), !PastFightPlans.ofTheSameSort(being, log, entry).isEmpty());
                entry.other().ifPresent(giver -> offer(PastOption.EFFECT_TO_GIVER, PastOption.EFFECT_TO_GIVER.fact().by(giver), false));
            }
            case EffectLeft left -> offer(PastOption.EFFECT_STILL);
            case Killed killed -> entry.other().ifPresent(this::kill);
            case Chased chased -> {
                hunt(entry.other(), PastOption.CHASE_NEVER, PastOption.CHASE_OTHER);
                if (tells != null) onLine(tells, () -> offer(PastOption.GRUDGE_NEARBY));
            }
            case Fed fed -> {
                offer(PastOption.CARE_UNFED);
                offer(PastOption.CARE_LACED);
            }
            case Shorn shorn -> offer(PastOption.CARE_UNSHORN);
            case Milked milked -> {}
            case Tamed tamed -> {
                if (!log.isOutdone(entry)) masters((Mob) being, PastOption.TAMED_YOU, PastOption.TAMED_OTHER, PastOption.TAMED_NEVER);
                if (tells != null) onLine(tells, () -> nobodys((Mob) being));
            }
            case Thing thing -> thing(thing);
            case Moved moved -> {
                offer(PastOption.MOVE_NEVER);
                if (being != reader) offer(PastOption.MOVE_HERE);
            }
            case Fell fell -> {
                offer(PastOption.FALL_NEVER);
                offer(PastOption.FALL_UNHURT);
            }
            case Exploded exploded -> blast(exploded.blast());
            case Caught caught -> {
                blast(caught.blast());
                offer(PastOption.BLAST_UNSCATHED);
            }
            case Blocks blocks -> {
                offer(PastOption.BLOCKS_UNTOUCHED);
                offer(PastOption.BLOCKS_OTHER);
            }
            case Stopped stopped -> {
                if (stopped.health() + stopped.golden() > 0) offer(PastOption.REWRITTEN_NEVER_STOPPED);
            }
        }
    }

    private void origin(@Nullable PastEntry entry) {
        elsewhere(PastOption.ORIGIN_NEVER_EXISTED, PastOption.ORIGIN_NEVER_EXISTED.fact(), ERASE);
        if (!(being instanceof Mob mob)) return;
        if (PastOriginPlans.isBuilt(mob, entry)) offer(PastOption.ORIGIN_FORMER);
        if (!shown.is(PastForm.ORIGIN_HERE) && !shown.is(PastForm.ORIGIN_BORN)) offer(PastOption.ORIGIN_ALWAYS_HERE);
        if (PastOriginPlans.isConstruct(mob)) offer(PastOption.ORIGIN_BUILT_BY);
    }

    private void masters(Mob mob, PastOption yours, PastOption another, PastOption never) {
        Optional<UUID> master = PastTies.masterOf(mob);
        if (master.filter(reader.getUUID()::equals).isEmpty()) offer(yours, yours.fact().by(PastBeing.of(reader)), false);
        offer(another);
        if (master.isPresent()) offer(never);
    }

    private void nobodys(Mob mob) {
        if (PastTies.masterOf(mob).isPresent()) offer(PastOption.OWNER_NOBODY);
    }

    private void name() {
        if (being.hasCustomName()) offer(PastOption.NAME_NONE);
        offer(PastOption.NAME_OTHER);
    }

    private void conversion(Converted change) {
        // It has that shape again.
        if (change.cause() != Cause.STRUCK && change.former().equals(PastShape.typeOf(being))) return;
        offer(PastShapePlans.undone(change.cause()));
        offer(PastOption.CONVERSION_ALWAYS);
    }

    private void hunt(Optional<PastBeing> foe, PastOption never, PastOption another) {
        boolean together = foe.filter(one -> near.stream().anyMatch(mob -> PastGrudge.of(mob).isAgainst(one.id()))).isPresent();
        offer(never, never.fact(), together);
        offer(another, another.fact(), together);
    }

    private void age(Mob mob) {
        if (PastAge.canBecome(mob, true)) offer(PastOption.AGE_YOUNG);
        if (PastAge.canBecome(mob, false)) offer(PastOption.AGE_GROWN);
        if (mob instanceof AgeableMob ageable && ageable.getAge() > 0) offer(PastOption.AGE_NOT_BRED);
    }

    /** Nobody writes on their own Stand. */
    private void stand() {
        if (being == reader) return;
        elsewhere(PastOption.POWERS_NEVER_THIS_FAR, PastOption.POWERS_NEVER_THIS_FAR.fact(), STAND_AWAKENING);
        elsewhere(PastOption.POWERS_NEVER_HAD, PastOption.POWERS_NEVER_HAD.fact(), STAND_ERASE);
    }

    private void wound(Optional<PastBeing> attacker) {
        offer(PastOption.WOUND_NEVER);
        if (being != reader) offer(PastOption.WOUND_HEAVIER);
        offer(PastOption.WOUND_BY, PastOption.WOUND_BY.fact(),
                attacker.filter(one -> near.stream().anyMatch(mob -> PastFightPlans.lastWoundBy(mob, one.id()) != null)).isPresent());
        if (attacker.filter(one -> !one.id().equals(reader.getUUID())).isPresent()) {
            offer(PastOption.WOUND_RETURNED, PastOption.WOUND_RETURNED.fact().by(attacker), false);
        }
    }

    private void kill(PastBeing dead) {
        PastFact alive = PastOption.KILL_ALIVE.fact().by(dead);
        ServerPlayer player = reader.server.getPlayerList().getPlayer(dead.id());
        if (dead.player()) {
            // A player comes back in their own way, as long as they are dead; where that is for good they look on meanwhile.
            if (player == null || !player.isAlive() || player.isSpectator()) elsewhere(PastOption.KILL_ALIVE, alive, REVIVE);
        } else if (dead.find(reader.server) == null) {
            offer(PastOption.KILL_ALIVE, alive, false);
        }
        offer(PastOption.KILL_BY);
    }

    /** What another player has stays theirs. */
    private void thing(Thing thing) {
        boolean theirs = being instanceof Player && being != reader;
        switch (thing.act()) {
            case TOOK -> {
                if (!theirs) offer(PastOption.THING_BACK);
            }
            case LOST -> {
                if (being instanceof Player) offer(PastOption.THING_KEPT);
            }
            case BARTERED -> {
                if (!theirs) offer(PastOption.THING_UNDONE);
            }
        }
    }

    private void blast(UUID blast) {
        boolean burst = PastGroundPlans.crater(reader, being, blast).filter(crater -> crater.burst().isPresent()).isPresent();
        offer(PastOption.BLAST_NEVER, PastOption.BLAST_NEVER.fact(), burst);
    }
}
