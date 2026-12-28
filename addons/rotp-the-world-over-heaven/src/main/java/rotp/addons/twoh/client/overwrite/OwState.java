package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.Armed;
import rotp.addons.twoh.client.overwrite.OwModel.Charge;
import rotp.addons.twoh.client.overwrite.OwModel.Defs;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwModel.Result;
import rotp.addons.twoh.client.overwrite.OwModel.StateOnMe;
import rotp.addons.twoh.client.overwrite.inplace.TargetLines;
import rotp.addons.twoh.client.overwrite.page.PageLines;
import rotp.addons.twoh.client.overwrite.page.TruthPageScreen;
import rotp.addons.twoh.net.FormKindsPayload;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;

/**
 * Everything the server has told this client about Reality Overwrite, kept for the screens and the HUD to read. The
 * payload adapters write it on the render thread. Reset rules (brief 11): all on disconnect; on a dimension change the
 * marks and the page; on respawn only what the server sends again.
 */
public final class OwState {
    private static Defs defs = Defs.EMPTY;
    /** Null before the server has said anything. */
    @Nullable
    private static FormKindsPayload formKinds;
    @Nullable
    private static Page page;
    @Nullable
    private static Armed armed;
    @Nullable
    private static WorldPick worldPick;
    @Nullable
    private static Charge charge;
    private static final SpokenShown SPOKEN = new SpokenShown();
    private static final List<StateOnMe> STATES_ON_ME = new ArrayList<>();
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

    /** How long the page tells an answer: ten seconds. */
    public static final int RECEIPT_TICKS = 200;
    private static final ReceiptBook RECEIPTS = new ReceiptBook(RECEIPT_TICKS);

    private OwState() {}

    public static long now() {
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
        return formKinds().standProducts();
    }

    /** What the server says a change of form ends in; the same object until it says something else. */
    public static FormKindsPayload formKinds() {
        return formKinds != null ? formKinds : FormKindsPayload.NONE;
    }

    /** Whether a kind is a creature, by what the game and the server say of it. */
    public static boolean isCreature(EntityType<?> type) {
        return type.getCategory() != MobCategory.MISC || formKinds().creatures().contains(EntityType.getKey(type));
    }

    public static void acceptFormKinds(FormKindsPayload kinds) {
        formKinds = kinds;
    }

    /** A new catalogue (or scarcity) closes the page: its rows may name operations that moved (brief 5.6). */
    public static void acceptDefs(Defs newDefs) {
        TargetLines.close();
        TruthPageScreen.closeIfOpen();
        if (defs.catalogRevision() != newDefs.catalogRevision()) {
            WorldModel.acceptView(WorldModel.View.EMPTY);
        }
        if (defs.operationRevision() != newDefs.operationRevision()) {
            OwItems.acceptScarcity(new double[0], new double[0], new double[0]);
            corpseLimits = new rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload(java.util.Map.of());
            CorpseLimitText.accept(corpseLimits.operations());
        }
        defs = newDefs;
        page = null;
        armed = null;
        worldPick = null;
        PRESETS.clear();
        latestDead = null;
        OwQuotes.reset();
        OwRows.clear();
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

    /** H5-D2 part 2: the session the server last opened to renew another, and all that it goes on from. */
    private static final List<SessionNonce> renewedFrom = new ArrayList<>();
    @Nullable
    private static SessionNonce renewedTo;

    public static void renewed(@Nullable SessionNonce from, SessionNonce to) {
        // two can come before a view has looked at the first
        if (from == null || renewedTo == null || !OwModel.sameSession(renewedTo, from)) {
            renewedFrom.clear();
        }
        if (from != null) {
            renewedFrom.add(from);
        }
        renewedTo = to;
    }

    /** Whether {@code now} is the session the server opened to renew {@code before}, or one that went on from that. */
    public static boolean renewalOf(SessionNonce now, SessionNonce before) {
        return renewedTo != null && OwModel.sameSession(renewedTo, now)
                && renewedFrom.stream().anyMatch(from -> OwModel.sameSession(from, before));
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

    /** What a tap of X writes into the world now, for the HUD; null when it writes nothing there. */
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
        show(started);
    }

    private static void show(@Nullable Charge next) {
        if (charge != null && next == null) {
            OwHud.chargeOver();
        }
        charge = next;
        SPOKEN.show(next != null && !next.batch(), Util.getMillis());
    }

    /** Whether a press of the key now is meant to stop the write he speaks. For any thread. */
    public static boolean speaking() {
        return SPOKEN.stops(Util.getMillis());
    }

    /** Why a write that he speaks first has to wait now, for its button: one charge at a time. Null when none runs. */
    @Nullable
    public static Component busy() {
        return charge != null ? Component.translatable("message.rotp_twoh.overwrite.charge_running") : null;
    }

    /**
     * A START with refusals and no entry (the server charges nothing): no charge is made of it, and the refusals are
     * said as the end of a charge says them (US-D27).
     */
    public static void startRefused(List<Result> results) {
        show(null);
        OwFeedback.announce(results);
    }

    /**
     * A write's answer: a plain write is real at once and its END comes with no START, so a charge he speaks meanwhile
     * runs on; a charged END whose charge is already gone is dropped quietly (brief 11, {@link WriteReceipts#shown}).
     */
    public static void chargeEnded(List<WriteReceipts.Line> lines, boolean batch, int requiredTicks) {
        if (!WriteReceipts.shown(charge != null, requiredTicks)) {
            return;
        }
        if (WriteReceipts.endsCharge(requiredTicks)) {
            show(null);
        }
        long at = now();
        List<Result> untold = new ArrayList<>();
        for (WriteReceipts.Line line : lines) {
            // the sentence he pressed says itself what came of it
            if (!(TargetLines.source() instanceof PageLines pressed && pressed.awaits(line))) {
                untold.add(line.result());
            }
            if (line.result().reason() == OwCodes.StateCode.PRICE_CHANGED) {
                // what the page shows is the price he pressed for: it has to ask anew
                OwQuotes.invalidate(line.kind(), line.row());
            }
        }
        RECEIPTS.add(lines, batch, at);
        OwFeedback.announce(untold);
    }

    /** The number of the newest answer to a write; one with a higher number came later. */
    public static long lastReceipt() {
        return RECEIPTS.last();
    }

    /** The answers that came after that one, oldest first. */
    public static List<WriteReceipts.Receipt> receiptsAfter(long seq) {
        return RECEIPTS.after(seq);
    }

    /** The answers that are still fresh to what he asked for at {@code asked} (game time), newest first. */
    public static List<WriteReceipts.Receipt> receiptsSince(long asked) {
        return RECEIPTS.since(asked, now());
    }

    public static List<StateOnMe> statesOnMe() {
        return List.copyOf(STATES_ON_ME);
    }

    public static void acceptStatesOnMe(List<StateOnMe> states) {
        STATES_ON_ME.clear();
        STATES_ON_ME.addAll(states);
        OwHudState.received(states);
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
            show(null);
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
        formKinds = null;
        page = null;
        armed = null;
        worldPick = null;
        show(null);
        RECEIPTS.clear();
        WorldModel.acceptView(WorldModel.View.EMPTY);
        STATES_ON_ME.clear();
        OwPrefs.owner("");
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
        TargetLines.close();
        OwQuotes.reset();
        OwRows.clear();
        WorldModel.acceptView(WorldModel.View.EMPTY);
        page = null;
        armed = null;
        worldPick = null;
        show(null);
        RECEIPTS.clear();
        selectedMarkEntity = -1;
        TruthPageScreen.closeIfOpen();
    }
}
