package rotp.addons.tusk.effect;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import net.minecraft.world.entity.LivingEntity;

/** What other Stands say about Infinite Rotation; they register through TuskSpinApi. */
public final class InfiniteSpinRules {
    private static final List<Predicate<LivingEntity>> PAUSES = new CopyOnWriteArrayList<>();
    private static final List<Predicate<LivingEntity>> SHELTERS = new CopyOnWriteArrayList<>();

    private InfiniteSpinRules() {}

    public static void addPause(Predicate<LivingEntity> braced) {
        PAUSES.add(braced);
    }

    public static void addShelter(Predicate<LivingEntity> sheltered) {
        SHELTERS.add(sheltered);
    }

    static boolean paused(LivingEntity user) {
        return any(PAUSES, user);
    }

    static boolean sheltered(LivingEntity user) {
        return any(SHELTERS, user);
    }

    private static boolean any(List<Predicate<LivingEntity>> rules, LivingEntity user) {
        for (Predicate<LivingEntity> rule : rules) {
            if (rule.test(user)) {
                return true;
            }
        }
        return false;
    }
}
