package rotp.addons.twoh.client.overwrite;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.CrosshairKind;
import rotp.addons.twoh.client.overwrite.OwCodes.DeadCategory;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.Kind;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.Relations;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.WriteRequest;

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
            T_OBJECT = 64, T_ITEM = 128, T_FRONT = 256, T_STAND = 512,
            T_AREA = 1024, T_MOB = 2048, T_ITEM_ENTITY = 4096, T_PROJECTILE = 8192, T_STAND_USER = 16384, T_CELL = 32768;

    /** A stepped amount; {@code unit} names its language key under overwrite.rotp_twoh.unit. */
    public record Magnitude(double min, double max, double step, double initial, String unit) {
        /** The nearest step to it. The most is always one, also where it lies between two of them. */
        public double clamp(double v) {
            double stepped = step > 0 ? min + Math.round((v - min) / step) * step : v;
            return v >= max ? max : Math.max(min, Math.min(max, stepped));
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
            @Nullable Magnitude magnitude, List<Option> options, List<String> shapes,
            @Nullable OverwriteOperationDefinition source) {
        public OpDef {
            options = List.copyOf(options);
            shapes = List.copyOf(shapes);
        }

        public OpDef(int index, ResourceLocation id, Group group, Kind kind, int targets, @Nullable Magnitude magnitude,
                List<Option> options, List<String> shapes) {
            this(index, id, group, kind, targets, magnitude, options, shapes, null);
        }

        public OpDef(int index, ResourceLocation id, Group group, Kind kind, int targets, @Nullable Magnitude magnitude,
                List<Option> options) {
            this(index, id, group, kind, targets, magnitude, options, List.of());
        }

        public boolean fits(int targetBits) {
            return (targets & targetBits) != 0;
        }

        public boolean external() {
            return source != null && source.handler() == OverwriteOperationDefinition.Handler.EXTERNAL;
        }

        /** Whether he sets how long it lasts. */
        public boolean timed() {
            return source == null ? kind == Kind.PROCESS : source.timed();
        }

        public @Nullable OperationSchema schema() {
            return source == null ? null : source.externalSchema();
        }

        public @Nullable OperationSchema.Mode mode(String optionKey) {
            return schema() == null ? null : schema().modes().get(optionKey);
        }

        /** It takes a marked Stand and nothing else (seal_all): no quick-wheel slot can aim it at the crosshair. */
        public boolean standOnly() {
            return targets == T_STAND;
        }

        /** It takes only what lies in a cell he picks (cell_take): no quick slot can aim it at the crosshair either. */
        public boolean cellOnly() {
            return targets == T_CELL;
        }

        /** The name: its language key, or its id in words when a data pack added it without one. */
        public Component name() {
            return Component.translatableWithFallback(key(), OwText.words(id.toString()));
        }

        public Component desc() {
            return Component.translatableWithFallback(source != null ? source.descriptionKey() : key() + ".desc", "");
        }

        /** overwrite.rotp_twoh.op.&lt;namespace&gt;.&lt;path&gt; (server brief 8.1), the path as it is. */
        public String key() {
            if (source != null) return source.nameKey();
            return "overwrite.rotp_twoh.op." + id.getNamespace() + "." + id.getPath();
        }

        /** The 16 x 16 icon, ours for our operations and a group's for anything a data pack adds. */
        public ResourceLocation icon() {
            return OwText.opIcon(this);
        }
    }

    public record Defs(int version, List<OpDef> ops, long catalogRevision, long operationRevision) {
        public static final Defs EMPTY = new Defs(0, List.of());

        public Defs {
            ops = List.copyOf(ops);
        }

        public Defs(int version, List<OpDef> ops) {
            this(version, ops, 0, 0);
        }

        public boolean matches(OverwriteWire.WorldView view) {
            return catalogRevision == view.catalogRevision() && operationRevision == view.operationRevision();
        }

        public Optional<OpDef> op(int index) {
            return index >= 0 && index < ops.size() ? Optional.of(ops.get(index)) : Optional.empty();
        }
    }

    // ---------------------------------------------------------------------------------------------- the page
    public record EffectView(ResourceLocation effect, int amplifier) {}

    /**
     * A state written on a target. Only one TWOH user exists, so whatever is written was written by him (owner,
     * 2026-11-26): no author is shown on his page.
     *
     * @param restorePrice what taking it back costs, in souls; 0 for free, below 0 while it cannot be taken back
     * @param expiresAt    the server game time it ends at (main's R9), 0 for no fixed end
     * @param option       the id of the option it was written with; "" for none
     * @param amount       how much was written, in the operation's unit; 0 where it has no amount
     * @param thing        what it was written on, where that is not the target but something in one of its cells; null for
     *                     the target itself
     * @param former       what the target was before this made another thing of it; null for any other write, and where
     *                     nobody knows
     */
    public record StateRecord(int recordIndex, int opIndex, Component label, long restorePrice, boolean realmBound,
            long expiresAt, String option, double amount, @Nullable Component thing, @Nullable Component former) {
        public StateRecord(int recordIndex, int opIndex, Component label, long restorePrice, boolean realmBound,
                long expiresAt, String option, double amount) {
            this(recordIndex, opIndex, label, restorePrice, realmBound, expiresAt, option, amount, null, null);
        }
    }

    /** A target's truth as the snapshot holds it; numbers the server did not send are NaN. */
    public record Truth(float health, float maxHealth, float armor, float attack, float speed, List<EffectView> effects,
            @Nullable Component stand, @Nullable Component owner, long soulValue, List<StateRecord> states,
            @Nullable Relations relations, float absorption) {
        public static final Truth NONE = new Truth(Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, List.of(),
                null, null, -1, List.of());

        public Truth(float health, float maxHealth, float armor, float attack, float speed, List<EffectView> effects,
                @Nullable Component stand, @Nullable Component owner, long soulValue, List<StateRecord> states) {
            this(health, maxHealth, armor, attack, speed, effects, stand, owner, soulValue, states, null, Float.NaN);
        }
    }

    /** The operation waiting on a row, with its price when it was assigned. */
    public record Pending(int opIndex, long cost) {}

    /** Erasures remain in the marks list. Only living marks have a local entity ID. */
    public record MarkRow(int row, int entityId, Component name, ResourceLocation type, boolean player,
            double distance, Truth truth, @Nullable Pending pending, boolean realmBound, boolean favourite,
            @Nullable Trace trace, boolean erased, StateCode restoreStatus) {
        public MarkRow(int row, int entityId, Component name, ResourceLocation type, boolean player, double distance,
                Truth truth, @Nullable Pending pending, boolean realmBound, boolean favourite, @Nullable Trace trace) {
            this(row, entityId, name, type, player, distance, truth, pending, realmBound, favourite, trace,
                    false, StateCode.WRONG_TARGET);
        }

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
            @Nullable Pending pending, long deathGameTime) {
        public DeadRow(int row, Component name, ResourceLocation type, DeadCategory category, long secondsAgo,
                long receivedAt, ResourceLocation dimension, BlockPos pos, Truth record, long price, StateCode state,
                @Nullable Pending pending) {
            this(row, name, type, category, secondsAgo, receivedAt, dimension, pos, record, price, state, pending, 0L);
        }
    }

    /** A FORM vessel. Its row addresses Restore Truth in the session's record index space. */
    public record RestorableRow(int row, Component name, ResourceLocation type, ResourceLocation dimension,
            BlockPos position, long restorePrice, StateCode status, @Nullable Pending pending) {
        public TargetKind target() {
            return TargetKind.DEAD;
        }
    }

    /**
     * A marked Stand (the v8 page): the server keeps its row while the user keeps that Stand, summoned or recalled
     * ({@code standEntityId} -1); a recall or a new summon keeps the row, a lost or changed Stand drops it. No health
     * and no revive record: a Stand is shown by its identity, its user, its resolve and whether it is out.
     * {@code held}: the mark on it has run out and the page still stands at it.
     */
    public record StandRow(int row, int standEntityId, ResourceLocation standId, Component standName,
            Component userName, int resolveLevel, int maxResolveLevel, boolean summoned, @Nullable Pending pending,
            List<StateRecord> states, long markExpiresAt, boolean held) {
        public StandRow(int row, int standEntityId, ResourceLocation standId, Component standName,
                Component userName, int resolveLevel, int maxResolveLevel, boolean summoned, @Nullable Pending pending,
                List<StateRecord> states, long markExpiresAt) {
            this(row, standEntityId, standId, standName, userName, resolveLevel, maxResolveLevel, summoned, pending, states,
                    markExpiresAt, false);
        }

        /** Out in the world now: the server says so and names its body. */
        public boolean out() {
            return summoned && standEntityId >= 0;
        }
    }

    /**
     * The block, fluid or object locked when the page opened (brief 5.1a); {@code entityId} is an object's own, -1 for a
     * block and a fluid; {@code stack} is a dropped item as it was then, null for anything else.
     */
    public record CrosshairRow(CrosshairKind kind, Component name, @Nullable BlockPos pos, int entityId, double distance,
            double reach, boolean present, Truth truth, @Nullable Pending pending, @Nullable Pending frontPending,
            @Nullable OwItems.Held stack) {
        public CrosshairRow(CrosshairKind kind, Component name, @Nullable BlockPos pos, double distance,
                double reach, boolean present, Truth truth, @Nullable Pending pending, @Nullable Pending frontPending) {
            this(kind, name, pos, -1, distance, reach, present, truth, pending, frontPending, null);
        }

        public boolean inReach() {
            return present && distance <= reach;
        }
    }

    /**
     * A quick-wheel slot: an operation and its settings, without a target, or a world rule with its choices (the World
     * tab's pin); empty when it holds neither. A position operation keeps the destination it was pinned with (C9), any
     * other its shape by its place in the catalogue's list (0: the one target).
     */
    public record Preset(int slot, int opIndex, double magnitude, int option, @Nullable WorldModel.Order world,
            @Nullable PositionInput position, @Nullable ExternalPreset external, int holdSeconds, int shape) {
        public Preset {
            if (world != null) world = world.withHoldSeconds(holdSeconds);
        }

        public Preset(int slot, int opIndex, double magnitude, int option, @Nullable WorldModel.Order world,
                @Nullable PositionInput position, @Nullable ExternalPreset external, int holdSeconds) {
            this(slot, opIndex, magnitude, option, world, position, external, holdSeconds, 0);
        }

        public Preset(int slot, int opIndex, double magnitude, int option, @Nullable WorldModel.Order world,
                @Nullable PositionInput position, @Nullable ExternalPreset external) {
            this(slot, opIndex, magnitude, option, world, position, external, world != null ? world.holdSeconds() : 0);
        }

        public Preset(int slot, int opIndex, double magnitude, int option, @Nullable WorldModel.Order world,
                @Nullable PositionInput position) {
            this(slot, opIndex, magnitude, option, world, position, null);
        }

        public Preset(int slot, int opIndex, double magnitude, int option) {
            this(slot, opIndex, magnitude, option, null, null);
        }

        public Preset(int slot, int opIndex, double magnitude, int option, @Nullable WorldModel.Order world) {
            this(slot, opIndex, magnitude, option, world, null);
        }

        public boolean empty() {
            return opIndex < 0 && world == null;
        }

        /** An add-on's area write: a tap of X writes it around him, as it writes a world rule. */
        public boolean writesArea() {
            return external != null && external.targetMode() == OverwriteWire.TargetMode.WORLD;
        }
    }

    /** Reusable choices have stable names. A one-use quote or acceptance never belongs to a preset. */
    public record ExternalPreset(ResourceLocation operationId, OverwriteWire.TargetMode targetMode,
            WriteRequest.Parameters parameters) {
        public static @Nullable ExternalPreset from(OpDef def, OverwriteWire.Operation wire) {
            if (!def.external() || def.index() != wire.operationIndex() || wire.optionIndex() >= def.options().size()
                    || wire.shapeIndex() >= def.shapes().size()) return null;
            String option = wire.optionIndex() < 0 ? def.source().defaultOption() : def.options().get(wire.optionIndex()).id();
            String shape = wire.shapeIndex() < 0 ? "" : def.shapes().get(wire.shapeIndex());
            var parameters = new WriteRequest.Parameters(wire.magnitude(), option, shape, wire.permanent(), wire.inputs());
            var mode = def.mode(option);
            return mode != null && mode.accepts(parameters) && def.source().acceptsParameters(wire.magnitude(), option, shape)
                    ? new ExternalPreset(def.id(), wire.targetMode(), parameters) : null;
        }
    }

    /** {@code where} is null for himself; {@code waiting}: he pressed Restore and the target is still away. */
    public record LedgerEntry(long id, int opIndex, Component target, @Nullable Component where, boolean waiting) {}

    /**
     * A process he keeps running: {@code perSecond} is the next second's upkeep (the black hole's grows; the realm's
     * discount included), {@code seconds} how long it has run by the server's own count (a time stop's extension, a
     * black hole's effective age, the erasing fist's or the inviolable's time; the open page is sent again every half
     * second, so nothing is counted here), -1 when the server does not say.
     */
    public record ProcessEntry(long id, Component name, long perSecond, int seconds, @Nullable ResourceLocation kind,
            long remainingTicks, long receivedAt) {
        public ProcessEntry(long id, Component name, long perSecond, int seconds) {
            this(id, name, perSecond, seconds, null, -1, 0);
        }

        public long ticksLeft(long now) {
            return remainingTicks < 0 ? -1 : Math.max(0, remainingTicks - Math.max(0, now - receivedAt));
        }
    }

    /** No page session yet (a view before the server opened one). */
    public static final SessionNonce NO_SESSION = new SessionNonce(0L, 0L);

    /** Whether two nonces name one page session: by value, since every payload decodes a record of its own. */
    public static boolean sameSession(@Nullable SessionNonce held, @Nullable SessionNonce sent) {
        return held != null && held.equals(sent);
    }

    /**
     * One Truth Page session. {@code held}: the living ones at whom it still stands though the mark on them has run out. No
     * list shows them; by their row they are found like the marked ones.
     */
    public record Page(SessionNonce nonce, long expiresAt, TargetKind openKind, int openRow, List<MarkRow> marks,
            List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean insideOwnRealm, Component selfName,
            Truth self, List<LedgerEntry> ledger, List<ProcessEntry> processes, List<Preset> presets,
            int armedPreset, long souls, List<StandRow> stands, List<OverwriteWire.RegisteredRow> registered,
            List<RestorableRow> restorable, int armedHoldSeconds, List<MarkRow> held) {
        public Page {
            stands = List.copyOf(stands);
            registered = List.copyOf(registered);
            restorable = List.copyOf(restorable);
            held = List.copyOf(held);
        }

        public Page(SessionNonce nonce, long expiresAt, TargetKind openKind, int openRow, List<MarkRow> marks,
                List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean insideOwnRealm, Component selfName,
                Truth self, List<LedgerEntry> ledger, List<ProcessEntry> processes, List<Preset> presets,
                int armedPreset, long souls, List<StandRow> stands, List<OverwriteWire.RegisteredRow> registered,
                List<RestorableRow> restorable, int armedHoldSeconds) {
            this(nonce, expiresAt, openKind, openRow, marks, dead, crosshair, insideOwnRealm, selfName, self, ledger,
                    processes, presets, armedPreset, souls, stands, registered, restorable, armedHoldSeconds, List.of());
        }

        public Page(SessionNonce nonce, long expiresAt, TargetKind openKind, int openRow, List<MarkRow> marks,
                List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean insideOwnRealm, Component selfName,
                Truth self, List<LedgerEntry> ledger, List<ProcessEntry> processes, List<Preset> presets,
                int armedPreset, long souls, List<StandRow> stands, List<OverwriteWire.RegisteredRow> registered,
                List<RestorableRow> restorable) {
            this(nonce, expiresAt, openKind, openRow, marks, dead, crosshair, insideOwnRealm, selfName, self, ledger,
                    processes, presets, armedPreset, souls, stands, registered, restorable, 0);
        }

        public Optional<MarkRow> mark(int row) {
            return Stream.concat(marks.stream(), held.stream()).filter(m -> m.row() == row).findFirst();
        }

        public Optional<DeadRow> deadRow(int row) {
            return dead.stream().filter(d -> d.row() == row).findFirst();
        }

        public Optional<RestorableRow> restorableRow(int row) {
            return restorable.stream().filter(r -> r.row() == row).findFirst();
        }

        /** Check the record behind a row before applying the operation's ordinary target and permission checks. */
        public boolean allowsOperation(TargetKind kind, int row, Handler handler) {
            return switch (kind) {
                case MARK -> mark(row).map(m -> !m.erased() || handler == Handler.RESTORE_TRUTH).orElse(false);
                case DEAD -> switch (handler) {
                    case REVIVE -> deadRow(row).isPresent();
                    case RESTORE_TRUTH -> restorableRow(row).isPresent();
                    default -> false;
                };
                default -> true;
            };
        }

        /** A present result identifies a target for which Restore Truth is the only operation. */
        public Optional<StateCode> restoreStatus(TargetKind kind, int row) {
            return switch (kind) {
                case MARK -> mark(row).filter(MarkRow::erased).map(MarkRow::restoreStatus);
                case DEAD -> restorableRow(row).map(RestorableRow::status);
                default -> Optional.empty();
            };
        }

        /** Registrations and death details can arrive in different windows. Require both before quoting the wheel. */
        public Optional<DeadRow> latestRevivable() {
            var eligible = new HashSet<Integer>();
            for (var entry : registered) {
                if (entry.state() == OverwriteWire.RegistrationState.FALLEN && entry.revivable() && entry.deadRow() >= 0) {
                    eligible.add(entry.deadRow());
                }
            }
            return dead.stream().filter(row -> row.state() == StateCode.OK && eligible.contains(row.row()))
                    .max(Comparator.comparingLong(DeadRow::deathGameTime));
        }

        public Optional<StandRow> stand(int row) {
            return stands.stream().filter(s -> s.row() == row).findFirst();
        }
    }

    // ---------------------------------------------------------------------------------------------- the HUD
    /** The overwrite chip: the quick-write a tap of X writes. */
    public record Armed(int opIndex, int presetSlot, int holdSeconds) {}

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
     * One entry's end; {@code number} is the distance for OUT_OF_REACH, the missing souls for NO_SOULS, the value
     * written for CLAMPED and the target's health for CLAMPED_BY_TARGET; {@code stillWaiting} counts the assignments that
     * keep waiting after this charge; {@code need} is what the Saint's Corpse asks for a refusal (ADDENDUM-53), null
     * otherwise.
     */
    public record Result(ResultCode code, @Nullable StateCode reason, int opIndex, Component target, double number,
            Group group, int stillWaiting, @Nullable CorpseCaps.Need need) {
        public Result(ResultCode code, @Nullable StateCode reason, int opIndex, Component target, double number,
                Group group, int stillWaiting) {
            this(code, reason, opIndex, target, number, group, stillWaiting, null);
        }

        /** It was written: in full, held to the limit his parts allow, or as far as the target's body let it. */
        public boolean succeeded() {
            return code == ResultCode.SUCCESS || code == ResultCode.CLAMPED || code == ResultCode.CLAMPED_BY_TARGET;
        }
    }

    /** A state the TWOH user wrote on this (other) player, as the written-on player sees it. */
    public record StateOnMe(int opIndex, Component label, Component author, boolean realmBound) {}
}
