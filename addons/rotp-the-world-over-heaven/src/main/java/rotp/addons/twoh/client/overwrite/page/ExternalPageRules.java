package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.annotation.Nullable;

/**
 * Rules for external operations, kept apart from drawing so the source contract can check whether the write may go,
 * what a refusal reads as, and how the operation list groups operations by their provider.
 */
public final class ExternalPageRules {
    private ExternalPageRules() {}

    /** Even a free write requires a server quote for the selection. */
    public static boolean canInscribe(boolean priced, boolean quoted, long price, long souls) {
        return priced && quoted && price >= 0 && price <= souls;
    }

    /** What the quote part of the detail shows. */
    public enum Notice {
        CHOOSE, PENDING, REFUSED, READY
    }

    /** A required field still empty comes first; then no answer yet; then the answer. */
    public static Notice notice(boolean missing, boolean answered, boolean priced) {
        if (missing) {
            return Notice.CHOOSE;
        }
        if (!answered) {
            return Notice.PENDING;
        }
        return priced ? Notice.READY : Notice.REFUSED;
    }

    /** A refusal says one thing: the providing mod's words when it gave some, else the reason's own. Never a bare code. */
    public static <T> T refusal(T reason, @Nullable T detail) {
        return detail != null ? detail : reason;
    }

    /** One line of the grouped list: an owner's header ({@code op} null) or an operation. */
    public record Entry<T>(@Nullable String owner, @Nullable T op) {
        public boolean header() {
            return op == null;
        }
    }

    /**
     * The built-in operations first, in their order; then one section per owning mod, sorted by the mod's shown name
     * (then its namespace), each with one header and its operations in their order. {@code ownerOf} gives null for a
     * built-in operation.
     */
    public static <T> List<Entry<T>> byOwner(List<T> ops, Function<T, String> ownerOf, Function<String, String> nameOf) {
        List<Entry<T>> out = new ArrayList<>(ops.size() + 4);
        Map<String, List<T>> owned = new LinkedHashMap<>();
        for (T op : ops) {
            String owner = ownerOf.apply(op);
            if (owner == null) {
                out.add(new Entry<>(null, op));
            }
            else {
                owned.computeIfAbsent(owner, key -> new ArrayList<>()).add(op);
            }
        }
        List<String> owners = new ArrayList<>(owned.keySet());
        owners.sort(Comparator.comparing((String owner) -> nameOf.apply(owner), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Comparator.naturalOrder()));
        for (String owner : owners) {
            out.add(new Entry<>(owner, null));
            for (T op : owned.get(owner)) {
                out.add(new Entry<>(owner, op));
            }
        }
        return out;
    }
}
