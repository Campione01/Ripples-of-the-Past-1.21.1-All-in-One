package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.FormBodies;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.HungThings;
import rotp.addons.twoh.overwrite.KeptBodies;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.Riders;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Cell;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Shape;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Write;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Observation;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Presence;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Site;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Token;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.realm.RealmArrivalChunks;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.realm.RealmService.ArrivalSite;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.history.WorldCopies;

/** Server-thread operations for living-source FORM and RESTORE_TRUTH. The caller owns charging. */
public final class ConversionService {
    static final ResourceLocation SOURCE = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "conversion");
    private static final String ENTITY_RECORD = SOURCE.toString();
    private static final Set<LivingEntity> TRANSITIONING = new HashSet<>();
    private static LateUndo lateUndo = (level, form, now, at) -> {};

    /** Hears of a form that ended while nobody pressed: its time was up, or its undo had waited. Server thread. */
    @FunctionalInterface
    public interface LateUndo {
        /**
         * @param form what the being was until now, with the body, the thing or the place it had
         * @param now  what it is from now on
         * @param at   where that is
         */
        void ended(ServerLevel level, RecordView form, Outcome now, Vec3 at);
    }

    public static void onLateUndo(LateUndo listener) {
        lateUndo = Objects.requireNonNull(listener);
    }

    /**
     * @param recordId       the newest overwrite the being has from now on; null when none is left and when nothing was done
     * @param representation what it is by now, if that is an entity
     */
    public record Outcome(ResultCode code, @Nullable UUID recordId, @Nullable Entity representation) {
        public boolean success() {
            return code == ResultCode.SUCCESS;
        }

        /** The undo is noted and is done as soon as its thing can be reached. */
        public boolean waits() {
            return code == ResultCode.CANCELLED;
        }
    }

    /**
     * A being in another form. An undo takes its newest overwrite back; then the one before it, if there is one, is the newest.
     *
     * @param id     of the newest overwrite, as are author and time
     * @param result what the being is by now: a block it was made may have become another one
     * @param realm  the arena that this overwrite or one before it ends with
     * @param waits  whether its undo is noted and is done as soon as its thing can be reached
     * @param source what a creature was; null for a player
     * @param answers what was asked of the newest overwrite, as it was granted
     * @param expires the game time in ticks at which the newest overwrite is over by itself; 0 while only an undo ends it
     * @param cells  the blocks it consists of, the one at its site first; empty while it does not stand as a block
     */
    public record RecordView(UUID id, UUID author, UUID subject, boolean player, ConversionResult result,
            long paidSouls, @Nullable UUID realm, Site site, boolean active, long generation, long created,
            boolean waits, @Nullable Component source, FormAnswers answers, long expires, List<BlockPos> cells) {
        public boolean vessel() {
            return !answers.walks() && result.kind() != ConversionResult.Kind.CREATURE;
        }
    }

    private record Placement(Site site, @Nullable Entity entity, List<Cell> cells) {}

    /** Where a thing comes into the world. The room a block takes there was looked for beforehand. */
    private record Spot(ServerLevel level, Vec3 at, float yaw, float pitch, List<Part> room) {}

    /** A player who goes into a thing, and who made him that. The binding is that one's. */
    private record Bound(ServerPlayer player, UUID owner) {}

    private ConversionService() {}

    /** @param id of the newest overwrite of a being */
    public static Optional<RecordView> record(MinecraftServer server, UUID id) {
        return Optional.ofNullable(ConversionLedger.get(server).written(id)).map(ConversionService::view);
    }

    /** The being that is the block at this place. */
    public static Optional<RecordView> being(ServerLevel level, BlockPos pos) {
        return Optional.ofNullable(ConversionLedger.get(level.getServer()).block(level, pos)).map(ConversionService::view);
    }

    /** The being that is this entity, or this item on the ground. One that merely lies in it does not count. */
    public static Optional<RecordView> being(ServerLevel level, Entity thing) {
        var ledger = ConversionLedger.get(level.getServer());
        var entry = thing instanceof ItemEntity drop ? VesselLocations.token(drop.getItem()).map(token -> current(ledger, token)).orElse(null)
                : entityRecord(ledger, thing);
        return Optional.ofNullable(entry).map(ConversionService::view);
    }

    /**
     * What this body was made by an overwrite, also where it is still the being's own: a player as a creature, a being that
     * walks about as a block. Empty for a body that is what it always was.
     */
    public static Optional<RecordView> form(ServerLevel level, LivingEntity body) {
        return Optional.ofNullable(ConversionLedger.get(level.getServer()).body(body.getUUID())).map(ConversionService::view);
    }

    @Nullable
    private static Entry current(ConversionLedger ledger, Token token) {
        Entry entry = ledger.get(token.id());
        return entry != null && token.equals(entry.token()) ? entry : null;
    }

    /** Whether the block at a place is a being in another form. It belongs to that being's record, not to the place. */
    public static boolean holds(ServerLevel level, BlockPos pos) {
        return ConversionLedger.get(level.getServer()).block(level, pos) != null;
    }

    /** The same for a thing. */
    public static boolean holds(ServerLevel level, Entity thing) {
        return entityRecord(ConversionLedger.get(level.getServer()), thing) != null
                || thing instanceof ItemEntity drop && holds(level.getServer(), drop.getItem());
    }

    /** The newest overwrite of the being that this creature or thing is; null when it is none. */
    @Nullable
    public static UUID writeOn(MinecraftServer server, UUID body) {
        Entry entry = ConversionLedger.get(server).body(body);
        return entry == null ? null : entry.last().id();
    }

    /** Whether a stack is such a being, or holds one. */
    public static boolean holds(MinecraftServer server, ItemStack stack) {
        var ledger = ConversionLedger.get(server);
        return VesselLocations.tokens(stack).stream().anyMatch(token -> current(ledger, token) != null);
    }

    /**
     * Whether a form keeps this being: it was changed into another one, or is the body it was changed into. One that died in
     * it only comes back by a death record.
     */
    public static boolean concerns(MinecraftServer server, UUID being) {
        var ledger = ConversionLedger.get(server);
        Entry entry = ledger.subject(being);
        return entry != null && entry.phase != Phase.DEAD || ledger.body(being) != null;
    }

    public static List<RecordView> recordsFor(ServerPlayer author) {
        return records(author.server).stream().filter(form -> form.author().equals(author.getUUID())).toList();
    }

    public static List<RecordView> records(MinecraftServer server) {
        return ConversionLedger.get(server).entries().stream().filter(entry -> entry.phase == Phase.ACTIVE)
                .map(ConversionService::view).toList();
    }

    /** Restores the zeroing player's active form, down to the first change he may not undo, as Restore Truth does. */
    public static Optional<UUID> restoreAfterZeroing(ServerPlayer player) {
        Entry entry = ConversionLedger.get(player.server).subject(player.getUUID());
        if (entry == null || !entry.player) return Optional.empty();
        int kept = entry.writes.size();
        while (kept > 0 && ZeroingContest.mayTakeBack(player, entry.writes.get(kept - 1).author())) kept--;
        UUID author = entry.last().author();
        return kept < entry.writes.size() && undo(player.server, entry, kept, player).success() ? Optional.of(author) : Optional.empty();
    }

    /** Only TWOH's own bound holder may continue to use its overwrite operations. */
    public static boolean keepsOverwriteAccess(ServerPlayer player) {
        return PlayerVessels.binding(player.server, player.getUUID())
                .filter(binding -> SOURCE.equals(binding.source()) && binding.options().keepPowers()).isPresent();
    }

    /** @param answers what {@link FormTable} takes for this change */
    public static ResultCode refusal(ServerPlayer author, LivingEntity target, ConversionResult result, FormAnswers answers,
            BooleanSupplier allowed) {
        if (!allowed.getAsBoolean()) return ResultCode.REFUSED;
        return sourceAndResultStatus(author, target, result, answers);
    }

    private static ResultCode sourceAndResultStatus(ServerPlayer author, LivingEntity target, ConversionResult result, FormAnswers answers) {
        if (!target.isAlive() || target.level() != author.serverLevel()
                || !(target instanceof ServerPlayer)
                        && VesselLocations.entityAt(author.serverLevel(), VesselLocations.entity(target)) != target) {
            return ResultCode.TARGET_LOST;
        }
        LifeClassifier.Verdict source = LifeClassifier.of(target);
        if (source != LifeClassifier.Verdict.LIFE && !(target instanceof ServerPlayer)) return ResultCode.REFUSED;
        Entry form = formOf(author.server, target);
        if (form != null ? !takesAnother(author, form, answers) : PlayerVessels.isBound(target)) return ResultCode.FORM_DECIDES;
        if (form != null && form.thing.equals(result) && form.walks() == answers.walks()
                && form.last().answers().patch() == answers.patch()) return ResultCode.ALREADY_EXISTS;
        if (DisplacedPlayers.hasProtectedCargo(target)) return ResultCode.SPECIAL;

        return switch (result.kind()) {
            case ITEM -> {
                ItemStack item = result.itemStack().orElse(ItemStack.EMPTY);
                yield item.isEmpty() ? ResultCode.FORM_FORBIDDEN : StandProof.protects(item) ? ResultCode.SPECIAL : ResultCode.SUCCESS;
            }
            case BLOCK -> {
                BlockState state = result.blockState().orElse(null);
                if (state == null || state.isAir()) yield ResultCode.FORM_FORBIDDEN;
                if (result.itemStack().map(StandProof::protects).orElse(false)) yield ResultCode.SPECIAL;
                // One that walks takes no cell of the world.
                WalkingForm walking = ConversionWalkers.form(result, answers);
                boolean fits = walking != null ? ConversionWalkers.room(target, walking) != null
                        : !VesselBlocks.roomAt(author.serverLevel(), target.blockPosition(), state, answers.patch(), target.getDirection(),
                                form).isEmpty();
                yield fits ? ResultCode.SUCCESS : ResultCode.POSITION_UNSAFE;
            }
            case CREATURE, OBJECT -> {
                EntityType<?> type = result.entityType().orElse(null);
                if (ConversionResult.entity(author.serverLevel(), type).filter(result::equals).isEmpty()) {
                    yield ResultCode.FORM_FORBIDDEN;
                }
                if (falls(author.serverLevel(), result, target.position(), target.getYRot(), List.of(), target)) {
                    yield ResultCode.POSITION_UNSAFE;
                }
                yield target instanceof ServerPlayer player && result.kind() == ConversionResult.Kind.CREATURE
                        && !ConversionMorphs.canApply(player, type) ? ResultCode.FORM_FORBIDDEN : ResultCode.SUCCESS;
            }
        };
    }

    /** The form this being has, as itself or in the body it was given; null for one that is what it always was. */
    @Nullable
    private static Entry formOf(MinecraftServer server, LivingEntity being) {
        ConversionLedger ledger = ConversionLedger.get(server);
        Entry entry = ledger.body(being.getUUID());
        return entry != null ? entry : ledger.subject(being.getUUID());
    }

    /**
     * Whether this author can make something else of a being that has a form. A creature can be changed again by anybody. One that
     * walks about as a block does so as itself, before and after, so no form can lie under or over that: the author's own ends
     * first, somebody else's stands in the way. The being of a thing is not here at all.
     */
    private static boolean takesAnother(ServerPlayer author, Entry form, FormAnswers answers) {
        if (form.phase != Phase.ACTIVE || form.vessel()) return false;
        return !form.walks() && !answers.walks()
                || form.writes.stream().allMatch(write -> write.author().equals(author.getUUID()));
    }

    public static Outcome convert(ServerPlayer author, LivingEntity target, ConversionResult result,
            long paidSouls, @Nullable UUID realm, BooleanSupplier allowed) {
        return convert(author, target, result, FormAnswers.NONE, paidSouls, realm, allowed);
    }

    /**
     * Makes something else of a being, or of the creature it was made. An undo gives back what it was.
     *
     * @param answers what {@link FormTable} takes for this change; nothing else is asked for here
     */
    public static Outcome convert(ServerPlayer author, LivingEntity target, ConversionResult result, FormAnswers answers,
            long paidSouls, @Nullable UUID realm, BooleanSupplier allowed) {
        ResultCode status = refusal(author, target, result, answers, allowed);
        if (status != ResultCode.SUCCESS) return rejected(status);
        if (paidSouls < 0) return rejected(ResultCode.REFUSED);
        Entry form = formOf(author.server, target);
        if (form != null && form.walks()) {
            return ConversionWalkers.changeAgain(target, form, () -> convert(author, target, result, answers, paidSouls, realm, allowed));
        }
        if (form != null && answers.walks()) {
            Outcome itself = undo(author.server, form, 0, author);
            if (!itself.success()) return itself;
            return itself.representation() instanceof LivingEntity being
                    ? convert(author, being, result, answers, paidSouls, realm, allowed) : rejected(ResultCode.TARGET_LOST);
        }
        if (!TRANSITIONING.add(target)) return rejected(ResultCode.REFUSED);
        try {
            ServerLevel level = author.serverLevel();
            ConversionLedger ledger = ConversionLedger.get(author.server);
            WalkingForm walking = ConversionWalkers.form(result, answers);
            if (result.kind() == ConversionResult.Kind.BLOCK && walking == null) {
                for (var part : VesselBlocks.roomAt(level, target.blockPosition(), result.blockState().orElseThrow(), answers.patch(),
                        target.getDirection())) {
                    BlockState prior = level.getBlockState(part.pos());
                    if (!prior.isAir() && !EraseProbe.allows(level, part.pos(), prior, author)) {
                        return rejected(ResultCode.REFUSED_PROTECTED);
                    }
                }
                status = refusal(author, target, result, answers, allowed);
                if (status != ResultCode.SUCCESS) return rejected(status);
            }
            if (form != null) return changeAgain(author, form, target, result, answers, realm);
            boolean player = target instanceof ServerPlayer;
            var entry = new Entry(target.getUUID(), player, paidSouls, written(author, result, answers, realm, null),
                    player ? new CompoundTag() : snapshot(target), VesselLocations.entity(target));
            entry.exit = RealmService.wayOut(level, target.position(), target);
            if (walking != null) {
                if (!ConversionWalkers.wear(target, walking)) return rejected(ResultCode.POSITION_UNSAFE);
                ledger.add(entry);
                TwohRewindJournal.recordTouched(author.server, entry.subject);
                return new Outcome(ResultCode.SUCCESS, entry.id, target);
            }
            if (target instanceof ServerPlayer morph && !entry.vessel()) {
                if (!ConversionMorphs.apply(morph, result.entityType().orElseThrow(), realm == null)) {
                    return rejected(ResultCode.FORM_FORBIDDEN);
                }
                ledger.add(entry);
                TwohRewindJournal.recordTouched(author.server, entry.subject);
                return new Outcome(ResultCode.SUCCESS, entry.id, target);
            }
            List<Part> room = result.kind() != ConversionResult.Kind.BLOCK ? List.of()
                    : VesselBlocks.roomAt(level, target.blockPosition(), result.blockState().orElseThrow(), answers.patch(), target.getDirection());
            Placement placement = place(Shape.of(result), entry.token(), realm,
                    new Spot(level, target.position(), target.getYRot(), target.getXRot(), room), List.of(), target);
            if (placement == null) return rejected(ResultCode.REFUSED_PROTECTED);
            try {
                if (!allowed.getAsBoolean() || !target.isAlive() || target.level() != level
                        || DisplacedPlayers.hasProtectedCargo(target) || !acceptsResult(placement, entry.token())) {
                    return rejected(ResultCode.REFUSED_PROTECTED);
                }
                if (target instanceof ServerPlayer bound && !bind(new Bound(bound, author.getUUID()), entry, placement.site())) {
                    return rejected(ResultCode.REFUSED_PROTECTED);
                }
                entry.site = placement.site();
                entry.cells = placement.cells();
                ledger.add(entry);
                TwohRewindJournal.recordTouched(author.server, entry.subject);
                if (!player) {
                    List<ServerPlayer> markOwners = entry.vessel() ? List.of() : markedBy(target, author);
                    if (!entry.vessel() && placement.entity() instanceof LivingEntity living) {
                        TwohSoulEnergy.carryRevival(target, living);
                        if (realm == null) transferRealmReturn(target, living);
                    }
                    List<Entity> riders = Riders.letOff(target);
                    target.discard();
                    KeptBodies.hold(target, entry.original);
                    Riders.stepAside(riders);
                    if (placement.entity() instanceof LivingEntity living) moveMarks(markOwners, living);
                }
                awaken(level, placement);
                return new Outcome(ResultCode.SUCCESS, entry.id, placement.entity());
            }
            finally {
                if (ledger.get(entry.id) != entry) rollback(level, placement);
            }
        }
        finally {
            TRANSITIONING.remove(target);
        }
    }

    private static Write written(ServerPlayer author, ConversionResult result, FormAnswers answers, @Nullable UUID realm,
            @Nullable Shape former) {
        return new Write(UUID.randomUUID(), author.getUUID(), result, answers, realm, author.server.overworld().getGameTime(), former);
    }

    /** Makes something else of a being that is a creature by now, and keeps that creature for an undo. */
    private static Outcome changeAgain(ServerPlayer author, Entry entry, LivingEntity body, ConversionResult result, FormAnswers answers,
            @Nullable UUID realm) {
        ServerLevel level = author.serverLevel();
        ConversionResult creature = entry.thing;
        Entity representation;
        if (body instanceof ServerPlayer player && result.kind() == ConversionResult.Kind.CREATURE) {
            if (!wear(player, entry, result, realm)) return rejected(ResultCode.FORM_FORBIDDEN);
            representation = player;
        }
        else {
            ServerPlayer player = body instanceof ServerPlayer morphed ? morphed : null;
            List<Part> room = result.kind() != ConversionResult.Kind.BLOCK ? List.of()
                    : VesselBlocks.roomAt(level, body.blockPosition(), result.blockState().orElseThrow(), answers.patch(), body.getDirection());
            List<ServerPlayer> markOwners = result.kind() == ConversionResult.Kind.CREATURE ? markedBy(body, author) : List.of();
            Placement placement = enter(entry, Shape.of(result), realm, new Spot(level, body.position(), body.getYRot(), body.getXRot(), room),
                    player == null ? VesselLocations.entity(body) : null, player == null ? null : new Bound(player, author.getUUID()));
            if (placement == null) return rejected(ResultCode.REFUSED_PROTECTED);
            if (player != null) ConversionMorphs.clear(player);
            representation = placement.entity();
            if (result.kind() == ConversionResult.Kind.CREATURE) {
                handOver(body, (LivingEntity) representation, markOwners, realm == null);
                // A body that ended with an arena had no way home of its own.
                UUID ending = realm == null ? entry.realm() : null;
                if (ending != null && entry.exit != null) RealmRecovery.get(author.server).setReturn(representation, ending, entry.exit);
            }
        }
        Write next = written(author, result, answers, realm,
                new Shape(creature, null, ItemStack.EMPTY, entry.player ? null : entry.givenUp));
        ConversionLedger.get(author.server).write(entry, next);
        TwohRewindJournal.recordTouched(author.server, entry.subject);
        return new Outcome(ResultCode.SUCCESS, next.id(), representation);
    }

    /** A player goes on as this creature, in the body he has. */
    private static boolean wear(ServerPlayer player, Entry entry, ConversionResult creature, @Nullable UUID arena) {
        EntityType<?> type = creature.entityType().orElse(null);
        if (type == null || !ConversionMorphs.apply(player, type, arena == null)) return false;
        ConversionLifecycle.become(player.server, entry, creature, VesselLocations.entity(player), List.of());
        return true;
    }

    /** What was tied to the body that a creature had is tied to its new one. */
    private static void handOver(LivingEntity former, LivingEntity now, List<ServerPlayer> markOwners, boolean lasting) {
        TwohSoulEnergy.carryRevival(former, now);
        if (lasting) transferRealmReturn(former, now);
        moveMarks(markOwners, now);
    }

    /**
     * Why {@link #reshape} would leave this being as it is; {@code SUCCESS} when nothing stands in the way. Changes nothing.
     *
     * @param id of the newest overwrite of the being
     * @param at where the new thing would come; a block takes exactly this cell
     */
    public static ResultCode reshapeRefusal(ServerPlayer author, UUID id, ConversionResult result, Vec3 at) {
        MinecraftServer server = author.server;
        Entry entry = ConversionLedger.get(server).written(id);
        if (entry == null || entry.phase != Phase.ACTIVE || !entry.vessel()) return ResultCode.TARGET_LOST;
        Observation seen = observe(server, entry);
        if (seen.presence() != Presence.PRESENT) return ResultCode.TARGET_LOST;
        if (entry.thing.equals(result)) return ResultCode.ALREADY_EXISTS;
        ServerPlayer player = entry.player ? server.getPlayerList().getPlayer(entry.subject) : null;
        if (player != null && HostileWrites.hasWholeCorpse(author, player)) return ResultCode.REFUSED_PROTECTED;
        if (protectedThing(server, entry, seen.site())) return ResultCode.SPECIAL;
        Entity body = body(server, seen.site());
        if (result.kind() == ConversionResult.Kind.BLOCK && roomFor(author, entry, result, at, body).isEmpty()
                || falls(author.serverLevel(), result, at, towards(author), entry.cells, body)) return ResultCode.POSITION_UNSAFE;
        if (!entry.player || result.kind() != ConversionResult.Kind.CREATURE) return ResultCode.SUCCESS;
        return player == null ? ResultCode.OFFLINE
                : ConversionMorphs.canApply(player, result.entityType().orElse(null)) ? ResultCode.SUCCESS : ResultCode.FORM_FORBIDDEN;
    }

    /** Only a being that is still itself becomes a portal, so there is no small one to ask for. */
    private static List<Part> roomFor(ServerPlayer author, Entry entry, ConversionResult block, Vec3 at, @Nullable Entity body) {
        return block.blockState().map(state -> VesselBlocks.room(author.serverLevel(), BlockPos.containing(at), state, false,
                author.getDirection(), entry, body)).orElse(List.of());
    }

    /** The yaw of a new thing that looks at him. */
    private static float towards(ServerPlayer author) {
        return author.getDirection().getOpposite().toYRot();
    }

    /** What the being is in the world now, if that is an entity. */
    @Nullable
    private static Entity body(MinecraftServer server, Site site) {
        return site.kind() == Kind.ENTITY ? VesselLocations.entityAt(server.getLevel(site.dimension()), site) : null;
    }

    /**
     * Makes another thing of a being that is a block or an item by now. The being lives on in it, and an undo gives it the
     * present thing back. Whether the author may and can pay is the caller's to ask, and the caller charges for it.
     *
     * @param answers what {@link FormTable} takes for this change
     * @param realm   the arena this overwrite ends with; null when it lasts
     * @see #reshapeRefusal
     */
    public static Outcome reshape(ServerPlayer author, UUID id, ConversionResult result, FormAnswers answers, Vec3 at,
            @Nullable UUID realm) {
        ResultCode status = reshapeRefusal(author, id, result, at);
        if (status != ResultCode.SUCCESS) return rejected(status);
        MinecraftServer server = author.server;
        ConversionLedger ledger = ConversionLedger.get(server);
        Entry entry = ledger.written(id);
        Site site = observe(server, entry).site();
        ServerLevel level = author.serverLevel();
        Write next = written(author, result, answers, realm, former(server, entry, site));
        Entity representation;
        if (entry.player && result.kind() == ConversionResult.Kind.CREATURE) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.subject);
            status = leaveThing(player, entry, result, site, new PlayerVessels.Location(level.dimension(), at), realm);
            if (status != ResultCode.SUCCESS) return rejected(status);
            representation = player;
        }
        else {
            List<Part> room = result.kind() == ConversionResult.Kind.BLOCK ? roomFor(author, entry, result, at, body(server, site)) : List.of();
            Placement placement = enter(entry, Shape.of(result), realm, new Spot(level, at, towards(author), 0, room), site, null);
            if (placement == null) return rejected(ResultCode.REFUSED_PROTECTED);
            representation = placement.entity();
        }
        ledger.write(entry, next);
        TwohRewindJournal.recordTouched(server, entry.subject);
        return new Outcome(ResultCode.SUCCESS, next.id(), representation);
    }

    /** What the being is right now, for the undo of what comes next. */
    private static Shape former(MinecraftServer server, Entry entry, Site site) {
        if (site.kind() == Kind.BLOCK) {
            return new Shape(entry.thing, server.getLevel(site.dimension()).getBlockState(entry.cells.getFirst().pos()), ItemStack.EMPTY);
        }
        if (entry.thing.kind() != ConversionResult.Kind.ITEM) return Shape.of(entry.thing);
        // Who took it up as a block gets his bucket back, so it is not in one again.
        return tookUp(entry) ? Shape.of(entry.last().result())
                : new Shape(entry.thing, null, VesselLocations.stack(server, site, entry.token()));
    }

    /** Whether somebody took the block up in a bucket of his own. */
    private static boolean tookUp(Entry entry) {
        return entry.thing.kind() == ConversionResult.Kind.ITEM && entry.last().result().kind() == ConversionResult.Kind.BLOCK;
    }

    /** A player comes out of his thing as a creature. */
    private static ResultCode leaveThing(ServerPlayer player, Entry entry, ConversionResult creature, @Nullable Site site,
            PlayerVessels.Location at, @Nullable UUID realm) {
        ConversionLedger ledger = ConversionLedger.get(player.server);
        EntityType<?> type = creature.entityType().orElse(null);
        if (type == null || !ConversionMorphs.apply(player, type, realm == null)) return ResultCode.FORM_FORBIDDEN;
        if (!takeAway(player.server, site, entry)) {
            ConversionMorphs.clear(player);
            return ResultCode.TARGET_LOST;
        }
        entry.generation++;
        PlayerVessels.release(player, entry.bindingToken, new PlayerVessels.Release(at, false));
        ConversionLifecycle.become(player.server, entry, creature, VesselLocations.entity(player), List.of());
        ledger.phase(entry, Phase.ACTIVE);
        return ResultCode.SUCCESS;
    }

    public static ResultCode restoreRefusal(ServerPlayer author, UUID id, BooleanSupplier allowed) {
        if (!allowed.getAsBoolean()) return ResultCode.REFUSED;
        Entry entry = ConversionLedger.get(author.server).written(id);
        if (entry == null || entry.phase != Phase.ACTIVE) return ResultCode.TARGET_LOST;
        if (!author.getUUID().equals(entry.last().author())) return ResultCode.REFUSED;
        return restoreStatus(author.server, entry, author);
    }

    /** Takes the author's overwrite back: the being is itself again, or the thing it was before that overwrite. */
    public static Outcome restore(ServerPlayer author, UUID id, BooleanSupplier allowed) {
        ResultCode status = restoreRefusal(author, id, allowed);
        return status == ResultCode.SUCCESS ? undoNewest(author.server, id, author) : rejected(status);
    }

    /** The same for one that broke off: it alone goes, and the creature he had made of the being before is there again. */
    public static Outcome breakOff(ServerPlayer author, UUID id) {
        ResultCode status = restoreRefusal(author, id, () -> true);
        if (status != ResultCode.SUCCESS) return rejected(status);
        Entry entry = ConversionLedger.get(author.server).written(id);
        return undo(author.server, entry, entry.writes.size() - 1, author);
    }

    /** Takes a write back whoever wrote it. Called only after the server command layer has verified administrator permission. */
    public static Outcome restoreAsAdmin(MinecraftServer server, UUID id) {
        return undoNewest(server, id, null);
    }

    /**
     * Who wrote the newest overwrites of a being since a moment, newest first. Each is asked by itself, down to the first one
     * that stays: whatever lies under that stays with it. Empty when the newest stays or there is no such overwrite.
     *
     * @param id             of the newest overwrite
     * @param momentGameTime in ticks; what was written in that very tick stays
     * @param writers        whose overwrites may go
     */
    public static List<UUID> writersSince(MinecraftServer server, UUID id, long momentGameTime, Predicate<UUID> writers) {
        Entry entry = ConversionLedger.get(server).written(id);
        return entry == null ? List.of() : entry.writes.reversed().stream()
                .takeWhile(write -> write.created() > momentGameTime && writers.test(write.author())).map(Write::author).toList();
    }

    /**
     * Takes back that many of the newest overwrites of a being, whoever wrote them, and none before those. Called only by a
     * Return to Zero, server thread.
     *
     * @param id     of the newest overwrite
     * @param writes how many go, at least one; an undo that has to wait is noted for all of them
     */
    public static Outcome restoreNewest(MinecraftServer server, UUID id, int writes) {
        Entry entry = ConversionLedger.get(server).written(id);
        return entry == null || writes < 1 ? rejected(ResultCode.TARGET_LOST) : undo(server, entry, entry.writes.size() - writes, null);
    }

    private static Outcome undoNewest(MinecraftServer server, UUID id, @Nullable ServerPlayer hint) {
        Entry entry = ConversionLedger.get(server).written(id);
        return entry == null ? rejected(ResultCode.TARGET_LOST) : undo(server, entry, entry.beforeNewest(), hint);
    }

    public static boolean keepsVesselReviveSnapshot(LivingEntity subject) {
        if (!(subject.level() instanceof ServerLevel level)) return false;
        Entry entry = ConversionLedger.get(level.getServer()).subject(subject.getUUID());
        return entry != null && !entry.player && entry.vessel() && entry.phase == Phase.ACTIVE;
    }

    public static Optional<UUID> deathConversion(LivingEntity subject) {
        if (!(subject.level() instanceof ServerLevel level)) return Optional.empty();
        ConversionLedger ledger = ConversionLedger.get(level.getServer());
        Entry entry = subject instanceof ServerPlayer ? ledger.subject(subject.getUUID()) : entityRecord(ledger, subject);
        return entry == null ? Optional.empty() : Optional.of(entry.id);
    }

    /** Reattaches an actual revived entity after the caller has reconciled its death drops. */
    @Nullable
    public static Entity onRevived(LivingEntity revived, @Nullable UUID id) {
        if (id == null || !(revived.level() instanceof ServerLevel level)) return revived;
        ConversionLedger ledger = ConversionLedger.get(level.getServer());
        Entry entry = ledger.get(id);
        ConversionWalkers.takeOffEnded(revived);
        if (entry == null || entry.phase != Phase.DEAD && entry.phase != Phase.WAITING_RESPAWN
                && (entry.phase != Phase.ACTIVE || entry.vessel())) return revived;
        if (entry.player) {
            if (!(revived instanceof ServerPlayer player) || !entry.subject.equals(revived.getUUID())) return revived;
            if (!entry.vessel()) {
                ConversionEvents.supersedeDeath(revived);
                if (entry.waits() && !ConversionLifecycle.isFormerAgain(player, entry)) return revived;
            }
            if (entry.vessel()) {
                Placement rebuilt = goesOn(level.getServer(), entry) ? rebuildVessel(player, entry) : null;
                return rebuilt == null ? revived : rebuilt.entity();
            }
            reactivateMorph(player, entry);
            return revived;
        }
        if (!entry.vessel()) {
            if (!entry.thing.entityType().filter(type -> type == revived.getType()).isPresent()
                    || !revived.getUUID().equals(entry.site.entity())) return revived;
            ConversionEvents.supersedeDeath(revived);
            stamp(revived, entry);
            ConversionLifecycle.move(level.getServer(), entry, VesselLocations.entity(revived));
            ledger.phase(entry, Phase.ACTIVE);
            return revived;
        }
        if (!EntityType.getKey(revived.getType()).toString().equals(entry.original.getString("id"))
                || !goesOn(level.getServer(), entry)) return revived;
        CompoundTag original = snapshot(revived);
        Placement placement = rebuildVessel(revived, entry);
        if (placement == null) return revived;
        original.putUUID("UUID", entry.subject);
        entry.original = original;
        ledger.setDirty();
        revived.discard();
        KeptBodies.hold(revived, original);
        return placement.entity();
    }

    /**
     * A being that was in a thing is alive again, and itself. What was over by then is not made once more.
     *
     * @return whether anything is left of its form to make again; else its record is closed
     */
    static boolean goesOn(MinecraftServer server, Entry entry) {
        int kept = outliving(server, entry);
        if (kept < entry.writes.size()) ConversionLedger.get(server).keep(entry, kept);
        return kept > 0;
    }

    /**
     * How many of its overwrites a being has when it comes back to life, the oldest ones: a time that ran out ends them, a noted
     * end, and a closed arena.
     */
    static int outliving(MinecraftServer server, Entry entry) {
        long now = server.overworld().getGameTime();
        int kept = entry.lasting(entry.waits() ? entry.undoTo : entry.writes.size(), now);
        UUID arena = entry.realm(kept);
        return arena == null || TwohRealm.isSessionLive(server, arena) ? kept : entry.lasting(entry.outlasting(arena), now);
    }

    /**
     * Does a player the harm that comes from what his form is, such as water does to a blaze or dry land to a fish. If he dies
     * of it, that form is over with this death, whatever has hurt him before. Server side.
     *
     * @param harm does it and says whether he was hurt
     * @return what that says
     */
    public static boolean harmedByForm(ServerPlayer player, BooleanSupplier harm) {
        boolean lived = player.isAlive();
        boolean hurt = harm.getAsBoolean();
        Entry entry = lived && player.isDeadOrDying() ? ConversionLedger.get(player.server).subject(player.getUUID()) : null;
        if (entry != null && entry.phase == Phase.ACTIVE && !entry.vessel()) ConversionLifecycle.endWithDeath(player.server, entry);
        return hurt;
    }

    /** Restores realm-priced conversions before their subjects or things cross the realm exit. */
    public static Outcome restoreRealm(MinecraftServer server, UUID id, UUID realm) {
        return restoreRealm(server, id, realm, null);
    }

    public static Outcome restoreRealm(MinecraftServer server, UUID id, UUID realm, @Nullable ServerPlayer player) {
        Entry entry = ConversionLedger.get(server).written(id);
        return entry != null && realm.equals(entry.realm()) ? undo(server, entry, entry.outlasting(realm), player)
                : rejected(ResultCode.TARGET_LOST);
    }

    /** An arena that ends keeps its blocks and objects. What was put into a being among them lies down first, to be sent home. */
    public static void emptyThings(ServerLevel level, Predicate<Vec3> ending) {
        for (Entry entry : ConversionLedger.get(level.getServer()).entries()) {
            // A being that walks goes home itself, with all it holds.
            if (entry.phase != Phase.ACTIVE || entry.walks() || entry.site.dimension() != level.dimension()
                    || !ending.test(entry.site.position())) continue;
            Observation seen = observe(level.getServer(), entry);
            if (seen.presence() != Presence.PRESENT) continue;
            for (Cell cell : entry.cells) VesselContents.leave(level, cell.pos(), Blocks.AIR.defaultBlockState());
            if (entry.thing.kind() == ConversionResult.Kind.OBJECT) VesselContents.leave(VesselLocations.entityAt(level, seen.site()));
        }
    }

    public static List<RecordView> recordsInRealm(MinecraftServer server, UUID realm) {
        return ConversionLedger.get(server).entries().stream()
                .filter(entry -> entry.phase == Phase.ACTIVE && realm.equals(entry.realm()))
                .map(ConversionService::view).toList();
    }

    private static ResultCode restoreStatus(MinecraftServer server, Entry entry, @Nullable ServerPlayer hint) {
        if (entry.player && !entry.vessel()) {
            return player(server, entry, hint) != null || !entry.waits() ? ResultCode.SUCCESS : ResultCode.OFFLINE;
        }
        Observation seen = observe(server, entry);
        return switch (seen.presence()) {
            case PRESENT -> !entry.walks() && protectedThing(server, entry, seen.site()) ? ResultCode.SPECIAL
                    : ResultCode.SUCCESS;
            case UNAVAILABLE -> entry.waits() ? ResultCode.OFFLINE : ResultCode.SUCCESS;
            case ABSENT -> ResultCode.SUCCESS;
        };
    }

    /**
     * Every way to undo a form ends here. While its thing is out of reach the undo waits, so that there are never two bodies;
     * a thing that is gone gives its being back where it was last seen.
     *
     * @param most how many of its overwrites may stay, the oldest ones; those that are over by now go with the others. With
     *             none left the being is itself again
     */
    static Outcome undo(MinecraftServer server, Entry entry, int most, @Nullable ServerPlayer hint) {
        if (entry.phase != Phase.ACTIVE) return rejected(ResultCode.TARGET_LOST);
        ConversionLedger ledger = ConversionLedger.get(server);
        int kept = entry.lasting(most, server.overworld().getGameTime());
        ServerPlayer subject = entry.player ? player(server, entry, hint) : null;
        if (entry.walks()) {
            LivingEntity being = entry.player ? subject : ConversionWalkers.being(server, entry);
            if (being == null) return waiting(ledger, entry, kept);
            return new Outcome(ResultCode.SUCCESS, null, ConversionWalkers.end(being));
        }
        if (entry.player && !entry.vessel()) {
            // The dead go into no thing.
            if (subject == null || kept > 0 && !subject.isAlive()) return waiting(ledger, entry, kept);
            if (kept > 0) return stepBack(server, entry, kept, VesselLocations.entity(subject), false, subject);
            if (ConversionMorphs.hasForm(subject) && !ConversionMorphs.clear(subject)) return rejected(ResultCode.TARGET_LOST);
            TwohRewindJournal.recordTouched(server, entry.subject);
            ledger.remove(entry);
            return new Outcome(ResultCode.SUCCESS, null, subject);
        }
        Observation seen = locate(server, entry);
        if (seen.presence() == Presence.UNAVAILABLE) return waiting(ledger, entry, kept);
        Site site = seen.site();
        ServerLevel level = server.getLevel(site.dimension());
        boolean there = seen.presence() == Presence.PRESENT;
        if (there && protectedThing(server, entry, site)) return rejected(ResultCode.SPECIAL);
        if (kept > 0) return stepBack(server, entry, kept, site, there, hint);
        ArrivalSite ground = ground(server, entry, site);
        // After the server died the creature can be here already. It stays where it is then.
        LivingEntity present = entry.player ? null : original(server, entry);
        LivingEntity restored = entry.player ? subject : present != null ? present : spawnOriginal(ground.level(), ground.position(), entry);
        if (!entry.player && restored == null) return rejected(ResultCode.REFUSED_PROTECTED);

        LivingEntity former = there && !entry.player && !entry.vessel()
                && VesselLocations.entityAt(level, site) instanceof LivingEntity living ? living : null;
        List<ServerPlayer> markOwners = former == null ? List.of() : markedBy(former, hint);
        if (!takeAway(server, there ? site : null, entry)) {
            if (!entry.player && present == null) restored.discard();
            return rejected(ResultCode.TARGET_LOST);
        }
        // Only now is a block's own cell free again.
        ArrivalSite room = room(server, entry, ground, restored);
        if (entry.player) {
            // With no room anywhere he comes to his respawn point.
            ArrivalSite at = room != null ? room : ground;
            var release = new PlayerVessels.Release(new PlayerVessels.Location(at.level().dimension(), at.position()), room == null);
            if (subject != null) PlayerVessels.release(subject, entry.bindingToken, release);
            else PlayerVessels.release(server, entry.subject, entry.bindingToken, release);
        }
        else {
            if (present == null) restored = moveTo(restored, room != null ? room : RealmService.home(server, null));
            if (former != null) TwohSoulEnergy.carryRevival(former, restored);
            if (entry.realm() == null && former != null) transferRealmReturn(former, restored);
            moveMarks(markOwners, restored);
        }
        if (restored != null) RealmService.cameHome(restored);
        TwohRewindJournal.recordTouched(server, entry.subject);
        ledger.remove(entry);
        return new Outcome(ResultCode.SUCCESS, null, restored);
    }

    /**
     * Gives the being the thing back that it was before the newest overwrites.
     *
     * @param there whether its present thing is at this site
     * @param hint  a player who may be on none of the server's lists
     */
    private static Outcome stepBack(MinecraftServer server, Entry entry, int kept, Site site, boolean there, @Nullable ServerPlayer hint) {
        ConversionLedger ledger = ConversionLedger.get(server);
        ArrivalSite ground = ground(server, entry, site);
        if (!ReturnPlaces.ready(ground.level(), ground.position(), EntityType.ITEM.getDimensions().makeBoundingBox(Vec3.ZERO))) {
            RealmService.warm(ground);
            return waiting(ledger, entry, kept);
        }
        Shape former = entry.writes.get(kept).former();
        if (former.isCreature()) return creatureAgain(server, entry, kept, ground, there ? site : null, hint);
        // A player who is a creature by now goes into the thing again.
        ServerPlayer morphed = entry.vessel() ? null : player(server, entry, hint);
        Entity body = morphed != null || !there || site.kind() != Kind.ENTITY ? morphed
                : VesselLocations.entityAt(ground.level(), site);
        Spot spot = nearest(ground, former.block() == null ? 0 : yaw(former.block()), 0, former, entry.writes.get(kept - 1).answers().patch(),
                entry, body);
        if (spot == null) return rejected(ResultCode.POSITION_UNSAFE);
        Placement placement = enter(entry, former, entry.realm(kept), spot, there ? site : null,
                morphed == null ? null : new Bound(morphed, entry.owner(kept)));
        if (placement == null) return rejected(ResultCode.REFUSED_PROTECTED);
        if (morphed != null) ConversionMorphs.clear(morphed);
        ledger.takeBack(entry, kept);
        TwohRewindJournal.recordTouched(server, entry.subject);
        return new Outcome(ResultCode.SUCCESS, entry.last().id(), placement.entity());
    }

    /**
     * The same when it was a creature before them.
     *
     * @param site where its present thing or body is; null when that is gone
     */
    private static Outcome creatureAgain(MinecraftServer server, Entry entry, int kept, ArrivalSite ground, @Nullable Site site,
            @Nullable ServerPlayer hint) {
        ConversionLedger ledger = ConversionLedger.get(server);
        Shape former = entry.writes.get(kept).former();
        UUID arena = entry.realm(kept);
        boolean vessel = entry.vessel();
        LivingEntity being;
        if (entry.player) {
            ServerPlayer player = player(server, entry, hint);
            // Nobody becomes a creature while he is dead or away.
            if (player == null || !player.isAlive()) return waiting(ledger, entry, kept);
            var at = new PlayerVessels.Location(ground.level().dimension(), ground.position());
            ResultCode status = vessel ? leaveThing(player, entry, former.thing(), site, at, arena)
                    : wear(player, entry, former.thing(), arena) ? ResultCode.SUCCESS : ResultCode.FORM_FORBIDDEN;
            if (status != ResultCode.SUCCESS) return rejected(status);
            being = player;
        }
        else {
            LivingEntity body = !vessel && site != null
                    && VesselLocations.entityAt(server.getLevel(site.dimension()), site) instanceof LivingEntity living ? living : null;
            List<ServerPlayer> markOwners = body == null ? List.of() : markedBy(body, hint);
            Spot spot = new Spot(ground.level(), ground.position(), body == null ? 0 : body.getYRot(), body == null ? 0 : body.getXRot(), List.of());
            Placement placement = enter(entry, former, arena, spot, site, null);
            if (placement == null) return rejected(ResultCode.REFUSED_PROTECTED);
            being = (LivingEntity) placement.entity();
            if (body != null) handOver(body, being, markOwners, arena == null);
        }
        if (vessel) being = makeRoom(server, entry, being);
        RealmService.cameHome(being);
        ledger.takeBack(entry, kept);
        TwohRewindJournal.recordTouched(server, entry.subject);
        return new Outcome(ResultCode.SUCCESS, entry.last().id(), being);
    }

    /** Where somebody looks for whom this block stands as it does, in degrees. A portal is made across his view. */
    private static float yaw(BlockState block) {
        if (block.getOptionalValue(BlockStateProperties.HORIZONTAL_AXIS).filter(Direction.Axis.Z::equals).isPresent()) return Direction.WEST.toYRot();
        return block.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).map(Direction::toYRot).orElse(0F);
    }

    /** Where a being that is itself again has room: at its thing's place or beside it, else where it was changed, or null. */
    @Nullable
    static ArrivalSite room(MinecraftServer server, Entry entry, ArrivalSite ground, @Nullable LivingEntity being) {
        EntityType<?> type = being == null ? EntityType.PLAYER : being.getType();
        AABB body = (being == null ? EntityType.PLAYER.getDimensions() : being.getDimensions(Pose.STANDING)).makeBoundingBox(Vec3.ZERO);
        for (ArrivalSite place : places(server, entry, ground)) {
            Vec3 at = ReturnPlaces.near(place.level(), place.position(), body, type, being);
            if (at != null) return new ArrivalSite(place.level(), at);
        }
        return null;
    }

    /**
     * Brings a being that has just come out of a thing to where it has room: where it is or beside that, else where it was
     * changed, else its spawn.
     *
     * @return the being from now on: a mob that had to go to another world is a new entity there
     */
    static LivingEntity makeRoom(MinecraftServer server, Entry entry, LivingEntity being) {
        var here = new ArrivalSite((ServerLevel) being.level(), being.position());
        ArrivalSite room = room(server, entry, here, being);
        if (here.equals(room)) return being;
        if (!(being instanceof ServerPlayer player)) return moveTo(being, room != null ? room : RealmService.home(server, null));
        return RealmArrivalChunks.offHisBlock(player, () -> {
            if (room == null) player.changeDimension(player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING));
            else player.teleportTo(room.level(), room.position().x, room.position().y, room.position().z, player.getYRot(), player.getXRot());
            return player;
        });
    }

    /** The order in which a being or its thing looks for a place: this one first, then where the being was changed. */
    private static List<ArrivalSite> places(MinecraftServer server, Entry entry, ArrivalSite first) {
        return closed(server, entry.changedAt) ? List.of(first)
                : List.of(first, new ArrivalSite(server.getLevel(entry.changedAt.dimension()), entry.changedAt.position()));
    }

    /** A mob that goes to another world is a new entity there. */
    static LivingEntity moveTo(LivingEntity being, ArrivalSite site) {
        Vec3 at = site.position();
        if (being.level() == site.level()) {
            being.moveTo(at.x, at.y, at.z, being.getYRot(), being.getXRot());
            return being;
        }
        Entity moved = being.changeDimension(new DimensionTransition(site.level(), at, Vec3.ZERO, being.getYRot(), being.getXRot(),
                arrived -> ReturnPlaces.wake(site.level(), arrived)));
        return moved instanceof LivingEntity arrived ? arrived : being;
    }

    private static Outcome waiting(ConversionLedger ledger, Entry entry, int kept) {
        ledger.waitForUndo(entry, kept);
        return new Outcome(ResultCode.CANCELLED, entry.last().id(), null);
    }

    /** Does an undo that had to wait; its row leaves its author's list. */
    static boolean finishWaiting(MinecraftServer server, Entry entry) {
        RecordView form = view(entry);
        Outcome outcome = undo(server, entry, entry.undoTo, null);
        if (!outcome.success()) return false;
        Entity body = outcome.representation();
        ServerLevel level = body != null ? (ServerLevel) body.level() : server.getLevel(form.site().dimension());
        if (level != null) lateUndo.ended(level, form, outcome, body != null ? body.position() : form.site().position());
        ServerPlayer author = server.getPlayerList().getPlayer(form.author());
        if (author != null) DisplacedPlayers.refreshRows(author);
        return true;
    }

    /** Where the being of a thing at this site can stand again: right there, or outside once that arena has closed. */
    private static ArrivalSite ground(MinecraftServer server, Entry entry, Site site) {
        return closed(server, site) ? RealmService.home(server, entry.exit)
                : new ArrivalSite(server.getLevel(site.dimension()), standing(site));
    }

    /** Where nothing stays: a world that is no more, or an arena from the moment it closes. */
    static boolean closed(MinecraftServer server, Site site) {
        ServerLevel level = server.getLevel(site.dimension());
        return level == null || level.dimension() == TwohRealm.DIMENSION && !RealmService.isOpen(level, standing(site));
    }

    /** The place an undo of this form would bring its being to; empty while the undo would have to wait. */
    public static Optional<ArrivalSite> landing(MinecraftServer server, UUID id) {
        Entry entry = ConversionLedger.get(server).written(id);
        if (entry == null || entry.phase != Phase.ACTIVE) return Optional.empty();
        Observation seen = locate(server, entry);
        return seen.presence() == Presence.UNAVAILABLE ? Optional.empty() : Optional.of(ground(server, entry, seen.site()));
    }

    /** On top of a storage; everything else is where it stands or lies. */
    static Vec3 standing(Site site) {
        return site.kind() == Kind.CONTAINER ? site.position().add(0, 1, 0) : site.position();
    }

    private static void transferRealmReturn(LivingEntity former, LivingEntity replacement) {
        if (!(replacement.level() instanceof ServerLevel level) || level.dimension() != TwohRealm.DIMENSION) return;
        var recovery = RealmRecovery.get(level.getServer());
        recovery.returnFor(former).ifPresent(entry -> {
            recovery.setReturn(replacement, entry.sessionId(), entry.point());
            recovery.clearReturn(former, entry.sessionId());
        });
    }

    private static List<ServerPlayer> markedBy(LivingEntity former, @Nullable ServerPlayer hint) {
        MinecraftServer server = ((ServerLevel) former.level()).getServer();
        List<ServerPlayer> owners = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (OverwriteMarks.hasMark(player, former)) owners.add(player);
        }
        if (hint != null && !owners.contains(hint) && OverwriteMarks.hasMark(hint, former)) owners.add(hint);
        return owners;
    }

    private static void moveMarks(List<ServerPlayer> owners, LivingEntity replacement) {
        for (ServerPlayer player : owners) OverwriteMarks.carry(player, replacement);
    }

    static Observation observe(MinecraftServer server, Entry entry) {
        // An erasure keeps an erased body: its form goes on when it comes back.
        if (entry.site.kind() == Kind.ENTITY && DisplacedPlayers.isErased(server, entry.site.entity())) {
            return new Observation(Presence.UNAVAILABLE, entry.site);
        }
        ResourceLocation block = entry.thing.kind() == ConversionResult.Kind.BLOCK ? entry.thing.id() : null;
        Observation seen = VesselLocations.observe(server, entry.site, entry.token(), block);
        for (int i = 1; entry.site.kind() == Kind.BLOCK && i < entry.cells.size() && seen.presence() != Presence.ABSENT; i++) {
            Site cell = new Site(Kind.BLOCK, entry.site.dimension(), Vec3.atBottomCenterOf(entry.cells.get(i).pos()), null);
            Presence there = VesselLocations.observe(server, cell, entry.token(), block).presence();
            if (there != Presence.PRESENT) seen = new Observation(there, entry.site);
        }
        return outOfTheWorld(server, seen.site()) ? new Observation(Presence.ABSENT, seen.site()) : seen;
    }

    /** Left behind in an arena that has ended, or in a world that is no more. A player's own storages go where he goes. */
    static boolean outOfTheWorld(MinecraftServer server, Site site) {
        if (site.kind() == Kind.INVENTORY || site.kind() == Kind.ENDER_CHEST) return false;
        ServerLevel level = server.getLevel(site.dimension());
        return level == null || RealmService.isSpent(level, site.position());
    }

    /** As {@link #observe}, but follows an item that somebody or something took along unseen. */
    static Observation locate(MinecraftServer server, Entry entry) {
        Observation seen = observe(server, entry);
        if (seen.presence() != Presence.ABSENT || entry.thing.kind() != ConversionResult.Kind.ITEM) return seen;
        Site found = VesselLocations.search(server, entry.site, entry.token());
        return found == null ? seen : new Observation(Presence.PRESENT, found);
    }

    /** The being that this entity was made for, whether or not it still is that one. */
    @Nullable
    static Entry stampedFor(ConversionLedger ledger, Entity entity) {
        CompoundTag data = entity.getPersistentData();
        return data.hasUUID(ENTITY_RECORD) ? ledger.get(data.getUUID(ENTITY_RECORD)) : null;
    }

    @Nullable
    static Entry entityRecord(ConversionLedger ledger, Entity entity) {
        Entry entry = stampedFor(ledger, entity);
        if (entry == null) return null;
        UUID body = entity.getUUID();
        return body.equals(entry.site.entity()) || entry.phase == Phase.DEAD && body.equals(entry.subject) ? entry : null;
    }

    static void stamp(Entity entity, Entry entry) {
        entity.getPersistentData().putUUID(ENTITY_RECORD, entry.id);
        UUID arena = entry.realm();
        if (arena != null && TwohRealm.isSessionLive(entity.getServer(), arena)) TwohSoulEnergy.markRealmBound(entity, arena);
    }

    private static boolean stamped(Entity entity, Entry entry) {
        CompoundTag data = entity.getPersistentData();
        return data.hasUUID(ENTITY_RECORD) && data.getUUID(ENTITY_RECORD).equals(entry.id);
    }

    private static CompoundTag snapshot(LivingEntity source) {
        CompoundTag tag = EntityStateRestore.capture(source).tag().copy();
        tag.putString("id", EntityType.getKey(source.getType()).toString());
        tag.remove("Passengers");
        tag.remove("Leash");
        tag.remove("SleepX");
        tag.remove("SleepY");
        tag.remove("SleepZ");
        return tag;
    }

    /** The creature itself, if it is alive in the world. */
    @Nullable
    private static LivingEntity original(MinecraftServer server, Entry entry) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(entry.subject) instanceof LivingEntity being && being.isAlive()) return being;
        }
        return null;
    }

    @Nullable
    static LivingEntity spawnOriginal(ServerLevel level, Vec3 at, Entry entry) {
        for (ServerLevel other : level.getServer().getAllLevels()) {
            if (other.getEntity(entry.subject) != null) return null;
        }
        List<ItemStack> over = new ArrayList<>();
        Entity made = KeptBodies.make(level, entry.original, over);
        if (made == null) return null;
        if (made instanceof LivingEntity living) {
            living.moveTo(at.x, at.y, at.z, living.getYRot(), living.getXRot());
            if (level.addFreshEntity(living)) {
                WorldCopies.lay(level, at, over);
                ReturnPlaces.wake(level, living);
                return living;
            }
        }
        KeptBodies.putAway(made);
        return null;
    }

    /**
     * A block takes the nearest cell with room, everything else the place itself. Null when there is no room or nothing to hang
     * on, or while the mod the block comes from is missing.
     *
     * @param patch a small portal instead of one block of it
     */
    @Nullable
    private static Spot nearest(ArrivalSite place, float yaw, float pitch, Shape shape, boolean patch, Entry entry, @Nullable Entity body) {
        List<Part> room = List.of();
        if (shape.thing().kind() == ConversionResult.Kind.BLOCK) {
            if (shape.block() != null) {
                room = VesselBlocks.nearestRoom(place.level(), BlockPos.containing(place.position()), shape.block(), patch,
                        Direction.fromYRot(yaw), entry, body);
            }
            if (room.isEmpty()) return null;
        }
        if (falls(place.level(), shape.thing(), place.position(), yaw, entry.cells, body)) return null;
        return new Spot(place.level(), place.position(), yaw, pitch, room);
    }

    /** Whether nothing there holds the new thing, should it be one that hangs. */
    private static boolean falls(ServerLevel level, ConversionResult thing, Vec3 at, float yaw, List<Cell> going, @Nullable Entity former) {
        EntityType<?> type = thing.entityType().orElse(null);
        return type != null && HungThings.hangs(level, type) && hang(level, type, at, yaw, going, former) == null;
    }

    @Nullable
    private static Entity hang(ServerLevel level, EntityType<?> type, Vec3 at, float yaw, List<Cell> going, @Nullable Entity former) {
        return HungThings.hang(level, type, BlockPos.containing(at), Direction.fromYRot(yaw), HungThings.REACH_BLOCKS,
                new HungThings.Gone(going.stream().map(Cell::pos).collect(Collectors.toSet()), former));
    }

    /**
     * Makes the thing. Null when nobody lets it into the world, or while the mod it comes from is missing.
     *
     * @param going  the blocks that the new thing takes the place of
     * @param former the body that it takes the place of
     */
    @Nullable
    private static Placement place(Shape shape, Token token, @Nullable UUID realm, Spot spot, List<Cell> going, @Nullable Entity former) {
        ServerLevel level = spot.level();
        MinecraftServer server = level.getServer();
        if (shape.thing().kind() == ConversionResult.Kind.BLOCK) {
            List<Cell> cells = FormTrials.making(server, shape.thing(), () -> VesselBlocks.make(level, spot.room(), going));
            return cells.isEmpty() ? null : new Placement(VesselLocations.block(level, cells.getFirst().pos()), null, cells);
        }

        Vec3 at = spot.at();
        List<ItemStack> over = new ArrayList<>();
        Entity entity;
        if (shape.thing().kind() == ConversionResult.Kind.ITEM) {
            if (shape.item().isEmpty()) return null;
            ItemStack stack = shape.item().copy();
            VesselLocations.tag(stack, token);
            ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
            item.setNeverPickUp();
            item.setDeltaMovement(0, 0, 0);
            entity = item;
        }
        else {
            EntityType<?> type = shape.thing().entityType().orElse(null);
            boolean hangs = type != null && HungThings.hangs(level, type);
            entity = type == null ? null : hangs ? hang(level, type, at, spot.yaw(), going, former)
                    : FormTrials.making(server, shape.thing(), () -> shape.body() == null
                            // The place was looked for with the size that its kind has.
                            ? FormBodies.make(level, type, at, spot.yaw(), spot.pitch(), body -> body.getBbWidth() <= type.getWidth()
                                    && body.getBbHeight() <= type.getHeight() || level.noCollision(body))
                            : KeptBodies.make(level, shape.body(), over));
            if (entity == null || shape.thing().kind() == ConversionResult.Kind.CREATURE && !(entity instanceof LivingEntity)) return null;
            if (!hangs) entity.moveTo(at.x, at.y, at.z, spot.yaw(), spot.pitch());
            entity.getPersistentData().putUUID(ENTITY_RECORD, token.id());
            if (entity instanceof Mob mob) mob.setPersistenceRequired();
            if (realm != null) TwohSoulEnergy.markRealmBound(entity, realm);
        }
        boolean there = false;
        try {
            there = FormTrials.making(server, shape.thing(), () -> level.addFreshEntity(entity));
        }
        finally {
            // Broken off after it was in: what it holds is still in the record it was made of.
            if (!there && entity.isAddedToLevel()) WorldCopies.takeOut(entity);
            else if (!there) KeptBodies.putAway(entity);
        }
        if (!there) return null;
        WorldCopies.lay(level, at, over);
        return new Placement(VesselLocations.entity(entity), entity, List.of());
    }

    private static boolean acceptsResult(Placement placement, Token token) {
        if (placement.entity() instanceof ItemEntity item) {
            return item.isAlive() && VesselLocations.token(item.getItem()).filter(token::equals).isPresent()
                    && !StandProof.protects(item.getItem());
        }
        return placement.entity() == null || placement.entity().isAlive() && !StandProof.carriesProtected(placement.entity());
    }

    static void reactivateMorph(ServerPlayer player, Entry entry) {
        var type = entry.thing.entityType().orElse(null);
        if (!ConversionMorphs.hasForm(player) && (type == null || !ConversionMorphs.apply(player, type, entry.realm() == null))) {
            return;
        }
        ConversionMorphs.refresh(player);
        ConversionLedger ledger = ConversionLedger.get(player.server);
        ledger.become(entry, entry.thing, VesselLocations.entity(player), List.of());
        ledger.phase(entry, Phase.ACTIVE);
    }

    /** A being that comes back to life is again what the overwrite made it, whatever had become of that. */
    @Nullable
    static Placement rebuildVessel(LivingEntity revived, Entry entry) {
        Shape shape = Shape.of(entry.last().result());
        if (revived instanceof ServerPlayer player && shape.isCreature()) {
            // The thing he died as was over by then. What is left is the creature he had been before.
            ConversionLifecycle.become(player.server, entry, shape.thing(), VesselLocations.entity(player), List.of());
            reactivateMorph(player, entry);
            return new Placement(entry.site, player, List.of());
        }
        Spot spot = nearest(new ArrivalSite((ServerLevel) revived.level(), revived.position()), revived.getYRot(), revived.getXRot(),
                shape, entry.last().answers().patch(), entry, revived);
        return spot == null ? null : enter(entry, shape, entry.realm(), spot, null,
                revived instanceof ServerPlayer player ? new Bound(player, entry.owner()) : null);
    }

    /** Makes the thing of a living form again where it was last seen or had come in from, else where its being was changed. */
    static void remake(MinecraftServer server, Entry entry) {
        EntityType<?> type = entry.thing.entityType().orElse(EntityType.ITEM);
        AABB body = type.getDimensions().makeBoundingBox(Vec3.ZERO);
        Shape shape = Shape.of(entry.thing);
        for (ArrivalSite place : places(server, entry, ground(server, entry, entry.site))) {
            if (!ReturnPlaces.ready(place.level(), place.position(), body)) {
                RealmService.warm(place);
                return;
            }
            // A block looks for a cell itself.
            Vec3 at = shape.thing().kind() == ConversionResult.Kind.BLOCK ? place.position()
                    : ReturnPlaces.landing(place.level(), place.position(), body, type, null);
            Spot spot = at == null ? null : nearest(new ArrivalSite(place.level(), at), 0, 0, shape, entry.last().answers().patch(), entry, null);
            if (spot != null) {
                enter(entry, shape, entry.realm(), spot, null, null);
                return;
            }
        }
    }

    /**
     * Makes the being this thing from now on. The new generation voids whatever is left of the thing it was, should that turn
     * up again.
     *
     * @param old   where that thing is and is used up; null when it is gone or its being is out of it already
     * @param bound the player who goes into the thing; null when he is in the one before it, and for a creature
     * @return null when nothing has changed
     */
    @Nullable
    private static Placement enter(Entry entry, Shape shape, @Nullable UUID realm, Spot spot, @Nullable Site old, @Nullable Bound bound) {
        MinecraftServer server = spot.level().getServer();
        ConversionLedger ledger = ConversionLedger.get(server);
        ServerLevel before = server.getLevel((old != null ? old : entry.site).dimension());
        List<Cell> cells = entry.cells;
        Phase phase = entry.phase;
        UUID binding = entry.bindingToken;
        List<Cell> going = old != null && old.kind() == Kind.BLOCK && spot.level() == before ? cells : List.of();
        boolean overBlocks = !going.isEmpty() && !spot.room().isEmpty();
        // Its own cells are free from here on, and what happens in them is no end.
        ledger.phase(entry, Phase.PENDING_DEATH);
        Token token = new Token(entry.id, entry.generation + 1);
        Placement placement = null;
        boolean entered = false;
        try {
            if (overBlocks) giveWay(before, cells);
            else if (old == null && phase == Phase.ACTIVE && before != null) VesselBlocks.clearRest(before, entry.thing, cells);
            if (bound != null) entry.bindingToken = UUID.randomUUID();
            placement = place(shape, token, realm, spot, going, old == null ? null : body(server, old));
            entered = placement != null && acceptsResult(placement, token) && (bound == null || bind(bound, entry, placement.site()))
                    && (old == null || overBlocks || consume(before, old, entry));
        }
        catch (RuntimeException failure) {
            obstructed(ledger, entry, failure);
        }
        if (!entered) {
            if (placement != null) rollback(spot.level(), placement);
            entry.bindingToken = binding;
            ledger.phase(entry, phase);
            return null;
        }
        entry.generation = token.generation();
        entry.destroyer = null;
        entry.direct = null;
        ConversionLifecycle.become(server, entry, shape.thing(), placement.site(), placement.cells());
        ledger.phase(entry, Phase.ACTIVE);
        awaken(spot.level(), placement);
        if (overBlocks) VesselBlocks.wakeAround(before, cells);
        return placement;
    }

    private static void awaken(ServerLevel level, Placement placement) {
        if (placement.entity() instanceof ItemEntity item) item.setDefaultPickUpDelay();
        VesselBlocks.wake(level, placement.cells());
    }

    private static boolean bind(Bound bound, Entry entry, Site site) {
        ServerPlayer player = bound.player();
        PlayerVessels.Anchor anchor = anchor(player.server, site);
        entry.savedMode = player.gameMode.getGameModeForPlayer();
        return anchor != null && PlayerVessels.bind(player, entry.bindingToken, SOURCE, bound.owner(), anchor, options(entry, bound.owner()));
    }

    private static PlayerVessels.Options options(Entry entry, UUID owner) {
        return new PlayerVessels.Options(entry.subject.equals(owner), false);
    }

    /** The binding the core holds, or ought to hold, for the player in this thing. */
    static PlayerVessels.Binding binding(MinecraftServer server, Entry entry) {
        var place = new PlayerVessels.Location(entry.site.dimension(), entry.site.position());
        var anchor = Objects.requireNonNullElse(anchor(server, entry.site),
                new PlayerVessels.Anchor(PlayerVessels.AnchorKind.ITEM, place, null));
        return new PlayerVessels.Binding(entry.bindingToken, SOURCE, entry.owner(), anchor, options(entry, entry.owner()), entry.savedMode, place);
    }

    @Nullable
    static PlayerVessels.Anchor anchor(MinecraftServer server, Site site) {
        ServerLevel level = server.getLevel(site.dimension());
        if (level == null) return null;
        return switch (site.kind()) {
            case BLOCK, CONTAINER -> PlayerVessels.Anchor.block(level, BlockPos.containing(site.position()));
            case INVENTORY, ENDER_CHEST, UNTRACKED -> PlayerVessels.Anchor.item(level, site.position());
            case ENTITY, CARRIER -> {
                Entity current = VesselLocations.entityAt(level, site);
                yield current != null ? PlayerVessels.Anchor.entity(current)
                        : PlayerVessels.Anchor.entity(site.entity(), new PlayerVessels.Location(site.dimension(), site.position()));
            }
        };
    }

    private static boolean protectedThing(MinecraftServer server, Entry entry, Site site) {
        if (entry.thing.kind() == ConversionResult.Kind.ITEM) return VesselLocations.protectedVessel(server, site, entry.token());
        ServerLevel level = server.getLevel(site.dimension());
        if (level == null) return false;
        if (site.kind() == Kind.BLOCK) return entry.cells.stream().anyMatch(cell -> protectedBlock(level, cell.pos()));
        Entity body = VesselLocations.entityAt(level, site);
        return body != null && StandProof.carriesProtected(body);
    }

    private static boolean protectedBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (StandProof.protects(state.getBlock().asItem().getDefaultInstance())) return true;
        var blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) return false;
        if (blockEntity instanceof Container inventory) {
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                if (StandProof.protects(inventory.getItem(slot))) return true;
            }
        }
        if (protectedItems(BlockOverwrites.itemHandler(level, pos, state, blockEntity, null))) return true;
        for (Direction side : Direction.values()) {
            if (protectedItems(BlockOverwrites.itemHandler(level, pos, state, blockEntity, side))) return true;
        }
        return false;
    }

    private static boolean protectedItems(@Nullable IItemHandler inventory) {
        if (inventory == null) return false;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (StandProof.protects(inventory.getStackInSlot(slot))) return true;
        }
        return false;
    }

    /**
     * Uses the thing up while its being lives on, which is no end of it.
     *
     * @param site where the thing is; null when it is gone already
     * @return false when it is still there, with its being in it
     */
    private static boolean takeAway(MinecraftServer server, @Nullable Site site, Entry entry) {
        ConversionLedger ledger = ConversionLedger.get(server);
        ledger.phase(entry, Phase.PENDING_DEATH);
        try {
            if (site == null || consume(server.getLevel(site.dimension()), site, entry)) return true;
        }
        catch (RuntimeException failure) {
            obstructed(ledger, entry, failure);
        }
        ledger.phase(entry, Phase.ACTIVE);
        return false;
    }

    /** A block or an entity of another mod threw. An undo that waited is given up, else it would fail again every two seconds. */
    private static void obstructed(ConversionLedger ledger, Entry entry, RuntimeException failure) {
        if (!entry.obstructed) {
            LogUtils.getLogger().error("The form of {} at {} could not be changed", entry.subject, entry.site, failure);
        }
        entry.obstructed = true;
        ledger.cancelUndo(entry);
    }

    /**
     * Uses the thing up. No rewind makes it again beside its being, unless it would take along what others had in it. A write
     * on one place leaves that lying there.
     */
    static boolean consume(ServerLevel level, Site site, Entry entry) {
        if (entry.thing.kind() == ConversionResult.Kind.ITEM) {
            // A storage that does not give it out keeps an ordinary item: its stamp is void from here on.
            boolean left = VesselContents.leave(level, standing(site), VesselLocations.removeItem(level.getServer(), site, entry.token(),
                    tookUp(entry) ? new ItemStack(Items.BUCKET) : ItemStack.EMPTY));
            if (!left && site.kind() == Kind.ENTITY) TwohRewindJournal.recordFormer(level.getServer(), site.entity(), false);
            return true;
        }
        if (site.kind() == Kind.BLOCK) {
            if (protectedThing(level.getServer(), entry, site)) return false;
            giveWay(level, entry.cells);
            VesselBlocks.clear(level, entry.cells);
            return entry.cells.stream().allMatch(cell -> level.getBlockState(cell.pos()) == cell.stood());
        }
        Entity entity = VesselLocations.entityAt(level, site);
        if (site.kind() == Kind.CARRIER) {
            if (!(entity instanceof EnderMan enderman)) return false;
            enderman.setCarriedBlock(null);
            return true;
        }
        if (entity == null || !stamped(entity, entry) || StandProof.carriesProtected(entity)) return false;
        TwohRewindJournal.recordFormer(level.getServer(), entity.getUUID(), VesselContents.leave(entity));
        List<Entity> riders = Riders.letOff(entity);
        entry.givenUp = entity instanceof LivingEntity body ? snapshot(body) : null;
        entity.discard();
        if (entry.givenUp != null) KeptBodies.hold(entity, entry.givenUp);
        Riders.stepAside(riders);
        return true;
    }

    private static void giveWay(ServerLevel level, List<Cell> cells) {
        for (Cell cell : cells) {
            if (level.getBlockEntity(cell.pos()) == null) TwohRewindJournal.recordBlock(level, cell.pos());
            else TwohRewindJournal.recordFormerBlock(level, cell.pos());
            VesselContents.leave(level, cell.pos(), cell.stood());
        }
    }

    private static void rollback(ServerLevel level, Placement placement) {
        // What it holds is still in the record it was made of, and must not fall beside that.
        if (placement.entity() != null) WorldCopies.takeOut(placement.entity());
        VesselBlocks.clear(level, placement.cells());
    }

    @Nullable
    private static ServerPlayer player(MinecraftServer server, Entry entry, @Nullable ServerPlayer hint) {
        return hint != null && hint.getUUID().equals(entry.subject) ? hint : server.getPlayerList().getPlayer(entry.subject);
    }

    private static Outcome rejected(ResultCode code) {
        return new Outcome(code, null, null);
    }

    private static RecordView view(Entry entry) {
        Write last = entry.last();
        return new RecordView(last.id(), last.author(), entry.subject, entry.player, entry.thing, entry.paidSouls, entry.realm(),
                entry.site, entry.phase == Phase.ACTIVE, entry.generation, last.created(), entry.waits(),
                entry.player ? null : EntityType.byString(entry.original.getString("id")).map(EntityType::getDescription).orElse(null),
                last.answers(), entry.end(last), entry.cells.stream().map(Cell::pos).toList());
    }
}
