package rotp.addons.twoh.overwrite;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.world.FinishedChunks;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The Saint's Corpse writes use D4C's current custody and the ordinary overwrite ledger. */
public final class CorpseInterventions {
    private static final ResourceLocation SIGHT = TheWorldOverHeavenAddon.id("corpse_visibility");
    private static final ResourceLocation PULL = TheWorldOverHeavenAddon.id("corpse_resonance_pull");
    private static final ResourceLocation REARRANGE = TheWorldOverHeavenAddon.id("corpse_rearrangement");
    public static final ResourceLocation HANDOVER = TheWorldOverHeavenAddon.id("corpse_erosion_handover");
    private static final ResourceLocation SUPPRESS = TheWorldOverHeavenAddon.id("corpse_passive_suppression");
    private static final ResourceLocation UNSLOT = TheWorldOverHeavenAddon.id("corpse_force_unslot");
    private static final ResourceLocation SPINE = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_spine");
    private static final String PULL_COOLDOWN = "rotp_twoh:corpse_resonance_until";
    private static final String PULL_OWNER = "rotp_twoh:corpse_resonance_record";
    private static final String CARRIED_COMPONENTS = "carried_components";
    private static final int SIGHT_TICKS = 20 * 60;
    private static final int PULL_COOLDOWN_TICKS = 20 * 30;
    private static final int SUPPRESS_TICKS = 20 * 15;
    private static final int SUPPRESS_COOLDOWN_TICKS = 20 * 45;
    private static final int UNSLOT_COOLDOWN_TICKS = 20 * 60;
    private static final int PULL_TICKS = 20 * 3;
    private static final double SIGHT_RADIUS = 64;
    private static final double PULL_RADIUS = 32;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1, 0.72F, 0.2F), 0.85F);
    private static final String CUSTODY_CHANGED = "message.rotp_twoh.corpse.custody_changed";
    private static final String UNAVAILABLE = "gui.rotp_twoh.external.unavailable";

    private CorpseInterventions() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(CorpseInterventions::onPlayerTick);
    }

    public record Quote(Code code, long cost, String selected) {
        public Quote(Code code, long cost) { this(code, cost, ""); }
    }

    public static boolean supported(ResourceLocation id) {
        var custody = CorpseCustody.get();
        return custody != null && (isSelfWrite(id) || isNpcWrite(id) && custody.npc != null);
    }

    public static boolean visible(ResourceLocation id, @Nullable LivingEntity target, boolean self) {
        return supported(id) && (self ? isSelfWrite(id) && target instanceof ServerPlayer
                : isNpcWrite(id) && target != null && npcTarget(target));
    }

    private static boolean isSelfWrite(ResourceLocation id) {
        return SIGHT.equals(id) || PULL.equals(id) || REARRANGE.equals(id);
    }

    private static boolean isNpcWrite(ResourceLocation id) {
        return HANDOVER.equals(id) || SUPPRESS.equals(id) || UNSLOT.equals(id);
    }

    private static boolean npcTarget(LivingEntity target) {
        return !(target instanceof Player) && !(target instanceof StandEntity) && !BossLikeEntities.is(target);
    }

    /** The parts a write takes of a writer who holds {@code held}; null for one that is measured against its target. */
    public static @Nullable Requirement requirement(ResourceLocation id, Set<ResourceLocation> held) {
        if (HANDOVER.equals(id) || PULL.equals(id)) return new Requirement(CorpsePower.RIGHT_EYE, 6, false);
        if (REARRANGE.equals(id)) return new Requirement(null, 0, true);
        return UNSLOT.equals(id) ? new Requirement(held.contains(CorpsePower.LEFT_EYE) ? CorpsePower.LEFT_EYE : SPINE, 3, false)
                : null;
    }

    private static boolean carries(Set<ResourceLocation> held, ResourceLocation id) {
        var needed = requirement(id, held);
        return needed != null && held.size() >= needed.minimumParts() && held.contains(needed.part());
    }

    private static LivingEntity ledgerTarget(ServerPlayer writer, LivingEntity target, ResourceLocation id) {
        return HANDOVER.equals(id) && target.isDeadOrDying() ? writer : target;
    }

    public static Quote quote(ServerPlayer writer, LivingEntity target, ResourceLocation id, String option) {
        if (!writer.isAlive() || target.level() != writer.level() || target.isRemoved()
                || (isSelfWrite(id) ? target != writer : !npcTarget(target))
                || !target.isAlive() && !HANDOVER.equals(id)) {
            return new Quote(Code.WRONG_TARGET, 0);
        }
        var custody = CorpseCustody.get();
        if (custody == null || !supported(id)) {
            return new Quote(Code.DISABLED, 0);
        }
        var definition = OverwriteDefinitions.current().operation(id);
        if (definition == null || !definition.enabled() || definition.handler() != Handler.CORPSE_INTERVENTION) {
            return new Quote(Code.DISABLED, 0);
        }
        if (!definition.acceptsParameters(definition.defaultMagnitude(), option, "")) {
            return new Quote(Code.WRONG_TARGET, 0);
        }
        var level = writer.serverLevel();
        if (cooldownTicks(id) > 0 && writer.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getLong(cooldownKey(id)) > OverwriteStates.gameTime(level)) {
            return new Quote(Code.ALREADY_EXISTS, 0);
        }
        String selected = definition.resolvedOption(option);
        // The target comes first: the writer's parts are no reason where there is nothing to take.
        if (isNpcWrite(id)) {
            if (custody.npc == null) return new Quote(Code.DISABLED, 0);
            if (CorpseMiracles.repels(target)) return new Quote(Code.PROTECTED, 0);
            Code status = custody.npc.preview(writer, target, id);
            if (status != Code.OK) return new Quote(status, 0);
            var parts = custody.heldParts(writer, custody.registry(level));
            if (SUPPRESS.equals(id) ? parts.size() <= custody.countParts(target) : !carries(parts, id)) {
                return new Quote(Code.CORPSE_PART_REQUIRED, 0);
            }
            if (!SUPPRESS.equals(id)) {
                selected = custody.npc.part(writer, target, id);
                if (selected.isEmpty()) return new Quote(Code.TARGET_LOST, 0);
            }
        } else if (PULL.equals(id)) {
            var registry = custody.registry(level);
            if (nearbyDrops(writer, custody, registry, PULL_RADIUS).isEmpty()) {
                return new Quote(Code.TARGET_LOST, 0);
            }
            if (!carries(custody.heldParts(writer, registry), id)) {
                return new Quote(Code.CORPSE_PART_REQUIRED, 0);
            }
        } else if (REARRANGE.equals(id)) {
            ResourceLocation part = ResourceLocation.tryParse(selected);
            if (part == null || !CorpsePower.PART_IDS.contains(part)) {
                return new Quote(Code.WRONG_TARGET, 0);
            }
            if (!custody.enforced(level)) return new Quote(Code.DISABLED, 0);
            var registry = custody.registry(level);
            if (!custody.heldParts(writer, registry).containsAll(CorpsePower.PART_IDS)) {
                return new Quote(Code.CORPSE_ALL_NINE_REQUIRED, 0);
            }
            Item item = BuiltInRegistries.ITEM.get(part);
            if (custody.bodyEntry(registry, writer, item) != null && writer.getInventory().getFreeSlot() < 0) {
                return new Quote(Code.LIMIT_REACHED, 0);
            }
            if (pickSlot(writer, custody, registry, item) == null) {
                return new Quote(Code.NO_PERMISSION, 0);
            }
        }
        if (!OverwriteStates.canWrite(writer, ledgerTarget(writer, target, id), id, Handler.CORPSE_INTERVENTION, selected)) {
            return new Quote(Code.LIMIT_REACHED, 0);
        }
        return new Quote(Code.OK, Math.round(definition.baseCost()), selected);
    }

    public static boolean apply(ServerPlayer writer, LivingEntity target, ResourceLocation id, String option, long paid) {
        Quote check = quote(writer, target, id, option);
        if (check.code() != Code.OK || check.cost() != paid) {
            return false;
        }
        var custody = CorpseCustody.get();
        if (custody == null) return false;
        long duration = SIGHT.equals(id) ? SIGHT_TICKS : SUPPRESS.equals(id) ? SUPPRESS_TICKS : 0;
        boolean applied = OverwriteStates.writeCorpse(writer, ledgerTarget(writer, target, id), id, check.selected(),
                paid, duration, record -> {
            if (isNpcWrite(id)) {
                var npc = custody.npc;
                if (npc == null) return null;
                if (HANDOVER.equals(id)) return npc.transfer(writer, target);
                if (UNSLOT.equals(id)) return npc.unslot(writer, target);
                return npc.suppress(writer, target, record.id(), record.expiresGameTime());
            }
            if (SIGHT.equals(id)) return new CompoundTag();
            var registry = custody.registry(writer.serverLevel());
            if (PULL.equals(id)) return startPull(writer, custody, registry, record.id());
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(check.selected()));
            Rearrangement planned = pickSlot(writer, custody, registry, item);
            return planned == null ? null : movePart(writer, custody, registry, item, planned);
        });
        int cooldown = cooldownTicks(id);
        if (applied && cooldown > 0) {
            var persisted = writer.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            persisted.putLong(cooldownKey(id), OverwriteStates.gameTime(writer.serverLevel()) + cooldown);
            writer.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        }
        return applied;
    }

    /** @param asker the author who takes it back, and is told why when it cannot be done; null when nobody asked */
    static boolean revert(@Nullable ServerPlayer asker, LivingEntity target, StateRecord record) {
        if (!target.getUUID().equals(record.target()) || asker != null && !asker.getUUID().equals(record.author())) {
            return refused(asker, UNAVAILABLE);
        }
        if (movesPart(record.operation()) && ofOlderVersion(record.option())) return true;
        if (isNpcWrite(record.operation())) {
            var custody = CorpseCustody.get();
            if (custody == null || custody.npc == null || record.corpseData() == null) return refused(asker, UNAVAILABLE);
            // A defeated holder's receipt lives on the writer. A live handover needs the writer's explicit undo.
            var actor = target instanceof ServerPlayer owner && owner.getUUID().equals(record.author()) ? owner : asker;
            if (HANDOVER.equals(record.operation()) && actor == null) return false;
            return custody.npc.restore(actor, target, record.corpseData())
                    || refused(asker, changedHands(custody, target, record) ? CUSTODY_CHANGED : UNAVAILABLE);
        }
        if (!(target instanceof ServerPlayer writer) || !writer.getUUID().equals(record.author())) {
            return refused(asker, UNAVAILABLE);
        }
        if (SIGHT.equals(record.operation())) return true;
        var custody = CorpseCustody.get();
        if (custody == null || record.corpseData() == null || !writer.isAlive()) return refused(asker, UNAVAILABLE);
        if (PULL.equals(record.operation())) return revertPull(asker, writer, custody, record);
        if (!REARRANGE.equals(record.operation()) || !custody.enforced(writer.serverLevel())) return refused(asker, UNAVAILABLE);
        var data = Rearrangement.load(record.corpseData());
        var part = ResourceLocation.tryParse(record.option());
        if (data == null || part == null) return refused(asker, UNAVAILABLE);
        var registry = custody.registry(writer.serverLevel());
        Item item = BuiltInRegistries.ITEM.get(part);
        DataComponentPatch components = DataComponentPatch.CODEC.parse(
                writer.registryAccess().createSerializationContext(NbtOps.INSTANCE),
                record.corpseData().getCompound(CARRIED_COMPONENTS)).result().orElse(DataComponentPatch.EMPTY);
        if (movePart(writer, custody, registry, item, data, components) != null) return true;
        return refused(asker, has(custody, registry, item, data.token(), writer.getUUID()) ? UNAVAILABLE : CUSTODY_CHANGED);
    }

    private static boolean refused(@Nullable ServerPlayer asker, String reason) {
        if (asker != null) asker.displayClientMessage(Component.translatable(reason), true);
        return false;
    }

    /** Whether the option of such a write is the part that it moved. */
    private static boolean movesPart(ResourceLocation id) {
        return REARRANGE.equals(id) || HANDOVER.equals(id) || UNSLOT.equals(id);
    }

    // Legs and eyes were pairs once. Such a part is gone, so there is nothing to give back.
    private static boolean ofOlderVersion(String option) {
        var part = ResourceLocation.tryParse(option);
        return part != null && !CorpsePower.PART_IDS.contains(part);
    }

    /** Whether the part is not with the one any more whom this write on a creature gave it to. */
    private static boolean changedHands(CorpseCustody custody, LivingEntity target, StateRecord record) {
        var receipt = record.corpseData();
        var part = ResourceLocation.tryParse(record.option());
        if (!movesPart(record.operation()) || part == null || !receipt.hasUUID("token") || !receipt.hasUUID("npc")) return false;
        return !has(custody, custody.registry((ServerLevel) target.level()), BuiltInRegistries.ITEM.get(part),
                receipt.getUUID("token"), receipt.getUUID(receipt.hasUUID("writer") ? "writer" : "npc"));
    }

    /** Whether this very part is still with the holder, in the body or carried. */
    private static boolean has(CorpseCustody custody, Object registry, Item part, UUID token, UUID holder) {
        return custody.entries(registry, part).stream()
                .anyMatch(entry -> token.equals(entry.token()) && holder.equals(entry.holder()));
    }

    static void forget(ServerPlayer writer, StateRecord record) {
        if (!PULL.equals(record.operation()) || record.corpseData() == null) return;
        Pull pull = Pull.load(record.corpseData());
        if (pull == null) return;
        ServerLevel level = writer.server.getLevel(ResourceKey.create(Registries.DIMENSION, pull.dimension()));
        if (level == null) return;
        for (Drop snapshot : pull.drops()) {
            if (level.getEntity(snapshot.entity()) instanceof ItemEntity drop && controlled(drop, record.id())) {
                drop.getPersistentData().remove(PULL_OWNER);
            }
        }
    }

    private static int cooldownTicks(ResourceLocation id) {
        if (PULL.equals(id)) return PULL_COOLDOWN_TICKS;
        if (SUPPRESS.equals(id)) return SUPPRESS_COOLDOWN_TICKS;
        return UNSLOT.equals(id) ? UNSLOT_COOLDOWN_TICKS : 0;
    }

    private static String cooldownKey(ResourceLocation id) {
        return PULL.equals(id) ? PULL_COOLDOWN : id + "_until";
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer writer) tick(writer);
    }

    static void tick(ServerPlayer writer) {
        if (!writer.isAlive() || !TheWorldOverHeavenAddon.isTwoh(writer) || !LivingOverwriteHandlers.enforcing()) return;
        var custody = CorpseCustody.get();
        if (custody == null) return;
        ServerLevel level = writer.serverLevel();
        long now = OverwriteStates.gameTime(level);
        for (StateRecord state : OverwriteStates.records(writer)) {
            if (state.handler() != Handler.CORPSE_INTERVENTION || !writer.getUUID().equals(state.author())) continue;
            if (SIGHT.equals(state.operation()) && now < state.expiresGameTime() && writer.tickCount % 10 == 0) {
                revealNearby(writer, custody);
            } else if (PULL.equals(state.operation()) && now - state.createdGameTime() < PULL_TICKS) {
                tickPull(writer, custody, state);
            }
        }
    }

    private static void revealNearby(ServerPlayer writer, CorpseCustody custody) {
        ServerLevel level = writer.serverLevel();
        var registry = custody.registry(level);
        for (ItemEntity drop : nearbyDrops(writer, custody, registry, SIGHT_RADIUS)) {
            show(writer, drop.position().add(0, 0.22, 0));
        }
        for (ResourceLocation id : CorpsePower.PART_IDS) {
            Item item = BuiltInRegistries.ITEM.get(id);
            for (CorpseCustody.Entry entry : custody.entries(registry, item)) {
                BlockPos at = entry.position();
                if (entry.isStack() && entry.stored() && at != null && level.dimension().equals(entry.dimension())
                        && at.distToCenterSqr(writer.position()) <= SIGHT_RADIUS * SIGHT_RADIUS
                        && level.hasChunkAt(at) && storedAt(level, at, item, entry)) {
                    show(writer, Vec3.atCenterOf(at).add(0, 0.65, 0));
                }
            }
        }
    }

    private static boolean storedAt(ServerLevel level, BlockPos at, Item item, CorpseCustody.Entry entry) {
        if (!(level.getBlockEntity(at) instanceof Container container)
                || container instanceof RandomizableContainer loot && loot.getLootTable() != null) return false;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(item) && stack.getCount() == 1 && entry.token().equals(CorpseCustody.stackToken(stack))
                    && entry.version() == CorpseCustody.stackVersion(stack)) return true;
        }
        return false;
    }

    private static void show(ServerPlayer writer, Vec3 at) {
        writer.serverLevel().sendParticles(writer, GOLD, true, at.x, at.y, at.z, 4, 0.12, 0.18, 0.12, 0);
    }

    private static List<ItemEntity> nearbyDrops(ServerPlayer writer, CorpseCustody custody, Object registry, double range) {
        return writer.serverLevel().getEntitiesOfClass(ItemEntity.class, writer.getBoundingBox().inflate(range),
                drop -> drop.distanceToSqr(writer) <= range * range && looseDrop(custody, registry, drop));
    }

    private static boolean looseDrop(CorpseCustody custody, Object registry, ItemEntity drop) {
        if (!drop.isAlive()) return false;
        var entry = custody.stackEntry(registry, drop.getItem());
        return entry != null && entry.isDrop(drop.getUUID(), drop.level().dimension());
    }

    private static @Nullable CompoundTag startPull(ServerPlayer writer, CorpseCustody custody, Object registry, UUID owner) {
        var drops = nearbyDrops(writer, custody, registry, PULL_RADIUS);
        if (drops.isEmpty()) return null;
        var snapshots = drops.stream().map(Drop::capture).toList();
        var data = new Pull(writer.serverLevel().dimension().location(), snapshots).save();
        for (ItemEntity drop : drops) drop.getPersistentData().putUUID(PULL_OWNER, owner);
        return data;
    }

    private static void tickPull(ServerPlayer writer, CorpseCustody custody, StateRecord state) {
        Pull pull = Pull.load(state.corpseData());
        ServerLevel level = writer.serverLevel();
        if (pull == null || !level.dimension().location().equals(pull.dimension())) return;
        var registry = custody.registry(level);
        for (Drop snapshot : pull.drops()) {
            ItemEntity drop = snapshot.resolve(level, custody, registry, state.id());
            if (drop == null || drop.distanceToSqr(writer) > PULL_RADIUS * PULL_RADIUS) continue;
            Vec3 toward = writer.position().add(0, 0.35, 0).subtract(drop.position());
            double distance = toward.length();
            if (distance > 0.25) {
                drop.setDeltaMovement(toward.scale(Math.min(0.85, distance * 0.5) / distance));
                drop.hasImpulse = true;
            }
        }
    }

    private static boolean revertPull(@Nullable ServerPlayer asker, ServerPlayer writer, CorpseCustody custody, StateRecord state) {
        Pull pull = Pull.load(state.corpseData());
        if (pull == null) return refused(asker, UNAVAILABLE);
        ServerLevel level = writer.server.getLevel(ResourceKey.create(Registries.DIMENSION, pull.dimension()));
        if (level == null) return refused(asker, UNAVAILABLE);
        var registry = custody.registry(level);
        var restores = new LinkedHashMap<Drop, ItemEntity>();
        boolean missing = false;
        for (Drop snapshot : pull.drops()) {
            ItemEntity drop = snapshot.resolve(level, custody, registry, state.id());
            if (drop == null) {
                if (level.getEntity(snapshot.entity()) == null && snapshot.stillTracked(level, custody, registry)) {
                    return refused(asker, UNAVAILABLE);
                }
                missing = true;
                continue;
            }
            if (!snapshot.safe(level, drop)) return refused(asker, UNAVAILABLE);
            restores.put(snapshot, drop);
        }
        if (missing) refused(asker, CUSTODY_CHANGED);
        restores.forEach((snapshot, drop) -> {
            drop.setPos(snapshot.position());
            drop.setDeltaMovement(snapshot.velocity());
            drop.hasImpulse = true;
            drop.getPersistentData().remove(PULL_OWNER);
        });
        return !restores.isEmpty();
    }

    private static boolean controlled(ItemEntity drop, UUID record) {
        var data = drop.getPersistentData();
        return data.hasUUID(PULL_OWNER) && record.equals(data.getUUID(PULL_OWNER));
    }

    private static @Nullable Rearrangement pickSlot(ServerPlayer writer, CorpseCustody custody, Object registry, Item part) {
        var inventory = writer.getInventory();
        var body = custody.bodyEntry(registry, writer, part);
        if (body != null) {
            int free = inventory.getFreeSlot();
            return free < 0 || body.sealed() ? null : new Rearrangement(body.token(), body.version(), free, true);
        }
        for (int slot = 0; slot < inventory.items.size(); slot++) {
            var stack = inventory.getItem(slot);
            if (!stack.is(part) || CorpseCustody.isSealed(stack)) continue;
            var entry = custody.stackEntry(registry, stack);
            if (entry != null && !entry.sealed() && entry.isCarriedBy(writer)) {
                return new Rearrangement(entry.token(), entry.version(), slot, false);
            }
        }
        return null;
    }

    private static @Nullable CompoundTag movePart(ServerPlayer writer, CorpseCustody custody, Object registry, Item part,
            Rearrangement move) {
        return movePart(writer, custody, registry, part, move, DataComponentPatch.EMPTY);
    }

    private static @Nullable CompoundTag movePart(ServerPlayer writer, CorpseCustody custody, Object registry, Item part,
            Rearrangement move, DataComponentPatch components) {
        var inventory = writer.getInventory();
        if (move.slot() < 0 || move.slot() >= inventory.items.size()) return null;
        int nextVersion;
        CompoundTag previousComponents = new CompoundTag();
        if (move.absorbed()) {
            var body = custody.bodyEntry(registry, writer, part);
            if (!move.matches(body) || !inventory.getItem(move.slot()).isEmpty()) return null;
            var extracted = custody.extract(writer, part);
            if (extracted.isEmpty()) return null;
            inventory.setItem(move.slot(), extracted);
            if (!move.token().equals(CorpseCustody.stackToken(extracted))) {
                throw new IllegalStateException("D4C extracted a different Saint's Corpse part");
            }
            extracted.applyComponents(components);
            nextVersion = CorpseCustody.stackVersion(extracted);
        } else {
            var stack = inventory.getItem(move.slot());
            var carried = custody.stackEntry(registry, stack);
            if (!stack.is(part) || CorpseCustody.isSealed(stack) || carried == null || !move.matches(carried)
                    || !carried.isCarriedBy(writer)
                    || CorpseCustody.isAbsorbed(writer, BuiltInRegistries.ITEM.getKey(part))) return null;
            var payload = DataComponentPatch.CODEC.encodeStart(writer.registryAccess().createSerializationContext(NbtOps.INSTANCE),
                    CorpseCustody.carriedComponents(stack)).result().orElse(null);
            if (!(payload instanceof CompoundTag tag) || !custody.absorb(writer, stack)) return null;
            previousComponents = tag;
            inventory.setItem(move.slot(), ItemStack.EMPTY);
            var absorbed = custody.bodyEntry(registry, writer, part);
            if (absorbed == null || !move.token().equals(absorbed.token())) {
                throw new IllegalStateException("D4C absorbed a different Saint's Corpse part");
            }
            nextVersion = absorbed.version();
        }
        inventory.setChanged();
        var data = new Rearrangement(move.token(), nextVersion, move.slot(), !move.absorbed()).save();
        if (!previousComponents.isEmpty()) data.put(CARRIED_COMPONENTS, previousComponents);
        return data;
    }

    private record Rearrangement(UUID token, int version, int slot, boolean absorbed) {
        private static final Codec<Rearrangement> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("token").forGetter(Rearrangement::token),
                Codec.INT.fieldOf("version").forGetter(Rearrangement::version),
                Codec.INT.fieldOf("slot").forGetter(Rearrangement::slot),
                Codec.BOOL.fieldOf("absorbed").forGetter(Rearrangement::absorbed)
        ).apply(instance, Rearrangement::new));

        private boolean matches(@Nullable CorpseCustody.Entry entry) {
            return entry != null && !entry.sealed() && token.equals(entry.token()) && version == entry.version();
        }

        private CompoundTag save() {
            return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).getOrThrow();
        }

        private static @Nullable Rearrangement load(CompoundTag tag) {
            return CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
        }
    }

    private record Pull(ResourceLocation dimension, List<Drop> drops) {
        private static final Codec<Pull> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("dimension").forGetter(Pull::dimension),
                Drop.CODEC.listOf().fieldOf("drops").forGetter(Pull::drops)
        ).apply(instance, Pull::new));

        private CompoundTag save() {
            return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).getOrThrow();
        }

        private static @Nullable Pull load(@Nullable CompoundTag tag) {
            return tag == null ? null : CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
        }
    }

    private record Drop(UUID entity, ResourceLocation part, UUID token, int version, Vec3 position, Vec3 velocity) {
        private static final Codec<Drop> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("entity").forGetter(Drop::entity),
                ResourceLocation.CODEC.fieldOf("part").forGetter(Drop::part),
                UUIDUtil.CODEC.fieldOf("token").forGetter(Drop::token),
                Codec.INT.fieldOf("version").forGetter(Drop::version),
                Vec3.CODEC.fieldOf("position").forGetter(Drop::position),
                Vec3.CODEC.fieldOf("velocity").forGetter(Drop::velocity)
        ).apply(instance, Drop::new));

        private static Drop capture(ItemEntity drop) {
            return new Drop(drop.getUUID(), BuiltInRegistries.ITEM.getKey(drop.getItem().getItem()), CorpseCustody.stackToken(drop.getItem()),
                    CorpseCustody.stackVersion(drop.getItem()), drop.position(), drop.getDeltaMovement());
        }

        private boolean stillTracked(ServerLevel level, CorpseCustody custody, Object registry) {
            var entry = custody.stackEntry(registry, BuiltInRegistries.ITEM.get(part), token, version);
            return entry != null && entry.isDrop(entity, level.dimension());
        }

        private @Nullable ItemEntity resolve(ServerLevel level, CorpseCustody custody, Object registry, UUID record) {
            if (!(level.getEntity(entity) instanceof ItemEntity drop) || !controlled(drop, record)
                    || !token.equals(CorpseCustody.stackToken(drop.getItem()))
                    || version != CorpseCustody.stackVersion(drop.getItem())) {
                return null;
            }
            return looseDrop(custody, registry, drop) ? drop : null;
        }

        private boolean safe(ServerLevel level, ItemEntity drop) {
            var box = drop.getBoundingBox().move(position.subtract(drop.position()));
            return box.minY >= level.getMinBuildHeight() && box.maxY <= level.getMaxBuildHeight()
                    && level.getWorldBorder().isWithinBounds(box)
                    && FinishedChunks.areReadyForCollision(level, BlockPos.containing(box.minX, box.minY, box.minZ),
                            BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                    && level.noCollision(drop, box);
        }
    }
}
