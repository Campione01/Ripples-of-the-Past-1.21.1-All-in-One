package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Observation;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Presence;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Site;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.history.SilentBlocks;

/** Server-thread operations for living-source FORM and RESTORE_TRUTH. The caller owns charging. */
public final class ConversionService {
    static final ResourceLocation SOURCE = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "conversion");
    private static final String ENTITY_RECORD = SOURCE.toString();
    private static final Set<LivingEntity> TRANSITIONING = new HashSet<>();

    public record Outcome(ResultCode code, @Nullable UUID recordId, @Nullable Entity representation) {
        public boolean success() {
            return code == ResultCode.SUCCESS;
        }
    }

    public record RecordView(UUID id, UUID author, UUID subject, boolean player, ConversionResult result,
            long paidSouls, @Nullable UUID realm, Site site, boolean active, long generation) {
        public boolean vessel() {
            return result.kind() != ConversionResult.Kind.CREATURE;
        }
    }

    private record Placement(Site site, @Nullable Entity entity, CompoundTag replacedBlock) {}

    private ConversionService() {}

    public static Optional<RecordView> record(MinecraftServer server, UUID id) {
        return Optional.ofNullable(ConversionLedger.get(server).get(id)).map(ConversionService::view);
    }

    public static List<RecordView> recordsFor(ServerPlayer author) {
        return ConversionLedger.get(author.server).entries().stream()
                .filter(entry -> entry.phase == Phase.ACTIVE && entry.author.equals(author.getUUID()))
                .map(ConversionService::view).toList();
    }

    /** Restores the zeroing player's active form through the same settlement as Restore Truth. */
    public static Optional<UUID> restoreAfterZeroing(ServerPlayer player) {
        Entry entry = ConversionLedger.get(player.server).subject(player.getUUID());
        if (entry == null || !entry.player || !canRestore(player.server, entry, player)) {
            return Optional.empty();
        }
        return finishRestore(player.server, entry, player).success() ? Optional.of(entry.author) : Optional.empty();
    }

    /** Only TWOH's own bound holder may continue to use its overwrite operations. */
    public static boolean keepsOverwriteAccess(ServerPlayer player) {
        return PlayerVessels.binding(player.server, player.getUUID())
                .filter(binding -> SOURCE.equals(binding.source()) && binding.options().keepPowers()).isPresent();
    }

    public static ResultCode refusal(ServerPlayer author, LivingEntity target, ConversionResult result, BooleanSupplier allowed) {
        if (!allowed.getAsBoolean()) return ResultCode.REFUSED;
        return sourceAndResultStatus(author, target, result);
    }

    private static ResultCode sourceAndResultStatus(ServerPlayer author, LivingEntity target, ConversionResult result) {
        if (!target.isAlive() || target.level() != author.serverLevel()
                || !(target instanceof ServerPlayer)
                        && VesselLocations.entityAt(author.serverLevel(), VesselLocations.entity(target)) != target) {
            return ResultCode.TARGET_LOST;
        }
        LifeClassifier.Verdict source = LifeClassifier.of(target);
        if (source != LifeClassifier.Verdict.LIFE && !(target instanceof ServerPlayer)) return ResultCode.REFUSED;
        if (ConversionLedger.get(author.server).subject(target.getUUID()) != null
                || ConversionLedger.get(author.server).body(target.getUUID()) != null || PlayerVessels.isBound(target)) {
            return ResultCode.ALREADY_EXISTS;
        }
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
                yield canPlaceBlock(author.serverLevel(), target.blockPosition(), state)
                        ? ResultCode.SUCCESS : ResultCode.REFUSED_PROTECTED;
            }
            case CREATURE, OBJECT -> {
                EntityType<?> type = result.entityType().orElse(null);
                if (ConversionResult.entity(author.serverLevel(), type).filter(result::equals).isEmpty()) {
                    yield ResultCode.FORM_FORBIDDEN;
                }
                yield target instanceof ServerPlayer player && result.kind() == ConversionResult.Kind.CREATURE
                        && !ConversionMorphs.canApply(player, type) ? ResultCode.FORM_FORBIDDEN : ResultCode.SUCCESS;
            }
        };
    }

    public static Outcome convert(ServerPlayer author, LivingEntity target, ConversionResult result,
            long paidSouls, @Nullable UUID realm, BooleanSupplier allowed) {
        ResultCode status = refusal(author, target, result, allowed);
        if (status != ResultCode.SUCCESS) return rejected(status);
        if (paidSouls < 0 || !TRANSITIONING.add(target)) return rejected(ResultCode.REFUSED);
        try {
            ServerLevel level = author.serverLevel();
            ConversionLedger ledger = ConversionLedger.get(author.server);
            if (result.kind() == ConversionResult.Kind.BLOCK) {
                BlockPos pos = target.blockPosition();
                BlockState prior = level.getBlockState(pos);
                if (!prior.isAir() && !EraseProbe.allows(level, pos, prior, author)) {
                    return rejected(ResultCode.REFUSED_PROTECTED);
                }
                status = refusal(author, target, result, allowed);
                if (status != ResultCode.SUCCESS) return rejected(status);
            }
            boolean player = target instanceof ServerPlayer;
            var entry = new Entry(UUID.randomUUID(), author.getUUID(), target.getUUID(), player, result, paidSouls,
                    realm, player ? new CompoundTag() : snapshot(target), VesselLocations.entity(target), now(author.server));
            if (target instanceof ServerPlayer morph && !entry.vessel()) {
                if (!ConversionMorphs.apply(morph, result.entityType().orElseThrow(), realm == null)) {
                    return rejected(ResultCode.FORM_FORBIDDEN);
                }
                ledger.add(entry);
                return new Outcome(ResultCode.SUCCESS, entry.id, target);
            }
            Placement placement = place(entry, target);
            if (placement == null) return rejected(ResultCode.REFUSED_PROTECTED);
            try {
                if (!allowed.getAsBoolean() || !target.isAlive() || target.level() != level
                        || DisplacedPlayers.hasProtectedCargo(target) || !acceptsResult(placement, entry)) {
                    return rejected(ResultCode.REFUSED_PROTECTED);
                }
                if (target instanceof ServerPlayer bound && !bind(bound, entry, placement.site())) {
                    return rejected(ResultCode.REFUSED_PROTECTED);
                }
                entry.site = placement.site();
                entry.replacedBlock = placement.replacedBlock();
                ledger.add(entry);
                if (!player) {
                    List<ServerPlayer> markOwners = entry.vessel() ? List.of() : markedBy(target, author);
                    if (entry.realm == null && !entry.vessel() && placement.entity() instanceof LivingEntity living) {
                        transferRealmReturn(target, living);
                    }
                    target.discard();
                    if (placement.entity() instanceof LivingEntity living) moveMarks(markOwners, living);
                }
                enablePickup(placement);
                return new Outcome(ResultCode.SUCCESS, entry.id, placement.entity());
            }
            finally {
                if (ledger.get(entry.id) != entry) rollback(level, placement, entry);
            }
        }
        finally {
            TRANSITIONING.remove(target);
        }
    }

    public static ResultCode restoreRefusal(ServerPlayer author, UUID id, BooleanSupplier allowed) {
        if (!allowed.getAsBoolean()) return ResultCode.REFUSED;
        Entry entry = ConversionLedger.get(author.server).get(id);
        if (entry == null || entry.phase != Phase.ACTIVE) return ResultCode.TARGET_LOST;
        if (!author.getUUID().equals(entry.author)) return ResultCode.REFUSED;
        return restoreStatus(author.server, entry, author);
    }

    public static Outcome restore(ServerPlayer author, UUID id, BooleanSupplier allowed) {
        ResultCode status = restoreRefusal(author, id, allowed);
        return status == ResultCode.SUCCESS ? finishRestore(author.server, ConversionLedger.get(author.server).get(id), author)
                : rejected(status);
    }

    /** Called only after the server command layer has verified administrator permission. */
    public static Outcome restoreAsAdmin(MinecraftServer server, UUID id) {
        Entry entry = ConversionLedger.get(server).get(id);
        return canRestore(server, entry, null) ? finishRestore(server, entry, null) : rejected(ResultCode.TARGET_LOST);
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
        if (entry == null || entry.phase != Phase.DEAD && entry.phase != Phase.WAITING_RESPAWN
                && (entry.phase != Phase.ACTIVE || entry.vessel())) return revived;
        if (entry.player) {
            if (!(revived instanceof ServerPlayer player) || !entry.subject.equals(revived.getUUID())) return revived;
            if (entry.vessel()) {
                Placement rebuilt = rebuildVessel(player, entry);
                return rebuilt == null ? revived : rebuilt.entity();
            }
            ConversionEvents.supersedeDeath(revived);
            reactivateMorph(player, entry);
            return revived;
        }
        if (!entry.vessel()) {
            if (!entry.result.entityType().filter(type -> type == revived.getType()).isPresent()
                    || !revived.getUUID().equals(entry.site.entity())) return revived;
            ConversionEvents.supersedeDeath(revived);
            stamp(revived, entry);
            ledger.move(entry, VesselLocations.entity(revived), now(level.getServer()));
            ledger.phase(entry, Phase.ACTIVE);
            return revived;
        }
        if (!EntityType.getKey(revived.getType()).toString().equals(entry.original.getString("id"))) return revived;
        CompoundTag original = snapshot(revived);
        Placement placement = rebuildVessel(revived, entry);
        if (placement == null) return revived;
        original.putUUID("UUID", entry.subject);
        entry.original = original;
        ledger.setDirty();
        revived.discard();
        return placement.entity();
    }

    /** Restores realm-priced conversions before their subjects or things cross the realm exit. */
    public static Outcome restoreRealm(MinecraftServer server, UUID id, UUID realm) {
        return restoreRealm(server, id, realm, null);
    }

    public static Outcome restoreRealm(MinecraftServer server, UUID id, UUID realm, @Nullable ServerPlayer player) {
        Entry entry = ConversionLedger.get(server).get(id);
        if (entry == null || !realm.equals(entry.realm) || !canRestore(server, entry, player)) {
            return rejected(ResultCode.TARGET_LOST);
        }
        return finishRestore(server, entry, player);
    }

    public static List<RecordView> recordsInRealm(MinecraftServer server, UUID realm) {
        return ConversionLedger.get(server).entries().stream()
                .filter(entry -> entry.phase == Phase.ACTIVE && realm.equals(entry.realm))
                .map(ConversionService::view).toList();
    }

    static boolean canRestore(MinecraftServer server, @Nullable Entry entry, @Nullable ServerPlayer hint) {
        return restoreStatus(server, entry, hint) == ResultCode.SUCCESS;
    }

    private static ResultCode restoreStatus(MinecraftServer server, @Nullable Entry entry, @Nullable ServerPlayer hint) {
        if (entry == null || entry.phase != Phase.ACTIVE) return ResultCode.TARGET_LOST;
        if (entry.player && !entry.vessel()) {
            ServerPlayer player = player(server, entry, hint);
            return player != null && ConversionMorphs.hasForm(player) ? ResultCode.SUCCESS : ResultCode.TARGET_LOST;
        }
        if (entry.player && PlayerVessels.binding(server, entry.subject)
                .filter(binding -> entry.bindingToken.equals(binding.token())).isEmpty()) return ResultCode.TARGET_LOST;
        Observation observation = observe(server, entry);
        if (observation.presence() != Presence.PRESENT) return ResultCode.TARGET_LOST;
        Site site = observation.site();
        ServerLevel level = server.getLevel(site.dimension());
        if (level == null) return ResultCode.TARGET_LOST;
        if (entry.result.kind() == ConversionResult.Kind.ITEM) {
            if (VesselLocations.protectedVessel(server, site, entry.token())) return ResultCode.SPECIAL;
            return VesselLocations.canRemoveItem(server, site, entry.token()) ? ResultCode.SUCCESS : ResultCode.TARGET_LOST;
        }
        if (entry.result.kind() == ConversionResult.Kind.BLOCK) {
            return protectedBlock(level, BlockPos.containing(site.position())) ? ResultCode.SPECIAL : ResultCode.SUCCESS;
        }
        Entity body = VesselLocations.entityAt(level, site);
        return body != null && StandProof.carriesProtected(body) ? ResultCode.SPECIAL : ResultCode.SUCCESS;
    }

    static Outcome finishRestore(MinecraftServer server, Entry entry, @Nullable ServerPlayer hint) {
        ConversionLedger ledger = ConversionLedger.get(server);
        if (entry.player && !entry.vessel()) {
            ServerPlayer player = player(server, entry, hint);
            if (player == null || !ConversionMorphs.clear(player)) return rejected(ResultCode.TARGET_LOST);
            ledger.remove(entry);
            return new Outcome(ResultCode.SUCCESS, entry.id, player);
        }
        Site site = observe(server, entry).site();
        ServerLevel level = server.getLevel(site.dimension());
        if (level == null) return rejected(ResultCode.TARGET_LOST);
        LivingEntity restored = entry.player ? player(server, entry, hint) : spawnOriginal(level, site, entry);
        if (!entry.player && restored == null) return rejected(ResultCode.REFUSED_PROTECTED);

        LivingEntity former = !entry.player && !entry.vessel() && VesselLocations.entityAt(level, site) instanceof LivingEntity living
                ? living : null;
        List<ServerPlayer> markOwners = former == null ? List.of() : markedBy(former, hint);
        // A removal performed by RESTORE_TRUTH is not a destruction.
        ledger.phase(entry, Phase.PENDING_DEATH);
        if (!consume(level, site, entry)) {
            ledger.phase(entry, Phase.ACTIVE);
            if (restored != null && !entry.player) restored.discard();
            return rejected(ResultCode.TARGET_LOST);
        }
        if (entry.player) {
            var release = new PlayerVessels.Release(new PlayerVessels.Location(site.dimension(), site.position()), false);
            if (restored instanceof ServerPlayer player) PlayerVessels.release(player, entry.bindingToken, release);
            else PlayerVessels.release(server, entry.subject, entry.bindingToken, release);
        }
        ledger.remove(entry);
        if (!entry.player && restored != null) {
            if (entry.realm == null && former != null) transferRealmReturn(former, restored);
            moveMarks(markOwners, restored);
        }
        return new Outcome(ResultCode.SUCCESS, entry.id, restored);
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
        for (ServerPlayer player : owners) OverwriteMarks.contact(player, replacement);
    }

    static Observation observe(MinecraftServer server, Entry entry) {
        return VesselLocations.observe(server, entry.site, entry.token(),
                entry.result.kind() == ConversionResult.Kind.BLOCK ? entry.result.id() : null);
    }

    @Nullable
    static Entry entityRecord(ConversionLedger ledger, Entity entity) {
        CompoundTag data = entity.getPersistentData();
        Entry entry = data.hasUUID(ENTITY_RECORD) ? ledger.get(data.getUUID(ENTITY_RECORD)) : null;
        if (entry == null) return null;
        UUID body = entity.getUUID();
        return body.equals(entry.site.entity()) || entry.phase == Phase.DEAD && body.equals(entry.subject) ? entry : null;
    }

    static void stamp(Entity entity, Entry entry) {
        entity.getPersistentData().putUUID(ENTITY_RECORD, entry.id);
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

    @Nullable
    static LivingEntity spawnOriginal(ServerLevel level, Site where, Entry entry) {
        for (ServerLevel other : level.getServer().getAllLevels()) {
            if (other.getEntity(entry.subject) != null) return null;
        }
        Entity loaded = EntityType.loadEntityRecursive(entry.original.copy(), level, Function.identity());
        if (!(loaded instanceof LivingEntity living)) return null;
        living.moveTo(where.position().x, where.position().y, where.position().z, living.getYRot(), living.getXRot());
        return level.addFreshEntity(living) ? living : null;
    }

    @Nullable
    private static Placement place(Entry entry, LivingEntity origin) {
        ServerLevel level = (ServerLevel) origin.level();
        if (entry.result.kind() == ConversionResult.Kind.BLOCK) {
            BlockPos pos = origin.blockPosition();
            BlockState result = entry.result.blockState().orElseThrow();
            if (entry.generation > 0) {
                for (int i = 0; i < 2 && !canPlaceBlock(level, pos, result); i++) pos = pos.above();
            }
            if (!canPlaceBlock(level, pos, result)) return null;
            BlockState prior = level.getBlockState(pos);
            if (!SilentBlocks.set(level, pos, result)) return null;
            return new Placement(VesselLocations.block(level, pos), null, NbtUtils.writeBlockState(prior));
        }

        Entity entity;
        if (entry.result.kind() == ConversionResult.Kind.ITEM) {
            ItemStack stack = entry.result.itemStack().orElseThrow();
            VesselLocations.tag(stack, entry.token());
            ItemEntity item = new ItemEntity(level, origin.getX(), origin.getY(), origin.getZ(), stack);
            item.setNeverPickUp();
            item.setDeltaMovement(0, 0, 0);
            entity = item;
        }
        else {
            entity = entry.result.entityType().orElseThrow().create(level);
            if (entity == null || entry.result.kind() == ConversionResult.Kind.CREATURE && !(entity instanceof LivingEntity)) return null;
            entity.moveTo(origin.getX(), origin.getY(), origin.getZ(), origin.getYRot(), origin.getXRot());
            stamp(entity, entry);
            if (entry.realm != null) {
                TwohSoulEnergy.markRealmBound(entity, entry.realm);
            }
        }
        if (!level.addFreshEntity(entity)) return null;
        return new Placement(VesselLocations.entity(entity), entity, new CompoundTag());
    }

    private static boolean canPlaceBlock(ServerLevel level, BlockPos pos, BlockState result) {
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                || ConversionLedger.get(level.getServer()).block(level, pos) != null) return false;
        BlockState old = level.getBlockState(pos);
        return old.getBlock() != result.getBlock() && old.canBeReplaced() && !old.hasBlockEntity()
                && !StandProof.protects(new ItemStack(old.getBlock())) && result.canSurvive(level, pos);
    }

    private static boolean acceptsResult(Placement placement, Entry entry) {
        if (placement.entity() instanceof ItemEntity item) {
            return item.isAlive() && VesselLocations.token(item.getItem()).filter(entry.token()::equals).isPresent()
                    && !StandProof.protects(item.getItem());
        }
        return placement.entity() == null || placement.entity().isAlive() && !StandProof.carriesProtected(placement.entity());
    }

    static void reactivateMorph(ServerPlayer player, Entry entry) {
        var type = entry.result.entityType().orElse(null);
        if (!ConversionMorphs.hasForm(player) && (type == null || !ConversionMorphs.apply(player, type, entry.realm == null))) {
            return;
        }
        ConversionMorphs.refresh(player);
        ConversionLedger ledger = ConversionLedger.get(player.server);
        ledger.move(entry, VesselLocations.entity(player), now(player.server));
        ledger.phase(entry, Phase.ACTIVE);
    }

    @Nullable
    static Placement rebuildVessel(LivingEntity revived, Entry entry) {
        ServerLevel level = (ServerLevel) revived.level();
        long generation = entry.generation;
        UUID binding = entry.bindingToken;
        entry.generation++;
        entry.bindingToken = UUID.randomUUID();
        Placement placement = place(entry, revived);
        if (placement == null || !acceptsResult(placement, entry)
                || revived instanceof ServerPlayer player && !bind(player, entry, placement.site())) {
            if (placement != null) rollback(level, placement, entry);
            entry.generation = generation;
            entry.bindingToken = binding;
            return null;
        }
        entry.replacedBlock = placement.replacedBlock();
        entry.destroyer = null;
        entry.direct = null;
        ConversionLedger ledger = ConversionLedger.get(level.getServer());
        ledger.move(entry, placement.site(), now(level.getServer()));
        ledger.phase(entry, Phase.ACTIVE);
        enablePickup(placement);
        return placement;
    }

    private static void enablePickup(Placement placement) {
        if (placement.entity() instanceof ItemEntity item) item.setDefaultPickUpDelay();
    }

    private static boolean bind(ServerPlayer bound, Entry entry, Site site) {
        PlayerVessels.Anchor anchor = anchor(bound.server, site);
        entry.savedMode = bound.gameMode.getGameModeForPlayer();
        return anchor != null && PlayerVessels.bind(bound, entry.bindingToken, SOURCE, entry.author, anchor,
                new PlayerVessels.Options(entry.subject.equals(entry.author), false));
    }

    @Nullable
    static PlayerVessels.Anchor anchor(MinecraftServer server, Site site) {
        ServerLevel level = server.getLevel(site.dimension());
        if (level == null) return null;
        return switch (site.kind()) {
            case BLOCK, CONTAINER -> PlayerVessels.Anchor.block(level, BlockPos.containing(site.position()));
            case INVENTORY, UNTRACKED -> PlayerVessels.Anchor.item(level, site.position());
            case ENTITY -> {
                Entity current = VesselLocations.entityAt(level, site);
                yield current != null ? PlayerVessels.Anchor.entity(current)
                        : PlayerVessels.Anchor.entity(site.entity(), new PlayerVessels.Location(site.dimension(), site.position()));
            }
        };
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
        if (protectedItems(level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, blockEntity, null))) return true;
        for (Direction side : Direction.values()) {
            if (protectedItems(level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, blockEntity, side))) return true;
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

    private static boolean consume(ServerLevel level, Site site, Entry entry) {
        return switch (entry.result.kind()) {
            case BLOCK -> {
                BlockPos pos = BlockPos.containing(site.position());
                if (protectedBlock(level, pos)) yield false;
                BlockState old = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), entry.replacedBlock);
                boolean changed = SilentBlocks.set(level, pos, old);
                if (changed) SilentBlocks.wake(level, List.of(pos));
                yield changed;
            }
            case ITEM -> VesselLocations.removeItem(level.getServer(), site, entry.token());
            case CREATURE, OBJECT -> {
                Entity entity = VesselLocations.entityAt(level, site);
                if (entity == null || entityRecord(ConversionLedger.get(level.getServer()), entity) != entry
                        || StandProof.carriesProtected(entity)) yield false;
                entity.discard();
                yield true;
            }
        };
    }

    private static void rollback(ServerLevel level, Placement placement, Entry entry) {
        if (placement.entity() != null) placement.entity().discard();
        else {
            entry.replacedBlock = placement.replacedBlock();
            consume(level, placement.site(), entry);
        }
    }

    @Nullable
    private static ServerPlayer player(MinecraftServer server, Entry entry, @Nullable ServerPlayer hint) {
        return hint != null && hint.getUUID().equals(entry.subject) ? hint : server.getPlayerList().getPlayer(entry.subject);
    }

    static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    private static Outcome rejected(ResultCode code) {
        return new Outcome(code, null, null);
    }

    private static RecordView view(Entry entry) {
        return new RecordView(entry.id, entry.author, entry.subject, entry.player, entry.result,
                entry.paidSouls, entry.realm, entry.site, entry.phase == Phase.ACTIVE, entry.generation);
    }
}
