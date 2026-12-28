package rotp.addons.twoh.client.overwrite.line;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * Something about a {@link LineWay} that he can set, and what he can set it to. It is moved with {@link TruthLines#change};
 * the {@link LineChange}s it answers to are named at each kind. What it is set to is a word that says itself what it is
 * about, so it has no caption.
 */
public sealed interface LineControl {
    /** Names the control within its way. */
    String id();

    /** What it is set to now; words that leave it open while nothing is. */
    Component word();

    /** One of a few ({@link LineChange.Pick}, {@link LineChange.Turn}); {@code chosen} is the option's id. */
    record Choice(String id, List<Option> options, String chosen) implements LineControl {
        public Choice {
            Objects.requireNonNull(id);
            Objects.requireNonNull(chosen);
            options = List.copyOf(options);
        }

        @Override
        public Component word() {
            for (Option option : options) {
                if (option.id().equals(chosen)) {
                    return option.word();
                }
            }
            return Component.empty();
        }
    }

    /** An option of a {@link Choice}; {@code lock} says why it cannot be taken, null when it can. */
    record Option(String id, Component word, @Nullable Component lock) {
        public Option {
            Objects.requireNonNull(id);
            Objects.requireNonNull(word);
        }

        public Option(String id, Component word) {
            this(id, word, null);
        }
    }

    /**
     * An amount between two ends ({@link LineChange.Turn} by steps, {@link LineChange.Slide} to a place,
     * {@link LineChange.Pick} to one of its stops). Its steps, and whether they are even, are the source's own; a view
     * only knows how far from one end to the other a place is.
     *
     * @param set     what it is set to
     * @param present what the target has now; null when it has no such amount
     * @param least   the word for the lower end
     * @param most    the word for the upper end
     * @param stops   the places to begin with (full, half, one left), from the most to the least; never empty beside a target
     */
    record Amount(String id, Mark set, @Nullable Mark present, Component least, Component most, List<Stop> stops)
            implements LineControl {
        public Amount {
            Objects.requireNonNull(id);
            Objects.requireNonNull(set);
            Objects.requireNonNull(least);
            Objects.requireNonNull(most);
            stops = List.copyOf(stops);
        }

        @Override
        public Component word() {
            return set.word();
        }
    }

    /**
     * A place on the way from the least of an {@link Amount} to the most.
     *
     * @param fraction from 0, the lower end, to 1; a value beyond an end stands at that end
     * @param word     the value itself, as short as it can be said
     */
    record Mark(double fraction, Component word) {
        public Mark {
            Objects.requireNonNull(word);
            fraction = Math.clamp(fraction, 0, 1);
        }
    }

    /** A named place of an {@link Amount}; {@code chosen} when the amount is set to it now. */
    record Stop(String id, Component word, double fraction, boolean chosen) {
        public Stop {
            Objects.requireNonNull(id);
            Objects.requireNonNull(word);
        }
    }

    /**
     * One of many ({@link LineChange.Pick} with an entry's id), listed by {@link TruthLines#entries}.
     *
     * @param word   the name of what is picked, or words for anything while nothing is
     * @param picked whether anything is; until then nothing can be written
     * @param icon   its picture
     * @param window for entries that are known by their pictures: they are picked from a grid in a window of its own. Null for
     *               those known by their names, which are looked up in a list
     */
    record Picker(String id, Component word, boolean picked, LineIcon icon, @Nullable Window window) implements LineControl {
        public Picker {
            Objects.requireNonNull(id);
            Objects.requireNonNull(word);
            Objects.requireNonNull(icon);
        }
    }

    /**
     * The window a {@link Picker} has: the ways of one line that have one share it, a tab for each.
     *
     * @param title what is done with what is picked, such as taking it out, where tabs share the same entries; null where the
     *              tab and its entries say it themselves
     * @param tab   the picture of its tab
     */
    record Window(@Nullable Component title, LineIcon tab) {
        /** So many entries stand in a row, as in the game's own chests and bags. */
        public static final int COLUMNS = 9;

        public Window {
            Objects.requireNonNull(tab);
        }
    }

    /**
     * Something that is so or not ({@link LineChange.Pick} with the control's own id turns it over). There are no words for
     * its being off.
     *
     * @param name   what holds while it is on, a few words
     * @param lock   why it cannot be on; null when it can
     * @param shared it goes for all that he writes on this target: a view has it once below a list of ways, and it is the
     *               same whichever of them it is turned on
     */
    record Switch(String id, Component name, boolean on, @Nullable Component lock, boolean shared) implements LineControl {
        public Switch {
            Objects.requireNonNull(id);
            Objects.requireNonNull(name);
        }

        /** One that goes for its own way only. */
        public Switch(String id, Component name, boolean on, @Nullable Component lock) {
            this(id, name, on, lock, false);
        }

        @Override
        public Component word() {
            return on ? name : Component.empty();
        }
    }

    /**
     * A typed text ({@link LineChange.Type}).
     *
     * @param hint    what belongs here; it holds the place open while nothing is typed
     * @param problem why the text cannot be used as it is; null when it can
     */
    record Typed(String id, String text, int maxLength, Component hint, @Nullable Component problem)
            implements LineControl {
        public Typed {
            Objects.requireNonNull(id);
            Objects.requireNonNull(text);
            Objects.requireNonNull(hint);
        }

        @Override
        public Component word() {
            return text.isEmpty() ? hint : Component.literal(text);
        }
    }
}
