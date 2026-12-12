package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.CrosshairKind;
import rotp.addons.twoh.client.overwrite.OwCodes.DeadCategory;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.Kind;
import rotp.addons.twoh.client.overwrite.OwCodes.OvertimeKind;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.position.PositionInput;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * What the server has told this client about Reality Overwrite, in the client's own shape (frontend brief 4 and 11.1).
 * Only the payload adapters build these; everything that draws reads them. Rows keep the server's row index, which is
 * the only thing a request ever sends back.
 */
public final class OwModel {
    private OwModel() {}

    // ---------------------------------------------------------------------------------------------- the catalogue
    /** Bits of {@link OpDef#targets}; T_STAND is a marked Stand itself, apart from its user's living row. */
    public static final int T_LIVING = 1, T_PLAYER = 2, T_SELF = 4, T_DEAD = 8, T_BLOCK = 16, T_FLUID = 32,
            T_OBJECT = 64, T_ITEM = 128, T_FRONT = 256, T_STAND = 512;

    /** A stepped amount; {@code unit} names its language key under overwrite.rotp_twoh.unit. */
    public record Magnitude(double min, double max, double step, double initial, String unit) {
        public double clamp(double v) {
            double stepped = step > 0 ? min + Math.round((v - min) / step) * step : v;
            return Math.max(min, Math.min(max, stepped));
        }

        public int steps() {
            return step > 0 ? (int) Math.round((max - min) / step) : 0;
        }
    }

    /** One choice of an operation's option (the effect to grant, the action to forbid). */
    public record Option(String id, Component name) {}

    /**
     * One operation of the synced catalogue; {@code index} is what a request names, {@code shapes} the catalogue's
     * shape names in its order (single, vein, cube1..3: a request names a shape by its place here).
     */
    public record OpDef(int index, ResourceLocation id, Group group, Kind kind, int targets,
            @Nullable Magnitude magnitude, List<Option> options, List<String> shapes) {
        public OpDef {
            shapes = List.copyOf(shapes);
        }

        public OpDef(int index, ResourceLocation id, Group group, Kind kind, int targets, @Nullable Magnitude magnitude,
                List<Option> options) {
            this(index, id, group, kind, targets, magnitude, options, List.of());
        }

        public boolean fits(int targetBits) {
            return (targets & targetBits) != 0;
        }

        /** It takes a marked Stand and nothing else (seal_all): no quick-wheel slot can aim it at the crosshair. */
        public boolean standOnly() {
            return targets == T_STAND;
        }

        /** The name: its language key, or the id when a data pack added it without one (brief 9). */
        public Component name() {
            return Component.translatableWithFallback(key(), id.toString());
        }

        public Component desc() {
            return Component.translatableWithFallback(key() + ".desc", "");
        }

        /** overwrite.rotp_twoh.op.&lt;namespace&gt;.&lt;path&gt; (server brief 8.1), the path as it is. */
        public String key() {
            return "overwrite.rotp_twoh.op." + id.getNamespace() + "." + id.getPath();
        }

        /** The 16 x 16 icon, ours for our operations and a group's for anything a data pack adds. */
        public ResourceLocation icon() {
            return OwText.opIcon(this);
        }
    }

    public record Defs(int version, List<OpDef> ops) {
        public static final Defs EMPTY = new Defs(0, List.of());

        public Optional<OpDef> op(int index) {
            return index >= 0 && index < ops.size() ? Optional.of(ops.get(index)) : Optional.empty();
        }
    }

    // ---------------------------------------------------------------------------------------------- the page
    public record EffectView(ResourceLocation effect, int amplifier) {}

    /**
     * A state written on a target, and its price to change back (a quarter of the original). Only one TWOH user exists,
     * so whatever is written was written by him (owner, 2026-11-26): no author is shown on his page.
     */
    /** A written state; {@code expiresAt} is the server game time it ends at (main's R9), 0 for no fixed end. */
    public record StateRecord(int recordIndex, int opIndex, Component label, long restorePrice, boolean realmBound,
            long expiresAt) {
        public StateRecord(int recordIndex, int opIndex, Component label, long restorePrice, boolean realmBound) {
            this(recordIndex, opIndex, label, restorePrice, realmBound, 0);
        }
    }

    /** A target's truth as the snapshot holds it; numbers the server did not send are NaN. */
    public record Truth(float health, float maxHealth, float armor, float attack, float speed, List<EffectView> effects,
            @Nullable Component stand, @Nullable Component owner, long soulValue, List<StateRecord> states) {
        public static final Truth NONE = new Truth(Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, List.of(),
                null, null, -1, List.of());
    }

    /** The operation waiting on a row, with its price when it was assigned. */
    public record Pending(int opIndex, long cost) {}

    /** A marked living entity; {@code entityId} only finds it in this client's world for the overhead mark. */
    public record MarkRow(int row, int entityId, Component name, ResourceLocation type, boolean player,
            double distance, Truth truth, @Nullable Pending pending, boolean realmBound, boolean favourite,
            @Nullable Trace trace) {
        /** A living mark still in this dimension. */
        public MarkRow(int row, int entityId, Component name, ResourceLocation type, boolean player, double distance,
                Truth truth, @Nullable Pending pending, boolean realmBound, boolean favourite) {
            this(row, entityId, name, type, player, distance, truth, pending, realmBound, favourite, null);
        }

        public boolean isTrace() {
            return trace != null;
        }
    }

    /**
     * A mark whose entity went to another dimension (canon brief 7, backend 12.8): where it went, the seconds the trace
     * had left when the client was told ({@code receivedAt} is that client game time) and the summon's price as the
     * server quoted it (twice the same-dimension one).
     */
    public record Trace(ResourceLocation dimension, long secondsLeft, long receivedAt, long summonPrice) {}

    /** A dead record (brief 5.1b); {@code receivedAt} is the client game time its {@code secondsAgo} was true. */
    public record DeadRow(int row, Component name, ResourceLocation type, DeadCategory category, long secondsAgo,
            long receivedAt, ResourceLocation dimension, BlockPos pos, Truth record, long price, StateCode state,
            @Nullable Pending pending) {}

    /**
     * A marked Stand (the v8 page): the server keeps its row while the user keeps that Stand, summoned or recalled
     * ({@code standEntityId} -1); a recall or a new summon keeps the row, a lost or changed Stand drops it. No health
     * and no revive record: a Stand is shown by its identity, its user, its resolve and whether it is out.
     */
    public record StandRow(int row, int standEntityId, ResourceLocation standId, Component standName,
            Component userName, int resolveLevel, int maxResolveLevel, boolean summoned, @Nullable Pending pending,
            List<StateRecord> states) {
        /** Out in the world now: the server says so and names its body. */
        public boolean out() {
            return summoned && standEntityId >= 0;
        }
    }

    /** The block, fluid or object locked when the page opened (brief 5.1a). */
    public record CrosshairRow(CrosshairKind kind, Component name, @Nullable BlockPos pos, double distance,
            double reach, boolean present, Truth truth, @Nullable Pending pending, @Nullable Pending frontPending) {
        public boolean inReach() {
            return present && distance <= reach;
        }
    }

    /** One waiting assignment, in firing order. */
    /** A pending assignment; {@code world} is the world rule it writes, when it is one (H1-D14). */
    public record Assignment(TargetKind target, int row, Component targetName, int opIndex, long cost,
            @Nullable WorldModel.Order world) {
        public Assignment(TargetKind target, int row, Component targetName, int opIndex, long cost) {
            this(target, row, targetName, opIndex, cost, null);
        }
    }

    /**
     * A quick-wheel slot: an operation and its settings, without a target, or a world rule with its choices (the World
     * tab's pin); empty when it holds neither. A position operation keeps the destination it was pinned with (C9).
     */
    public record Preset(int slot, int opIndex, double magnitude, int option, long priceForCrosshair,
            @Nullable WorldModel.Order world, @Nullable PositionInput position) {
        public Preset(int slot, int opIndex, double magnitude, int option, long priceForCrosshair) {
            this(slot, opIndex, magnitude, option, priceForCrosshair, null, null);
        }

        public Preset(int slot, int opIndex, double magnitude, int option, long priceForCrosshair,
                @Nullable WorldModel.Order world) {
            this(slot, opIndex, magnitude, option, priceForCrosshair, world, null);
        }

        public boolean empty() {
            return opIndex < 0 && world == null;
        }
    }

    public record LedgerEntry(long id, int opIndex, Component target, @Nullable Component where, boolean realmBound) {}

    /**
     * A process he keeps running: {@code perSecond} is the next second's upkeep (the black hole's grows; the realm's
     * discount included), {@code seconds} how long it has run by the server's own count (a time stop's extension, a
     * black hole's effective age, the erasing fist's or the inviolable's time; the open page is sent again every half
     * second, so nothing is counted here), -1 when the server does not say.
     */
    public record ProcessEntry(long id, Component name, long perSecond, int seconds) {}

    /** No page session yet (a view before the server opened one). */
    public static final SessionNonce NO_SESSION = new SessionNonce(0L, 0L);

    /** Whether two nonces name one page session: by value, since every payload decodes a record of its own. */
    public static boolean sameSession(@Nullable SessionNonce held, @Nullable SessionNonce sent) {
        return held != null && held.equals(sent);
    }

    /** One Truth Page session. */
    public record Page(SessionNonce nonce, long expiresAt, TargetKind openKind, int openRow, List<MarkRow> marks,
            List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean insideOwnRealm, Component selfName,
            Truth self, List<LedgerEntry> ledger, List<ProcessEntry> processes, List<Preset> presets,
            int armedPreset, long souls, List<Assignment> assignments, List<StandRow> stands) {
        public Page {
            stands = List.copyOf(stands);
        }

        public long waitingTotal() {
            long total = 0;
            for (Assignment a : assignments) {
                total = OwText.saturatedAdd(total, a.cost());
            }
            return total;
        }

        public Optional<MarkRow> mark(int row) {
            return marks.stream().filter(m -> m.row() == row).findFirst();
        }

        public Optional<DeadRow> deadRow(int row) {
            return dead.stream().filter(d -> d.row() == row).findFirst();
        }

        public Optional<StandRow> stand(int row) {
            return stands.stream().filter(s -> s.row() == row).findFirst();
        }
    }

    // ---------------------------------------------------------------------------------------------- the HUD
    /** The overwrite chip: the armed preset, or the waiting assignments. */
    public record Armed(int opIndex, int presetSlot, long priceForCrosshair, int waiting, long waitingTotal,
            boolean waitingAffordable, boolean crosshairOutOfReach) {}

    /** A charge in progress, as the last START or UPDATE said; {@code receivedAt} is client game time. */
    public record Charge(boolean batch, int count, long total, int requiredTicks, int heldTicks, boolean affordable,
            @Nullable Component targetName, Group group, long receivedAt, boolean blackHole) {
        public float progress(long now, float partialTick) {
            if (requiredTicks <= 0) {
                return 1F;
            }
            float held = heldTicks + Math.max(0, now - receivedAt) + partialTick;
            // Interpolate the fill between updates, but wait for the server to confirm a full overwrite charge.
            float limit = !blackHole && heldTicks < requiredTicks ? Math.nextDown(1F) : 1F;
            return Math.min(limit, held / requiredTicks);
        }
    }

    /**
     * One entry's end; {@code number} is the distance for OUT_OF_REACH, the missing souls for NO_SOULS and the value
     * written for CLAMPED; {@code stillWaiting} counts the assignments that keep waiting after this charge; {@code need}
     * is what the Saint's Corpse asks for a refusal or a clamp (ADDENDUM-53), null otherwise.
     */
    public record Result(ResultCode code, @Nullable StateCode reason, int opIndex, Component target, double number,
            Group group, int stillWaiting, @Nullable CorpseCaps.Need need) {
        public Result(ResultCode code, @Nullable StateCode reason, int opIndex, Component target, double number,
                Group group, int stillWaiting) {
            this(code, reason, opIndex, target, number, group, stillWaiting, null);
        }

        /** It was written: in full, or held to the limit his parts allow. */
        public boolean succeeded() {
            return code == ResultCode.SUCCESS || code == ResultCode.CLAMPED;
        }
    }

    /** One overtime readout (brief 7); a flat rate has {@code doublingPeriod} 0 and counts {@code secondsLeft}. */
    public record Overtime(OvertimeKind kind, long costNow, int secondsIn, int doublingPeriod, int secondsToDoubling,
            int secondsLeft, boolean realmPrice, long receivedAt) {}

    /** A state the TWOH user wrote on this (other) player, as the written-on player sees it. */
    public record StateOnMe(int opIndex, Component label, Component author, boolean realmBound) {}
}
