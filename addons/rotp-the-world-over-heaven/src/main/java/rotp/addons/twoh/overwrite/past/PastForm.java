package rotp.addons.twoh.overwrite.past;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * How something that really happened is told. What was written instead is told by {@link PastOption}. A form is the end of
 * the key of its sentence.
 */
enum PastForm {
    ORIGIN_HERE(PastKind.ORIGIN), ORIGIN_CAGE(PastKind.ORIGIN), ORIGIN_BORN(PastKind.ORIGIN), ORIGIN_BUILT(PastKind.ORIGIN),
    OWNER_SOMEBODY(PastKind.OWNER), OWNER_NONE(PastKind.OWNER),
    NAME_CALLED(PastKind.NAME), NAME_ONCE(PastKind.NAME), NAME_NEVER(PastKind.NAME),
    CONVERSION_BITTEN(PastKind.CONVERSION), CONVERSION_DROWNED(PastKind.CONVERSION), CONVERSION_STRUCK(PastKind.CONVERSION),
    CONVERSION_CHANGED(PastKind.CONVERSION), CONVERSION_CURED(PastKind.CONVERSION), CONVERSION_GROWN(PastKind.CONVERSION),
    GRUDGE_HOLDS(PastKind.GRUDGE),
    TRADE_DEAL(PastKind.VILLAGER), TRADE_DEALS(PastKind.VILLAGER), TRADE_CRAFT(PastKind.VILLAGER),
    AGE_CHILD(PastKind.AGE), AGE_ADULT(PastKind.AGE), AGE_BRED(PastKind.AGE),
    RIDING_CARRIES(PastKind.RIDING), LEASH_HELD(PastKind.RIDING), LEASH_POST(PastKind.RIDING),
    POWERS_ARROW(PastKind.POWERS), POWERS_DISC(PastKind.POWERS), POWERS_CORPSE(PastKind.POWERS), POWERS_GREW(PastKind.POWERS),
    POWERS_HAS(PastKind.POWERS), POWERS_ONCE(PastKind.POWERS),
    /** The powers beside a Stand by their own names, and one for those that nobody knows here. */
    POWERS_VAMPIRISM(PastKind.POWERS), POWERS_ZOMBIE(PastKind.POWERS), POWERS_PILLARMAN(PastKind.POWERS),
    POWERS_ULTIMATE_LIFEFORM(PastKind.POWERS), POWERS_HAMON(PastKind.POWERS), POWERS_SPIN(PastKind.POWERS), POWERS_PATH(PastKind.POWERS),
    WOUND_BLOW(PastKind.WOUND), WOUND_FIGHT(PastKind.WOUND), WOUND_SHOT(PastKind.WOUND), WOUND_BLAST(PastKind.WOUND),
    WOUND_FIRE(PastKind.WOUND), WOUND_FROST(PastKind.WOUND), WOUND_LIGHTNING(PastKind.WOUND), WOUND_FALL(PastKind.WOUND),
    WOUND_IMPACT(PastKind.WOUND), WOUND_THORNS(PastKind.WOUND), WOUND_DROWNING(PastKind.WOUND), WOUND_SUFFOCATION(PastKind.WOUND),
    WOUND_HUNGER(PastKind.WOUND), WOUND_MAGIC(PastKind.WOUND), WOUND_OTHER(PastKind.WOUND),
    /** Told of the one who struck. */
    WOUND_STRUCK(PastKind.WOUND), WOUND_STRUCK_OFTEN(PastKind.WOUND),
    HEALING_SELF(PastKind.HEALING), HEALING_BY(PastKind.HEALING),
    EFFECT_TOOK(PastKind.EFFECT), EFFECT_LEFT(PastKind.EFFECT), EFFECT_CURED(PastKind.EFFECT),
    KILL_KILLED(PastKind.KILL),
    CHASE_AFTER(PastKind.CHASE), CHASE_PROVOKED(PastKind.CHASE),
    CARE_FED(PastKind.CARE), CARE_ATE(PastKind.CARE), CARE_SHORN(PastKind.CARE), CARE_MILKED(PastKind.CARE),
    TAMED_BY(PastKind.TAMED),
    THING_TOOK(PastKind.THING), THING_TOOK_FROM(PastKind.THING), THING_LOST(PastKind.THING), THING_LOST_ALL(PastKind.THING),
    THING_BARTERED(PastKind.THING),
    MOVE_NEAR(PastKind.MOVE), MOVE_FROM(PastKind.MOVE),
    FALL_FELL(PastKind.FALL),
    BLAST_BURST(PastKind.BLAST), BLAST_CAUGHT(PastKind.BLAST),
    BLOCKS_TOOK(PastKind.BLOCKS), BLOCKS_PLACED(PastKind.BLOCKS), BLOCKS_BROKE(PastKind.BLOCKS), BLOCKS_ATE(PastKind.BLOCKS),
    REWRITTEN_STOPPED(PastKind.REWRITTEN), REWRITTEN_STOPPED_HURT(PastKind.REWRITTEN);

    private final PastKind kind;
    private final String id = name().toLowerCase(Locale.ROOT).replaceFirst("_", ".");

    PastForm(PastKind kind) {
        this.kind = kind;
    }

    String id() {
        return id;
    }

    PastFact fact() {
        return PastFact.of(kind, id);
    }

    /** For the power that somebody has beside a Stand. */
    static PastForm ofPower(String name) {
        return Arrays.stream(values()).filter(form -> form.id.equals("powers." + name)).findFirst().orElse(POWERS_PATH);
    }

    static Set<String> ids() {
        return Arrays.stream(values()).map(PastForm::id).collect(Collectors.toUnmodifiableSet());
    }
}
