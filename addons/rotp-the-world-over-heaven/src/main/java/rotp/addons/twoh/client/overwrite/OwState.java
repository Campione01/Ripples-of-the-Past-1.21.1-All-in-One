package rotp.addons.twoh.client.overwrite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.Armed;
import rotp.addons.twoh.client.overwrite.OwModel.Charge;
import rotp.addons.twoh.client.overwrite.OwModel.Defs;
import rotp.addons.twoh.client.overwrite.OwModel.Overtime;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwModel.Result;
import rotp.addons.twoh.client.overwrite.OwModel.StateOnMe;
import rotp.addons.twoh.client.overwrite.page.TruthPageScreen;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Everything the server has told this client about Reality Overwrite, kept for the screens and the HUD to read. The
 * payload adapters write it on the render thread. Reset rules (brief 11): all on disconnect; on a dimension change the
 * marks, the assignments and the page; on respawn only what the server sends again.
 */
public final class OwState {
    private static Defs defs = Defs.EMPTY;
    private static Set<ResourceLocation> excludedEntityKinds = Set.of();
    @Nullable
    private static Page page;
    @Nullable
    private static Armed armed;
    @Nullable
    private static WorldPick worldPick;
    @Nullable
    private static Charge charge;
    private static final Deque<ResultFlash> RESULTS = new ArrayDeque<>();
    @Nullable
    private static WriteReceipts.Receipt receipt;
    private static final List<Overtime> OVERTIME = new ArrayList<>();
    private static final List<StateOnMe> STATES_ON_ME = new ArrayList<>();
    private static long processPerSecond;
    private static boolean twohDisabled;
    @Nullable
    private static Vec3 targetedFrom;
    private static long targetedUntil = Long.MIN_VALUE;
    private static final List<Preset> PRESETS = new ArrayList<>();
    @Nullable
    private static LatestDead latestDead;
    /** The page's selected row, so its overhead mark can stand out: a mark row index, or -1. */
    private static int selectedMarkEntity = -1;

    /** The record the wheel's revive preset would bring back: the most recent death (brief 6). */
    public record LatestDead(Component name, long price) {}

    /** A result shown for a moment around the crosshair; {@code at} is client game time. */
    public record ResultFlash(Result result, long at) {}

    public static final int RESULT_TICKS = 24;

    private OwState() {}

    static long now() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.getGameTime() : 0L;
    }

    // ---------------------------------------------------------------------------------------------- the catalogue
    // the corpse-limits lane's store (workspace, 2026-11-27 06:37); the pages read CorpseLimitText, fed alongside
    private static rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload corpseLimits =
            new rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload(java.util.Map.of());

    public static rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload corpseLimits() {
        return corpseLimits;
    }

    public static void acceptCorpseLimits(rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload payload) {
        corpseLimits = payload;
    }

    public static Defs defs() {
        return defs;
    }

    public static Set<ResourceLocation> excludedEntityKinds() {
        return excludedEntityKinds;
    }

    public static void acceptExcludedEntityKinds(List<ResourceLocation> kinds) {
        excludedEntityKinds = Set.copyOf(kinds);
    }

    /** A new catalogue (or scarcity) closes the page: its rows may name operations that moved (brief 5.6). */
    public static void acceptDefs(Defs newDefs) {
        defs = newDefs;
        TruthPageScreen.closeIfOpen();
    }

    // ---------------------------------------------------------------------------------------------- the page
    @Nullable
    public static Page page() {
        return page;
    }

    /** A new session opens (or rebuilds) the page; an update for the same nonce replaces its rows. */
    public static void acceptPage(Page newPage, boolean open) {
        page = newPage;
        if (open) {
            TruthPageScreen.openOrRebuild(newPage);
        }
    }

    /** H5-D2 part 2: the session the server last opened to renew another, and that other. */
    @Nullable
    private static SessionNonce renewedFrom;
    @Nullable
    private static SessionNonce renewedTo;

    public static void renewed(@Nullable SessionNonce from, SessionNonce to) {
        renewedFrom = from;
        renewedTo = to;
    }

    /** Whether {@code now} is the session the server opened to renew {@code before}. */
    public static boolean renewalOf(SessionNonce now, SessionNonce before) {
        return renewedFrom != null && renewedTo != null && OwModel.sameSession(renewedFrom, before)
                && OwModel.sameSession(renewedTo, now);
    }

    public static void endPage(SessionNonce nonce) {
        if (page != null && OwModel.sameSession(page.nonce(), nonce)) {
            page = null;
        }
    }

    public static void selectMarkEntity(int entityId) {
        selectedMarkEntity = entityId;
    }

    public static int selectedMarkEntity() {
        return selectedMarkEntity;
    }

    /** The eight quick-wheel slots, as the last page or armed payload sent them. */
    public static List<Preset> presets() {
        return List.copyOf(PRESETS);
    }

    public static void acceptPresets(List<Preset> presets, @Nullable LatestDead latest) {
        PRESETS.clear();
        PRESETS.addAll(presets);
        latestDead = latest;
    }

    @Nullable
    public static LatestDead latestDead() {
        return latestDead;
    }

    // ---------------------------------------------------------------------------------------------- the HUD
    @Nullable
    public static Armed armed() {
        return armed;
    }

    public static void acceptArmed(@Nullable Armed newArmed) {
        armed = newArmed;
    }

    /** The world write a hold of X casts now, for the HUD; null when none is chosen. */
    @Nullable
    public static WorldPick worldPick() {
        return worldPick;
    }

    public static void acceptWorldPick(@Nullable WorldPick pick) {
        worldPick = pick;
    }

    @Nullable
    public static Charge charge() {
        return charge;
    }

    public static void chargeStarted(Charge started) {
        charge = started;
    }

    /**
     * A START with refusals and no entry (the server charges nothing): no charge is made of it, and the refusals are
     * said as the end of a charge says them (US-D27).
     */
    public static void startRefused(List<Result> results) {
        charge = null;
        OwFeedback.announce(results);
    }

    /**
     * A write's answer: a write is real at once and its END comes with no START; a charged END whose charge is already
     * gone is dropped quietly (brief 11, {@link WriteReceipts#shown}).
     */
    public static void chargeEnded(List<WriteReceipts.Line> lines, boolean batch, int requiredTicks) {
        if (!WriteReceipts.shown(charge != null, requiredTicks)) {
            return;
        }
        charge = null;
        long at = now();
        List<Result> results = new ArrayList<>();
        for (WriteReceipts.Line line : lines) {
            results.add(line.result());
            RESULTS.add(new ResultFlash(line.result(), at));
        }
        while (RESULTS.size() > 8) {
            RESULTS.poll();
        }
        receipt = new WriteReceipts.Receipt(lines, batch, at, receipt != null ? receipt.seq() + 1 : 1);
        OwFeedback.announce(results);
    }

    /** The last answer to a write, for the page to tell on its row or its batch. */
    @Nullable
    public static WriteReceipts.Receipt receipt() {
        return receipt;
    }

    /** The flashes still showing, oldest first. */
    public static List<ResultFlash> results() {
        long t = now();
        RESULTS.removeIf(f -> t - f.at() > RESULT_TICKS || t < f.at());
        return List.copyOf(RESULTS);
    }

    public static List<Overtime> overtime() {
        return List.copyOf(OVERTIME);
    }

    /** The full set of running overtime readouts, dearer first (brief 7). */
    public static void acceptOvertime(List<Overtime> lines) {
        OVERTIME.clear();
        OVERTIME.addAll(lines);
        OVERTIME.sort((a, b) -> Long.compare(b.costNow(), a.costNow()));
    }

    public static long processPerSecond() {
        return processPerSecond;
    }

    public static void acceptProcesses(long perSecond) {
        processPerSecond = Math.max(0, perSecond);
    }

    public static List<StateOnMe> statesOnMe() {
        return List.copyOf(STATES_ON_ME);
    }

    public static void acceptStatesOnMe(List<StateOnMe> states) {
        STATES_ON_ME.clear();
        STATES_ON_ME.addAll(states);
    }

    /** The host's switch (brief 4): the TWOH user's tools hide; what everyone sees stays. */
    public static boolean twohDisabled() {
        return twohDisabled;
    }

    public static void acceptDisabled(boolean disabled) {
        twohDisabled = disabled;
        if (disabled) {
            TruthPageScreen.closeIfOpen();
            armed = null;
            worldPick = null;
            charge = null;
        }
    }

    /** Another TWOH user charges a hostile overwrite at this player, from {@code from}, however far. */
    public static void targeted(Vec3 from, int ticks) {
        targetedFrom = from;
        targetedUntil = now() + Math.max(1, ticks);
    }

    @Nullable
    public static Vec3 targetedFrom() {
        return now() < targetedUntil ? targetedFrom : null;
    }

    // ---------------------------------------------------------------------------------------------- resets
    public static void reset() {
        corpseLimits = new rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload(java.util.Map.of());
        defs = Defs.EMPTY;
        excludedEntityKinds = Set.of();
        page = null;
        armed = null;
        worldPick = null;
        charge = null;
        RESULTS.clear();
        receipt = null;
        OVERTIME.clear();
        STATES_ON_ME.clear();
        processPerSecond = 0;
        twohDisabled = false;
        targetedFrom = null;
        targetedUntil = Long.MIN_VALUE;
        selectedMarkEntity = -1;
        PRESETS.clear();
        latestDead = null;
        OwRequests.reset();
    }

    /** A dimension change: the marks go with the old level; the server re-sends what still holds. */
    public static void changedDimension() {
        page = null;
        armed = null;
        worldPick = null;
        charge = null;
        RESULTS.clear();
        receipt = null;
        selectedMarkEntity = -1;
        TruthPageScreen.closeIfOpen();
    }
}
