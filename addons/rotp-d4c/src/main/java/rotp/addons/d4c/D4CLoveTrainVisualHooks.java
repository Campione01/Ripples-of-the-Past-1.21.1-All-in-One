package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;

/**
 * Lets an add-on hold D4C's own Love Train visuals for one user while it stages a scene of its own around him (R773:
 * Tusk ACT4 forcing the wall open). D4C asks before it draws such a visual, every tick or frame; with no provider
 * registered the answer is "draw" at once, so D4C alone behaves exactly as it does without this class.
 *
 * <p>A provider gets the visual's name and the Love Train user and returns true to hold it. Providers are asked in id
 * order; the first true holds. A provider that throws is passed over (the visual is drawn unless another holds it); its
 * failures are logged at the 1st, 2nd, 4th and 8th occurrence only. No client classes: a dedicated server can load it.
 * Register during client setup; an add-on without a compile dependency on D4C calls {@link #register} reflectively.</p>
 */
public final class D4CLoveTrainVisualHooks {
    /** The two rows of golden pillars along a Love Train user's facing (light-wall effect), and the pillars still up. */
    public static final String LIGHT_WALL = "light_wall";

    static final int MAX_LOGGED_FAILURES = 4;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile List<Entry> providers = List.of();

    private D4CLoveTrainVisualHooks() {}

    public static synchronized void register(ResourceLocation id, BiPredicate<String, Player> hold) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(hold, "hold");
        List<Entry> next = new ArrayList<>(providers);
        if (next.stream().anyMatch(entry -> entry.id.equals(id))) {
            throw new IllegalArgumentException("Love Train visual hook is already registered: " + id);
        }
        next.add(new Entry(id, hold));
        next.sort(Comparator.comparing(entry -> entry.id.toString()));
        providers = List.copyOf(next);
    }

    /** Whether an add-on holds this visual of this user now. */
    public static boolean held(String visual, Player owner) {
        List<Entry> current = providers;
        if (current.isEmpty()) {
            return false;
        }
        for (Entry entry : current) {
            try {
                if (entry.hold.test(visual, owner)) {
                    return true;
                }
            } catch (RuntimeException | LinkageError failure) {
                entry.failed(failure);
            }
        }
        return false;
    }

    static int providerCount() {
        return providers.size();
    }

    /** How often the provider threw, and how many of those were logged. */
    static int[] failures(ResourceLocation id) {
        for (Entry entry : providers) {
            if (entry.id.equals(id)) {
                return new int[] {entry.failures, entry.logged};
            }
        }
        return new int[] {0, 0};
    }

    private static final class Entry {
        final ResourceLocation id;
        final BiPredicate<String, Player> hold;
        int failures;
        int logged;

        Entry(ResourceLocation id, BiPredicate<String, Player> hold) {
            this.id = id;
            this.hold = hold;
        }

        synchronized void failed(Throwable failure) {
            if (failures == Integer.MAX_VALUE) {
                return;
            }
            int count = ++failures;
            if (logged < MAX_LOGGED_FAILURES && (count & (count - 1)) == 0) {
                logged++;
                LOGGER.warn("Love Train visual hook {} failed ({} times); D4C draws its own visual", id, count,
                        failure);
            }
        }
    }
}
