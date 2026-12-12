package rotp.addons.d4c.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

import rotp.addons.d4c.D4CCorpseAdminPayloads;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Result;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Snapshot;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Summary;

/**
 * The registry screen's state apart from its drawing (HANDOFF-CLIENT, corpse_admin_v1): the last snapshot, the limits
 * typed but not yet sent, and one request on the wire at a time. A request asked for while one is unanswered waits and
 * goes after the answer (the newest one only). The first query names no world and the initial revision; later ones
 * use the last answer's world and revision. A denial, another world or a log-out forgets the snapshot and every typed
 * limit; a stale answer only replaces the data, so the operator checks the new counts and sends again himself.
 */
public final class D4CCorpseAdminView {
    /** Where the requests go: the screen sends payloads, the contract records them. */
    public interface Wire {
        void query(@Nullable UUID worldId, @Nullable ResourceLocation partId, int page, int pageSize, long revision);

        void limit(UUID worldId, ResourceLocation partId, int limit, long revision);
    }

    private sealed interface Request permits QueryRequest, LimitRequest {}

    private record QueryRequest(@Nullable ResourceLocation partId, int page) implements Request {}

    private record LimitRequest(ResourceLocation partId, int limit) implements Request {}

    private final Wire wire;
    @Nullable
    private Snapshot snapshot;
    @Nullable
    private Result lastResult;
    private final Map<ResourceLocation, Integer> typed = new HashMap<>();
    @Nullable
    private Request awaiting;
    @Nullable
    private Request next;

    public D4CCorpseAdminView(Wire wire) {
        this.wire = wire;
    }

    @Nullable
    public Snapshot snapshot() {
        return snapshot;
    }

    /** The last answer's result, for the status line; null before the first. */
    @Nullable
    public Result lastResult() {
        return lastResult;
    }

    public boolean waiting() {
        return awaiting != null;
    }

    public boolean mayEdit() {
        return snapshot != null && snapshot.mayEdit();
    }

    @Nullable
    public ResourceLocation selected() {
        if (next instanceof QueryRequest query) {
            return query.partId();
        }
        if (awaiting instanceof QueryRequest query) {
            return query.partId();
        }
        return snapshot != null ? snapshot.selectedPart() : null;
    }

    public boolean showingSelectedPart() {
        return snapshot != null && Objects.equals(snapshot.selectedPart(), selected());
    }

    /** The part rows in the server's order: every ordinary part, then the complete corpse. */
    public List<Summary> parts() {
        return snapshot != null ? snapshot.summaries() : List.of();
    }

    /** The complete corpse has no limit of its own and shares its parts' quota. */
    public static boolean editable(Summary summary) {
        return summary.limit() != D4CCorpseAdminPayloads.NO_LIMIT;
    }

    /** What the limit box shows: the typed value, else the server's. */
    public int shownLimit(Summary summary) {
        return typed.getOrDefault(summary.partId(), summary.limit());
    }

    public boolean typed(ResourceLocation partId) {
        return typed.containsKey(partId);
    }

    /** The −/+ beside a part: 0 to 64, only for an operator who may edit and for a part with a limit. */
    public boolean adjust(Summary summary, int delta) {
        if (!mayEdit() || !editable(summary)) {
            return false;
        }
        lastResult = null;
        int value = Math.clamp((long) shownLimit(summary) + delta, 0, D4CCorpseAdminPayloads.MAX_LIMIT);
        if (value == summary.limit()) {
            typed.remove(summary.partId());
        }
        else {
            typed.put(summary.partId(), value);
        }
        if (!summary.partId().equals(selected())) {
            select(summary.partId());
        }
        return true;
    }

    /** Whether the selected part has a typed limit to send. */
    public boolean canApply() {
        ResourceLocation part = selected();
        return mayEdit() && showingSelectedPart() && part != null && typed.containsKey(part);
    }

    public int pendingLimits() {
        return typed.size();
    }

    /** Opening the screen: the first page of every part, or of the part shown last. */
    public void open() {
        send(new QueryRequest(selected(), 1));
    }

    public void refresh() {
        send(new QueryRequest(selected(), snapshot != null ? snapshot.page() : 1));
    }

    public void select(@Nullable ResourceLocation partId) {
        send(new QueryRequest(partId, 1));
    }

    public void page(int page) {
        if (snapshot != null && page >= 1 && page <= snapshot.totalPages() && page != snapshot.page()) {
            send(new QueryRequest(selected(), page));
        }
    }

    /** Sends the selected part's typed limit against the revision on screen. */
    public void apply() {
        ResourceLocation part = selected();
        if (canApply()) {
            send(new LimitRequest(part, typed.get(part)));
        }
    }

    private void send(Request request) {
        if (waiting()) {
            next = request;
            return;
        }
        if (request instanceof LimitRequest edit && snapshot == null) {
            return;
        }
        awaiting = request;
        if (request instanceof QueryRequest q) {
            if (snapshot == null) {
                wire.query(null, null, 1, D4CCorpseAdminPayloads.DEFAULT_PAGE_SIZE,
                        D4CCorpseAdminPayloads.INITIAL_REVISION);
            }
            else {
                wire.query(snapshot.worldId(), q.partId(), q.page(), D4CCorpseAdminPayloads.DEFAULT_PAGE_SIZE,
                        snapshot.revision());
            }
        }
        else if (request instanceof LimitRequest edit) {
            wire.limit(snapshot.worldId(), edit.partId(), edit.limit(), snapshot.revision());
        }
    }

    public void accept(Result result, @Nullable Snapshot answer) {
        awaiting = null;
        lastResult = result;
        switch (result) {
            case DENIED, WRONG_WORLD -> clear();
            default -> {
                if (answer != null) {
                    snapshot = answer;
                }
                if (result == Result.APPLIED || result == Result.UNCHANGED) {
                    if (answer != null && answer.selectedPart() != null) {
                        typed.remove(answer.selectedPart());
                    }
                }
                // a typed value the server now holds is no longer a change
                if (answer != null) {
                    for (Summary s : answer.summaries()) {
                        if (typed.containsKey(s.partId()) && typed.get(s.partId()) == s.limit()) {
                            typed.remove(s.partId());
                        }
                    }
                }
            }
        }
        if (next != null) {
            Request queued = next;
            next = null;
            if (result != Result.DENIED) {
                send(queued);
            }
        }
    }

    /** Log-out, another world, a denial: nothing of the old registry stays. */
    public void clear() {
        snapshot = null;
        typed.clear();
    }

    /** Forgets the answer awaited too (a new connection). */
    public void reset() {
        clear();
        awaiting = null;
        next = null;
        lastResult = null;
    }

    /** The typed limits, for the screen's marks. */
    public List<ResourceLocation> typedParts() {
        return new ArrayList<>(typed.keySet());
    }
}
