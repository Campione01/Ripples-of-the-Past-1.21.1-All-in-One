package rotp.addons.twoh.client.overwrite;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.AttributeEditorPayloads.AttributeRow;
import rotp.addons.twoh.net.AttributeEditorPayloads.Catalogue;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.SlotView;

/**
 * The page target's attribute catalogue (overwrite_attribute_query v1 / _catalogue v2): asked for the target the detail
 * shows, asked again for a new target and every {@link #AGAIN_MS} while it stays (its values move with every write), and
 * kept only for the target it was asked for.
 */
public final class AttrCatalogue {
    static final long AGAIN_MS = 2000;
    private static final int KEPT = 8;

    /** Sends one query; false when the server has no such channel. */
    public interface Wire {
        boolean ask(SessionNonce nonce, int requestId, TargetKind kind, int row);
    }

    /** What the page reads of a reply: the target's attributes, the slot kinds and its slots, the growth ways. */
    public record View(List<AttributeRow> attributes, List<String> slotIds, List<SlotView> slots, int slotMin,
            int slotMax, boolean adult, boolean baby) {
        public View {
            attributes = List.copyOf(attributes);
            slotIds = List.copyOf(slotIds);
            slots = List.copyOf(slots);
        }

        static View of(Catalogue c) {
            return new View(c.attributes(), c.slotIds(), c.slots(), c.slotMin(), c.slotMax(), c.adult(), c.baby());
        }
    }

    private static Wire wire = (nonce, requestId, kind, row) -> false;
    private static int lastId;
    @Nullable
    private static String askedFor;
    private static long askedAt;
    /** The targets of the queries still unanswered, by request id, the newest last. */
    private static final Map<Integer, String> SENT = new LinkedHashMap<>();
    @Nullable
    private static View held;
    @Nullable
    private static String heldFor;
    private static int heldId;

    private AttrCatalogue() {}

    public static void install(Wire w) {
        wire = w;
    }

    static String key(SessionNonce nonce, TargetKind kind, int row) {
        return nonce + "|" + kind + "|" + row;
    }

    /** The target's catalogue when the server has answered for it, else null; asks when it is due. */
    @Nullable
    public static View of(SessionNonce nonce, TargetKind kind, int row, long nowMs) {
        String key = key(nonce, kind, row);
        if (!key.equals(askedFor) || nowMs - askedAt >= AGAIN_MS) {
            askedFor = key;
            askedAt = nowMs;
            int id = ++lastId;
            if (wire.ask(nonce, id, kind, row)) {
                SENT.put(id, key);
                while (SENT.size() > KEPT) {
                    SENT.remove(SENT.keySet().iterator().next());
                }
            }
        }
        return key.equals(heldFor) ? held : null;
    }

    /**
     * A reply: kept when it answers a query still open for the target asked for now, and no newer reply for it came
     * first.
     */
    public static void accept(Catalogue reply) {
        accept(reply.requestId(), View.of(reply));
    }

    static void accept(int requestId, View view) {
        String key = SENT.remove(requestId);
        if (key == null || !key.equals(askedFor) || key.equals(heldFor) && requestId < heldId) {
            return;
        }
        held = view;
        heldFor = key;
        heldId = requestId;
    }

    /** A slot kind by its place in the server's list, which is the same for every target; null before its first answer. */
    @Nullable
    static String slotAt(int option) {
        return AttrUi.slotAt(held, option);
    }

    public static void reset() {
        SENT.clear();
        askedFor = null;
        held = null;
        heldFor = null;
        heldId = 0;
    }
}
