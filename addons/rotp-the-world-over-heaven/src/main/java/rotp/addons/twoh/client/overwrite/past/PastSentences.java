package rotp.addons.twoh.client.overwrite.past;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.overwrite.past.PastChoice;
import rotp.addons.twoh.overwrite.past.PastFact;
import rotp.addons.twoh.overwrite.past.PastKind;
import rotp.addons.twoh.overwrite.past.PastLine;
import rotp.addons.twoh.overwrite.past.PastLine.State;
import rotp.addons.twoh.overwrite.past.PastOption;
import rotp.addons.twoh.overwrite.past.PastProvider;
import rotp.addons.twoh.overwrite.past.PastWords;
import rotp.core.api.world.DimensionNames;

import net.minecraft.SharedConstants;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Puts what a past tells into sentences.
 *
 * @param reader who reads them, and is "you" in them
 * @param known which sentences the language has
 */
public record PastSentences(UUID reader, Predicate<String> known) {
    private static final int JUST_NOW_TICKS = 15 * SharedConstants.TICKS_PER_SECOND;
    private static final int YESTERDAY_TICKS = 2 * SharedConstants.TICKS_PER_GAME_DAY;
    private static final int DAYS_TICKS = 7 * SharedConstants.TICKS_PER_GAME_DAY;
    /** Where somebody comes from and what they are is told without a time. */
    private static final Set<PastKind> TIMELESS = EnumSet.of(PastKind.ORIGIN, PastKind.NAME, PastKind.CONVERSION, PastKind.POWERS);

    public PastSentences(UUID reader) {
        this(reader, key -> Language.getInstance().has(key));
    }

    /**
     * What the past says in this line. A sentence that somebody wrote has no time: the one in whose place it stands has it.
     *
     * @param dated whether the time when it was stands behind it
     */
    public Component now(PastLine line, boolean dated) {
        return line.state() == State.REWRITTEN ? sentence(key(line.now(), line), line.now(), null, null)
                : told(line.now(), line.agoTicks(), dated);
    }

    /** What it said before somebody wrote it anew, {@code dated} or not; null when nobody did, or when it said nothing. */
    @Nullable
    public Component before(PastLine line, boolean dated) {
        return line.was().map(was -> told(was, line.agoTicks(), dated)).orElse(null);
    }

    /** What this line can say instead; {@code chosen} stands for whoever or whatever has to be chosen for it. */
    public Component instead(PastLine line, PastChoice choice, Component chosen) {
        String key = key(choice.says(), line);
        return switch (choice.option().asks()) {
            case WHO, PLAYER -> sentence(key, choice.says(), chosen, null);
            case BLOCK, EFFECT, NAME -> sentence(key, choice.says(), null, chosen);
            case NOTHING, YOU -> sentence(key, choice.says(), null, null);
        };
    }

    /** The words that hold the place of what has to be chosen, as long as nothing is. */
    public static Component open(PastOption.Asks what) {
        return text("open." + switch (what) {
            case BLOCK -> "block";
            case EFFECT -> "effect";
            case NAME -> "name";
            case WHO, PLAYER, NOTHING, YOU -> "who";
        });
    }

    /**
     * The face of the button that opens what can be chosen, as long as nothing is.
     *
     * @param input {@link PastOption#WHO}, {@link PastOption#BLOCK} or {@link PastOption#EFFECT}
     */
    public static Component pick(String input) {
        return text("pick." + input);
    }

    /** What the whole of it is called. */
    public static Component title() {
        return text("title");
    }

    /** What a part of it is called; {@code group}: null for all of it. */
    public static Component filter(@Nullable PastKind.Group group) {
        return text("filter." + (group == null ? "all" : group.name().toLowerCase(Locale.ROOT)));
    }

    /** What a write on a past is called in a list of writes; empty for any other operation. */
    public static Optional<Component> row(ResourceLocation operation, String option) {
        return Optional.ofNullable(PastProvider.writes(operation) ? PastOption.of(option) : null)
                .map(said -> Component.translatable(PastWords.row(said).key()));
    }

    /** Whoever reads it, inside a sentence. */
    public static Component you() {
        return text("you");
    }

    /** Whoever reads it, where they can be chosen among others and stand alone. */
    public static Component pickYou() {
        return text("pick.you");
    }

    /** Taking in the others that hold or suffered the same. */
    public static Component together(PastOption option) {
        return text("together." + switch (option.kind()) {
            case EFFECT -> "effect";
            case BLAST -> "blast";
            default -> "near";
        });
    }

    private String key(PastFact says, PastLine line) {
        String closer = PastWords.closerKey(says, line.was().orElse(line.now()));
        return known.test(closer) ? closer : PastWords.key(says);
    }

    private Component told(PastFact fact, long agoTicks, boolean dated) {
        Component says = sentence(PastWords.key(fact), fact, null, null);
        if (!dated || agoTicks == PastLine.UNKNOWN || TIMELESS.contains(fact.kind())) {
            return says;
        }
        String when = agoTicks <= JUST_NOW_TICKS ? "now" : agoTicks < SharedConstants.TICKS_PER_MINUTE ? "moments"
                : agoTicks < SharedConstants.TICKS_PER_GAME_DAY ? "minutes" : agoTicks < YESTERDAY_TICKS ? "yesterday"
                : agoTicks < DAYS_TICKS ? "days" : "long";
        return text("ago." + when, says, Long.toString(agoTicks / SharedConstants.TICKS_PER_MINUTE));
    }

    /** {@code who} and {@code thing}: null for those of the fact. */
    private Component sentence(String key, PastFact fact, @Nullable Component who, @Nullable Component thing) {
        return Component.translatable(key, who != null ? who : who(fact), Long.toString(Math.max(1, Math.round(fact.number()))),
                thing != null ? thing : thing(fact), fact.place().map(DimensionNames::of).orElseGet(Component::empty));
    }

    private Component who(PastFact fact) {
        return fact.who().filter(being -> being.id().equals(reader)).map(being -> you())
                .or(() -> fact.who().map(being -> being.name()).filter(name -> !name.getString().isEmpty()))
                .orElseGet(() -> text("somebody"));
    }

    private static Component thing(PastFact fact) {
        Optional<Component> thing = fact.thing();
        long count = Math.round(fact.number());
        if (thing.isEmpty() || count <= 1 || fact.kind() != PastKind.THING && fact.kind() != PastKind.BLOCKS) {
            return thing.orElseGet(Component::empty);
        }
        return text(fact.kind() == PastKind.THING ? "count.things" : "count.blocks", Long.toString(count), thing.get());
    }

    private static Component text(String key, Object... with) {
        return Component.translatable(PastWords.KEYS + key, with);
    }
}
