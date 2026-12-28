package rotp.addons.twoh.overwrite.past;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.InputKind;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.SubjectRef;

/**
 * What can be said to have happened instead. Its {@link #id()} is what an order names, the form of the fact that stands
 * in the past afterwards, and the end of the key of its words.
 */
public enum PastOption {
    ORIGIN_NEVER_EXISTED(PastKind.ORIGIN, Write.ELSEWHERE, Asks.NOTHING, Trait.PLAYERS),
    ORIGIN_FORMER(PastKind.ORIGIN, Write.PAST_LIFE, Asks.NOTHING),
    ORIGIN_ALWAYS_HERE(PastKind.ORIGIN, Write.PAST, Asks.NOTHING),
    ORIGIN_BUILT_BY(PastKind.ORIGIN, Write.PAST, Asks.PLAYER, Trait.MASTER),
    OWNER_YOU(PastKind.OWNER, Write.PAST, Asks.YOU, Trait.MASTER),
    OWNER_OTHER(PastKind.OWNER, Write.PAST, Asks.PLAYER, Trait.MASTER),
    OWNER_NEVER_TAMED(PastKind.OWNER, Write.PAST, Asks.NOTHING, Trait.MASTER),
    OWNER_NOBODY(PastKind.OWNER, Write.PAST, Asks.NOTHING, Trait.MASTER),
    NAME_NONE(PastKind.NAME, Write.PAST, Asks.NOTHING),
    NAME_OTHER(PastKind.NAME, Write.PAST, Asks.NAME),
    CONVERSION_NEVER_BITTEN(PastKind.CONVERSION, Write.PAST, Asks.NOTHING, Trait.LAST_WORD),
    CONVERSION_NEVER_DROWNED(PastKind.CONVERSION, Write.PAST, Asks.NOTHING, Trait.LAST_WORD),
    CONVERSION_NEVER_STRUCK(PastKind.CONVERSION, Write.PAST, Asks.NOTHING, Trait.LAST_WORD),
    CONVERSION_FORMER(PastKind.CONVERSION, Write.PAST, Asks.NOTHING, Trait.LAST_WORD),
    CONVERSION_ALWAYS(PastKind.CONVERSION, Write.PAST, Asks.NOTHING),
    GRUDGE_NEVER(PastKind.GRUDGE, Write.PAST, Asks.NOTHING, Trait.TOGETHER, Trait.TURNS_GRUDGE),
    GRUDGE_OTHER(PastKind.GRUDGE, Write.PAST, Asks.WHO, Trait.TOGETHER, Trait.TURNS_GRUDGE),
    GRUDGE_NEARBY(PastKind.GRUDGE, Write.PAST, Asks.NOTHING, Trait.TURNS_GRUDGE),
    TRADE_FORGOTTEN(PastKind.VILLAGER, Write.PAST, Asks.NOTHING, Trait.LAST_WORD),
    AGE_YOUNG(PastKind.AGE, Write.PAST, Asks.NOTHING),
    AGE_GROWN(PastKind.AGE, Write.PAST, Asks.NOTHING),
    AGE_NOT_BRED(PastKind.AGE, Write.PAST, Asks.NOTHING),
    RIDING_NO_ONE(PastKind.RIDING, Write.PAST, Asks.NOTHING),
    RIDING_BY(PastKind.RIDING, Write.PAST, Asks.WHO),
    LEASH_UNTIED(PastKind.RIDING, Write.PAST, Asks.NOTHING),
    LEASH_BY(PastKind.RIDING, Write.PAST, Asks.WHO),
    POWERS_NEVER_THIS_PATH(PastKind.POWERS, Write.ELSEWHERE, Asks.NOTHING, Trait.PLAYERS),
    POWERS_NEVER_THIS_FAR(PastKind.POWERS, Write.ELSEWHERE, Asks.NOTHING, Trait.PLAYERS),
    POWERS_NEVER_HAD(PastKind.POWERS, Write.ELSEWHERE, Asks.NOTHING, Trait.PLAYERS),
    WOUND_NEVER(PastKind.WOUND, Write.PAST, Asks.NOTHING, Trait.PLAYERS),
    WOUND_HEAVIER(PastKind.WOUND, Write.PAST_LIFE, Asks.NOTHING, Trait.PLAYERS),
    WOUND_BY(PastKind.WOUND, Write.PAST, Asks.WHO, Trait.PLAYERS, Trait.TOGETHER, Trait.TURNS_GRUDGE),
    WOUND_RETURNED(PastKind.WOUND, Write.PAST_LIFE, Asks.NOTHING, Trait.PLAYERS, Trait.NAMES),
    HEALING_NEVER(PastKind.HEALING, Write.PAST_LIFE, Asks.NOTHING, Trait.PLAYERS),
    HEALING_MORE(PastKind.HEALING, Write.PAST, Asks.NOTHING, Trait.PLAYERS),
    EFFECT_NEVER(PastKind.EFFECT, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.TOGETHER, Trait.LAST_WORD),
    EFFECT_STILL(PastKind.EFFECT, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    EFFECT_TO_GIVER(PastKind.EFFECT, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.NAMES, Trait.LAST_WORD),
    KILL_ALIVE(PastKind.KILL, Write.PAST_LIFE, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    KILL_BY(PastKind.KILL, Write.PAST, Asks.WHO, Trait.PLAYERS),
    CHASE_NEVER(PastKind.CHASE, Write.PAST, Asks.NOTHING, Trait.TOGETHER, Trait.TURNS_GRUDGE),
    CHASE_OTHER(PastKind.CHASE, Write.PAST, Asks.WHO, Trait.TOGETHER, Trait.TURNS_GRUDGE),
    CARE_UNFED(PastKind.CARE, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    CARE_UNSHORN(PastKind.CARE, Write.PAST, Asks.NOTHING, Trait.LAST_WORD),
    CARE_LACED(PastKind.CARE, Write.PAST, Asks.EFFECT, Trait.PLAYERS, Trait.LAST_WORD),
    TAMED_NEVER(PastKind.TAMED, Write.PAST, Asks.NOTHING, Trait.MASTER),
    TAMED_YOU(PastKind.TAMED, Write.PAST, Asks.YOU, Trait.MASTER),
    TAMED_OTHER(PastKind.TAMED, Write.PAST, Asks.PLAYER, Trait.MASTER),
    THING_BACK(PastKind.THING, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    THING_KEPT(PastKind.THING, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    THING_UNDONE(PastKind.THING, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    MOVE_NEVER(PastKind.MOVE, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    MOVE_HERE(PastKind.MOVE, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    FALL_NEVER(PastKind.FALL, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    FALL_UNHURT(PastKind.FALL, Write.PAST, Asks.NOTHING, Trait.PLAYERS),
    BLAST_NEVER(PastKind.BLAST, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.TOGETHER, Trait.LAST_WORD),
    BLAST_UNSCATHED(PastKind.BLAST, Write.PAST, Asks.NOTHING, Trait.PLAYERS),
    BLOCKS_UNTOUCHED(PastKind.BLOCKS, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD),
    BLOCKS_OTHER(PastKind.BLOCKS, Write.PAST, Asks.BLOCK, Trait.PLAYERS, Trait.LAST_WORD),
    REWRITTEN_NEVER_STOPPED(PastKind.REWRITTEN, Write.PAST, Asks.NOTHING, Trait.PLAYERS, Trait.LAST_WORD);

    /** Which operation writes it. */
    public enum Write {
        PAST,
        /** It gives or takes life, which costs the same in one's own Heaven. */
        PAST_LIFE,
        /** An operation that exists beside the past does it, with its own price, gate and record. */
        ELSEWHERE
    }

    /** What has to be chosen for it. */
    public enum Asks {
        NOTHING,
        /** Nothing, because it names the one who writes it. */
        YOU,
        WHO,
        /** Somebody who is a player. */
        PLAYER,
        BLOCK, EFFECT, NAME
    }

    private enum Trait {
        PLAYERS, TOGETHER, TURNS_GRUDGE,
        /** It says whose the being is, or that it is nobody's. */
        MASTER,
        /** Its words have a place for somebody who is not chosen. */
        NAMES,
        /** What it changed in the world leaves nothing else to say of the same event: it can only be taken back. */
        LAST_WORD
    }

    // What an order for it says, by these names.
    public static final String LINE = "line";
    public static final String WHO = "who";
    public static final String BLOCK = "block";
    public static final String EFFECT = "effect";
    public static final String NAME = "name";
    public static final String TOGETHER = "together";

    private static final Map<String, PastOption> BY_ID = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(PastOption::id, Function.identity()));

    private final PastKind kind;
    private final Write write;
    private final Asks asks;
    private final Set<Trait> traits = EnumSet.noneOf(Trait.class);
    private final String id = name().toLowerCase(Locale.ROOT).replaceFirst("_", ".");

    PastOption(PastKind kind, Write write, Asks asks, Trait... traits) {
        this.kind = kind;
        this.write = write;
        this.asks = asks;
        this.traits.addAll(Arrays.asList(traits));
    }

    /** Null for what is none. */
    @Nullable
    public static PastOption of(String id) {
        return BY_ID.get(id);
    }

    public String id() {
        return id;
    }

    public PastKind kind() {
        return kind;
    }

    public Write write() {
        return write;
    }

    public Asks asks() {
        return asks;
    }

    /** The fact that stands in the past when this is written. */
    PastFact fact() {
        return PastFact.of(kind, id);
    }

    /** Whether its words have a place for somebody or something. */
    boolean namesSomebody() {
        return asks != Asks.NOTHING && asks != Asks.YOU || traits.contains(Trait.NAMES);
    }

    /** Whether all that are near and hold the same, all of the same sort, or the one that burst can be taken in as well. */
    public boolean canTakeInOthers() {
        return traits.contains(Trait.TOGETHER);
    }

    /** Whether nothing else can be said of an event as long as this stands. */
    boolean isLastWord() {
        return traits.contains(Trait.LAST_WORD);
    }

    /** Whether it says whom a being is after, or that it is after nobody. */
    boolean turnsGrudge() {
        return traits.contains(Trait.TURNS_GRUDGE);
    }

    /** Whether it says whose a being is, or that it is nobody's. */
    boolean decidesMaster() {
        return traits.contains(Trait.MASTER);
    }

    /** Whether the being belongs to somebody by it. */
    boolean givesMaster() {
        return decidesMaster() && asks != Asks.NOTHING;
    }

    /** Whether somebody has to be chosen for it. */
    boolean asksWho() {
        return asks == Asks.WHO || asks == Asks.PLAYER;
    }

    /** Whether the one who writes it can be named for it. Where it says whose a being is, a choice of its own says that it is theirs. */
    public boolean canNameWriter() {
        return asksWho() && kind != PastKind.OWNER && kind != PastKind.TAMED;
    }

    /** Whether it can be said of this line; two kinds have two lines each. */
    boolean isOf(PastSubject.Live line) {
        return line.kind() == kind && (kind == PastKind.POWERS || id.startsWith(line.subject().id() + "."));
    }

    Mode mode() {
        var targets = traits.contains(Trait.PLAYERS)
                ? EnumSet.of(SubjectRef.Kind.SELF, SubjectRef.Kind.PLAYER, SubjectRef.Kind.MOB) : EnumSet.of(SubjectRef.Kind.MOB);
        var inputs = new HashMap<String, Field>();
        inputs.put(LINE, field(InputKind.TEXT, true));
        switch (asks) {
            case NOTHING, YOU -> {}
            case WHO, PLAYER -> inputs.put(WHO, field(InputKind.SUBJECT, true));
            case BLOCK -> inputs.put(BLOCK, field(InputKind.REGISTRY_ID, true));
            case EFFECT -> inputs.put(EFFECT, field(InputKind.REGISTRY_ID, true));
            case NAME -> inputs.put(NAME, field(InputKind.TEXT, true));
        }
        if (canTakeInOthers()) inputs.put(TOGETHER, field(InputKind.FLAG, false));
        return new Mode(targets, Intent.NEUTRAL, OperationSchema.SelfAccess.DIRECT, Optional.empty(), Set.of(), inputs);
    }

    private static Field field(InputKind kind, boolean required) {
        return new Field(kind, required, Optional.empty(), Set.of());
    }
}
