package rotp.addons.scarymonsters.kind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;

import javax.annotation.Nullable;

import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.Instinct;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKind.Target;

/** How a kind is picked for a source, without game state, so a plain check can run it. */
public final class DinosaurKindRules {
    private DinosaurKindRules() {}

    /** The kinds a user may choose for a source of this list and size class (the Choose Dinosaur screen). */
    public static List<DinosaurKind> choices(List<DinosaurKind> kinds, KindList list, ScaryDinosaurType size) {
        List<DinosaurKind> choices = new ArrayList<>();
        for (DinosaurKind kind : kinds) {
            if (kind.list() == list && kind.fits(size)) choices.add(kind);
        }
        choices.sort(Comparator.comparing(kind -> kind.id().toString()));
        return choices;
    }

    /**
     * The virus's pick (owner: 「轉化恐龍為同體型隨機」): weighted at random among the kinds of the source's list, body and
     * size class; a body with no kind of that size keeps its family (a flyer stays a pterosaur); then any body of that
     * size. Null when the list has no kind at all.
     */
    @Nullable
    public static DinosaurKind pickRandom(List<DinosaurKind> kinds, KindList list, Body body, ScaryDinosaurType size,
            IntUnaryOperator random) {
        List<DinosaurKind> candidates = candidates(kinds, list, body, size);
        if (candidates.isEmpty()) candidates = candidates(kinds, list, body, null);
        if (candidates.isEmpty()) candidates = candidates(kinds, list, null, size);
        if (candidates.isEmpty()) candidates = candidates(kinds, list, null, null);
        return weighted(candidates, random);
    }

    /** The user's choice if it still fits the source's size class and list, else the random pick. */
    @Nullable
    public static DinosaurKind pickChosen(List<DinosaurKind> kinds, @Nullable DinosaurKind chosen, KindList list,
            Body body, ScaryDinosaurType size, IntUnaryOperator random) {
        if (chosen != null && chosen.list() == list && chosen.fits(size) && kinds.contains(chosen)) return chosen;
        return pickRandom(kinds, list, body, size, random);
    }

    /**
     * Whether an instinct hunts prey of this size class: its list says so, and a small hunter never takes on a large
     * aggressive creature (owner: 「小體型恐龍本能不主動攻擊大型有攻擊性生物」), whatever a datapack's list says.
     */
    public static boolean huntsSize(Instinct instinct, ScaryDinosaurType hunter, ScaryDinosaurType prey,
            boolean aggressive) {
        if (!instinct.active() || !instinct.hunts().contains(prey)) return false;
        return !(aggressive && hunter == ScaryDinosaurType.SMALL && prey == ScaryDinosaurType.LARGE);
    }

    /** Whether an instinct hunts this kind of creature: players, aquatic ones, monsters, or the other animals. */
    public static boolean huntsCategory(Instinct instinct, boolean player, boolean monster, boolean aquatic) {
        Set<Target> targets = instinct.targets();
        if (player) return targets.contains(Target.PLAYERS);
        if (aquatic && targets.contains(Target.AQUATIC)) return true;
        if (monster) return targets.contains(Target.MONSTERS);
        return targets.contains(Target.ANIMALS);
    }

    static List<DinosaurKind> candidates(List<DinosaurKind> kinds, KindList list, @Nullable Body body,
            @Nullable ScaryDinosaurType size) {
        List<DinosaurKind> candidates = new ArrayList<>();
        for (DinosaurKind kind : kinds) {
            if (kind.list() == list && kind.weight() > 0 && (body == null || kind.body() == body)
                    && (size == null || kind.fits(size))) {
                candidates.add(kind);
            }
        }
        candidates.sort(Comparator.comparing(kind -> kind.id().toString()));
        return candidates;
    }

    @Nullable
    private static DinosaurKind weighted(List<DinosaurKind> candidates, IntUnaryOperator random) {
        int total = 0;
        for (DinosaurKind kind : candidates) total += kind.weight();
        if (total <= 0) return null;
        int roll = random.applyAsInt(total);
        for (DinosaurKind kind : candidates) {
            roll -= kind.weight();
            if (roll < 0) return kind;
        }
        return candidates.getLast();
    }
}
