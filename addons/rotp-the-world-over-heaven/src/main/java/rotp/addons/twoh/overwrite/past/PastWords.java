package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.Optional;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;
import rotp.core.api.overwrite.OperationSchema.Label;

/** Where the words of a past are: in the language files, under the form of the fact. Nothing here is a sentence. */
public final class PastWords {
    public static final String KEYS = "past.rotp_twoh.";
    /** For a name that has a place for somebody in it, the same said without. */
    private static final String ROWS = KEYS + "row.";
    private static final String YOU = ".you";
    private static final String OTHER = ".other";
    private static final String NEEDS = KEYS + "needs";
    /** Grade X: the game's languages go no further. */
    private static final int LAST_NUMBERED_AMPLIFIER = 9;

    private PastWords() {}

    /**
     * The key of the sentence that tells this fact. Every sentence takes the same four and leaves out what it has no use for:
     * the other being, the number, the thing, the place. What was written as "yours" names its writer, since not everybody who
     * reads it is the one.
     */
    public static String key(PastFact fact) {
        String form = fact.form();
        return KEYS + (form.endsWith(YOU) ? form.substring(0, form.length() - YOU.length()) + OTHER : form);
    }

    /**
     * The key of a sentence that says the same as {@link #key} and speaks of what happened: a shot that never hit, a blow that
     * never landed. Only some facts have one.
     */
    public static String closerKey(PastFact says, PastFact happened) {
        return key(says) + happened.form().substring(happened.form().indexOf('.'));
    }

    /** What is missing of the Saint's Corpse. No language has words for it: whoever shows it reads it with {@link #needed}. */
    static Label needs(Requirement missing) {
        return new Label(NEEDS, List.of(missing.part() == null ? "" : missing.part().toString(), Integer.toString(missing.minimumParts()),
                Boolean.toString(missing.allNine())));
    }

    /** Empty for any other label. */
    public static Optional<Requirement> needed(Label label) {
        if (!label.key().equals(NEEDS)) return Optional.empty();
        String part = label.arguments().getFirst();
        return Optional.of(new Requirement(part.isEmpty() ? null : ResourceLocation.parse(part), Integer.parseInt(label.arguments().get(1)),
                Boolean.parseBoolean(label.arguments().get(2))));
    }

    /**
     * An effect with its grade, as the game's list of effects in the inventory writes it: a grade it has no numeral for is left out.
     *
     * @param amplifier 0 for the first grade, which is not told either
     */
    public static Component effect(MobEffect effect, int amplifier) {
        Component name = effect.getDisplayName();
        return amplifier < 1 || amplifier > LAST_NUMBERED_AMPLIFIER ? name : Component.translatable("potion.withAmplifier", name,
                Component.translatable("enchantment.level." + (amplifier + 1)));
    }

    /** What a rewrite is called in a list of writes. */
    public static Label row(PastOption option) {
        return new Label((option.namesSomebody() ? ROWS : KEYS) + option.id(), List.of());
    }
}
