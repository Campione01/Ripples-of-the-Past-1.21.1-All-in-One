package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.d4c.D4CCorpseRegistry.Entry;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.world.InMemoryEntities;

/** Server-side NPC custody. The caller stores the returned receipt in its own undo ledger. */
public final class D4CNpcCustody {
    private static final String TRANSFER = "corpse_erosion_handover";
    private static final String SUPPRESS = "corpse_passive_suppression";
    private static final String UNSLOT = "corpse_force_unslot";
    private static final String SILENCE = "rotp_d4c:passive_suppression";
    private static final String SILENCE_GENERATION = "rotp_d4c:passive_suppression_generation";
    private static final String BODY = "body";
    // King Crimson's stand-ins for one that erases time: a creature's bears this mark (KingCrimsonCreatureErase), a player's is
    // of this type.
    private static final String ERASE_FAKE_BODY = "rotp_kingcrimson:erase_fake_body";
    private static final ResourceLocation ERASE_DECOY = ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "time_erase_decoy");

    private D4CNpcCustody() {}

    /** Whether this body is only the image of another that stays in the world: what it holds are copies, the originals are there. */
    static boolean isOnlyACopy(Entity body) {
        return body.getPersistentData().getBoolean(ERASE_FAKE_BODY)
                || ERASE_DECOY.equals(BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()));
    }

    private record Slot(String key, ItemStack stack, Consumer<ItemStack> put, int index) {
        Slot(String key, ItemStack stack, Consumer<ItemStack> put) { this(key, stack, put, -1); }
    }

    private static List<Slot> slots(LivingEntity npc) {
        return slots(npc, false);
    }

    /** No loot unpacking or writable handles escape a custody query. */
    static void visitSlots(LivingEntity npc, BiConsumer<String, ItemStack> visitor) {
        for (Slot slot : slots(npc, true)) visitor.accept(slot.key, slot.stack);
    }

    private static List<Slot> slots(LivingEntity npc, boolean readOnly) {
        List<Slot> slots = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            slots.add(new Slot(slot.getName(), npc.getItemBySlot(slot), stack -> npc.setItemSlot(slot, stack)));
        }
        var storage = D4CMaidBaubles.storage(npc);
        for (int group = 0; group < storage.size(); group++) {
            var handler = storage.get(group);
            for (int i = 0; i < handler.getSlots(); i++) {
                int index = i;
                slots.add(new Slot("storage/" + group + "/" + index, handler.getStackInSlot(index),
                        stack -> handler.setStackInSlot(index, stack), index));
            }
        }
        if (!storage.isEmpty()) return slots;
        Container pack = npc instanceof InventoryCarrier carrier ? carrier.getInventory()
                : npc instanceof AbstractChestedHorse horse && horse.hasChest() ? horse.getInventory()
                : npc instanceof Container container ? container : null;
        if (pack != null && !(readOnly && pack instanceof RandomizableContainer loot && loot.getLootTable() != null)) {
            for (int i = npc instanceof AbstractChestedHorse ? 1 : 0; i < pack.getContainerSize(); i++) {
                int index = i;
                slots.add(new Slot("pack/" + index, pack.getItem(index), stack -> {
                    pack.setItem(index, stack);
                    pack.setChanged();
                }));
            }
        }
        return slots;
    }

    static boolean hasCarriedItem(LivingEntity npc, Item item) {
        if (npc instanceof Player || !D4CSaintCorpse.isCorpse(item)) return false;
        for (Slot slot : slots(npc, true)) {
            if (slot.stack.is(item) && (!(npc.level() instanceof ServerLevel level)
                    || D4CCompanions.real(npc, D4CCorpseRegistry.get(level.getServer()), slot.stack))) return true;
        }
        return false;
    }

    static @Nullable String takeForLoveTrain(LivingEntity npc, Predicate<ItemStack> take) {
        for (Slot slot : slots(npc, true)) {
            if (slot.stack.is(D4CAddon.COMPLETE_SAINT_CORPSE.get()) && take.test(slot.stack)) {
                slot.put.accept(ItemStack.EMPTY);
                return slot.key;
            }
        }
        return null;
    }

    static boolean returnToPack(LivingEntity npc, String key, ItemStack stack) {
        for (Slot slot : slots(npc, true)) {
            if (slot.key.equals(key) && slot.stack.isEmpty()) {
                slot.put.accept(stack);
                return true;
            }
        }
        return false;
    }

    static void reconcileSpring(LivingEntity npc, D4CCorpseRegistry registry) {
        for (Item item : List.of(D4CAddon.SAINT_CORPSE_EARS.get(), D4CAddon.SAINT_CORPSE_RIGHT_ARM.get())) {
            if ((npc.getPersistentData().contains(components(item)) || D4CCorpseRegistry.enforced(npc.getServer())
                    && D4CSaintCorpse.hasAbsorbed(npc, item)) && registry.body(item, npc.getUUID()) == null) {
                removeBody(npc, item);
            }
        }
        // A pack animal's chest is a storage of its own. Its scan alone can place a recalled wrapper's children there.
        boolean storage = D4CCorpseStorage.isStorageCarrier(npc);
        for (Slot slot : slots(npc)) {
            if (storage && slot.key.startsWith("pack/")) continue;
            if (registry.recalled(slot.stack) && registry.settleReceipt(slot.stack, HolderKind.NPC, npc.getUUID(), null,
                    (ServerLevel) npc.level(), npc.blockPosition(), null, 0)) slot.put.accept(ItemStack.EMPTY);
        }
    }

    /**
     * Books the originals an ordinary creature wears, holds or has in its pack to it, by the same judgement as a player's:
     * a copy becomes a replica. Not for Stands, whose hands are their user's, nor for maids and storage packs, which have
     * scans of their own. A body that is only a copy, one that plays out a prediction and one a rewind is putting back book
     * nothing: the original in the real hand would be a replica from then on, and go with the copy.
     *
     * @return false while the old place of one of them cannot be asked; it stays as it is, ask again later
     */
    static boolean bookCarried(LivingEntity npc) {
        if (!(npc.level() instanceof ServerLevel level) || npc instanceof Player || npc instanceof StandEntity
                || !D4CCorpseRegistry.enforced(level.getServer()) || D4CMaidBaubles.isMaid(npc)
                || isOnlyACopy(npc) || EntitySimulations.isSimulated(npc) || WorldHistory.isApplying(level.getServer())) return true;
        boolean storage = D4CCorpseStorage.isStorageCarrier(npc);
        boolean booked = true;
        for (Slot slot : slots(npc, true)) {
            ItemStack stack = slot.stack;
            if (!D4CSaintCorpse.isCorpse(stack) || storage && slot.key.startsWith("pack/")) continue;
            var registry = D4CCorpseRegistry.get(level.getServer());
            UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
            if (registry.recalled(stack)) {
                if (registry.settleReceipt(stack, HolderKind.NPC, npc.getUUID(), null, level, npc.blockPosition(), null, 0)) {
                    slot.put.accept(ItemStack.EMPTY);
                }
            } else if (registry.placeIsSilent(stack, level.getServer())) {
                booked = false;
            } else if (token != null && carries(npc, token, stack) || !D4CCompanions.real(npc, registry, stack)) {
                slot.put.accept(D4CCorpseEvents.replicaOf(stack));
            }
        }
        return booked;
    }

    static boolean carriesReceipt(LivingEntity holder, UUID token, ItemStack except) {
        return slots(holder, true).stream().anyMatch(slot -> slot.stack != except
                && token.equals(slot.stack.get(D4CSaintCorpse.TOKEN.get())));
    }

    private static @Nullable Slot freeSlot(List<Slot> slots) {
        return slots.stream().filter(slot -> slot.stack.isEmpty() && carriesIn(slot, slots)).findFirst().orElse(null);
    }

    // The pack of a creature that has one, else its two hands.
    private static boolean carriesIn(Slot slot, List<Slot> slots) {
        return slots.stream().anyMatch(other -> other.key.startsWith("pack/")) ? slot.key.startsWith("pack/")
                : slot.key.equals(EquipmentSlot.MAINHAND.getName()) || slot.key.equals(EquipmentSlot.OFFHAND.getName());
    }

    /**
     * Lets one part this creature has taken in or carries fall straight down where the caller says.
     *
     * @return false when nothing has changed
     */
    static boolean dropPart(LivingEntity npc, Item part, Vec3 at) {
        var level = (ServerLevel) npc.level();
        var registry = D4CCorpseRegistry.get(level.getServer());
        if (D4CSaintCorpse.hasAbsorbed(npc, part)) {
            Entry entry = registry.body(part, npc.getUUID());
            if (entry == null ? !D4CCorpseRegistry.enforced(level.getServer())
                    : entry.state == State.ABSORBED && entry.holderKind == HolderKind.NPC) {
                ItemStack stack = fromBody(npc, part);
                if (!stack.isEmpty() && registry.dropStraight(level, at, stack, entry)) {
                    removeBody(npc, part);
                    return true;
                }
            }
        }
        return slots(npc, true).stream().filter(slot -> D4CCorpseRegistry.holds(slot.stack, part))
                .sorted(Comparator.comparing(slot -> D4CCorpseRegistry.isWrapper(slot.stack.getItem())))
                .anyMatch(slot -> registry.dropPartOf(npc, slot.stack, part, at, () -> slot.put.accept(ItemStack.EMPTY)));
    }

    /**
     * A place with this creature for every part that comes loose when a wrapper it carries is opened: a free slot, the
     * wrapper's own among them, else its body, a boss's too. Changes nothing by itself.
     *
     * @param wrapper the stack in the creature's slot
     * @param kinds   the parts that stay with it
     * @param entries their originals; one that is missing is a part without any (uniqueness off)
     * @return puts each part into its place, once the wrapper has left its slot; null when one of them has none
     */
    static @Nullable Runnable placesFor(LivingEntity npc, ItemStack wrapper, List<Item> kinds, Map<Item, Entry> entries,
            D4CCorpseRegistry registry) {
        List<Slot> free = freeSlots(npc, wrapper, kinds);
        Map<Item, Tag> payloads = new LinkedHashMap<>();
        for (Item kind : kinds) {
            Tag payload = bodyPayload(registry, npc, entries.get(kind), new ItemStack(kind));
            if (payload != null) payloads.put(kind, payload);
        }
        List<Runnable> places = new ArrayList<>();
        // Those the body cannot take in choose first.
        for (Item kind : kinds.stream().sorted(Comparator.comparing(payloads::containsKey)).toList()) {
            Entry entry = entries.get(kind);
            if (!free.isEmpty()) places.add(intoSlot(registry, npc, entry, kind, free.removeFirst()));
            else if (payloads.containsKey(kind)) places.add(intoBody(registry, npc, entry, kind, payloads.get(kind)));
            else return null;
        }
        return () -> places.forEach(Runnable::run);
    }

    // A maid's bag refuses what it may not hold, and says so for each slot.
    private static List<Slot> freeSlots(LivingEntity npc, ItemStack wrapper, List<Item> kinds) {
        List<Slot> slots = slots(npc, true);
        var bag = D4CMaidBaubles.storage(npc).stream().findFirst().orElse(null);
        List<Slot> free = new ArrayList<>();
        for (Slot slot : slots) {
            if (slot.stack == wrapper || slot.stack.isEmpty() && (bag == null ? carriesIn(slot, slots)
                    : slot.key.startsWith("storage/0/") && kinds.stream()
                            .allMatch(kind -> bag.isItemValid(slot.index, new ItemStack(kind))))) free.add(slot);
        }
        return free;
    }

    private static Runnable intoSlot(D4CCorpseRegistry registry, LivingEntity npc, @Nullable Entry entry, Item kind,
            Slot slot) {
        return () -> {
            ItemStack stack = new ItemStack(kind);
            if (entry != null) registry.moveOriginal(entry, npc, stack);
            slot.put.accept(stack);
        };
    }

    private static Runnable intoBody(D4CCorpseRegistry registry, LivingEntity npc, @Nullable Entry entry, Item kind,
            Tag payload) {
        return () -> {
            takeIn(registry, npc, entry, kind, payload);
            D4CCorpseEyes.onAbsorbed(npc, List.of(kind));
            keep(npc);
        };
    }

    static boolean carries(LivingEntity holder, UUID token, ItemStack except) {
        return slots(holder, true).stream().anyMatch(slot -> slot.stack != except
                && token.equals(slot.stack.get(D4CSaintCorpse.TOKEN.get()))
                && D4CCorpseRegistry.get(holder.level().getServer()).activeStack(slot.stack));
    }

    private record Part(Item item, Entry entry, @Nullable Slot source) {}

    private static List<Part> held(LivingEntity npc, List<Slot> slots, D4CCorpseRegistry registry) {
        List<Part> parts = new ArrayList<>();
        for (Slot slot : slots) {
            if (!D4CSaintCorpse.isCorpse(slot.stack)) continue;
            Entry entry = registry.npcStack(npc, slot.stack);
            if (entry != null) parts.add(new Part(slot.stack.getItem(), entry, slot));
        }
        if (D4CSaintCorpse.absorbed(npc).isEmpty()) return parts;
        for (Item part : D4CSaintCorpse.parts()) {
            if (!D4CSaintCorpse.hasAbsorbed(npc, part)) continue;
            Entry entry = registry.body(part, npc.getUUID());
            if (entry != null && entry.state == State.ABSORBED && entry.holderKind == HolderKind.NPC
                    && !entry.pending) parts.add(new Part(part, entry, null));
        }
        return parts;
    }

    private static Set<Item> distinct(List<Part> parts) {
        Set<Item> kinds = new LinkedHashSet<>();
        for (Part part : parts) {
            if (D4CCorpseRegistry.isWrapper(part.item)) kinds.addAll(D4CCorpseRegistry.wrappedKinds(part.item));
            else kinds.add(part.item);
        }
        return kinds;
    }

    /** Whether anything of the corpse is in it or on it, an original or not. */
    static boolean hasAny(LivingEntity npc) {
        return !D4CSaintCorpse.absorbed(npc).isEmpty()
                || slots(npc, true).stream().anyMatch(slot -> D4CSaintCorpse.isCorpse(slot.stack));
    }

    public static int countParts(LivingEntity npc) {
        if (npc instanceof Player || !(npc.level() instanceof ServerLevel level)) return 0;
        return activeParts(npc, level).size();
    }

    static Set<Item> passiveParts(LivingEntity npc) {
        if (!(npc.level() instanceof ServerLevel level) || suppressed(npc)) return Set.of();
        return activeParts(npc, level);
    }

    private static Set<Item> activeParts(LivingEntity npc, ServerLevel level) {
        if (D4CCompanions.isCompanion(npc)) return D4CCompanions.activeParts(npc);
        var kinds = distinct(held(npc, slots(npc, true), D4CCorpseRegistry.get(level.getServer())));
        if (!D4CCorpseRegistry.enforced(level.getServer())) kinds.addAll(D4CCompanions.activeParts(npc));
        return kinds;
    }

    static boolean hasPassive(LivingEntity npc, Item item) {
        var kinds = passiveParts(npc);
        return D4CSaintCorpse.isComplete(item) ? kinds.size() == D4CSaintCorpse.parts().size() : kinds.contains(item);
    }

    static boolean suppressed(LivingEntity npc) {
        return !(npc instanceof Player) && npc.level() instanceof ServerLevel level && npc.getPersistentData().contains(SILENCE)
                && npc.getPersistentData().getCompound(SILENCE).getLong("until") > level.getServer().overworld().getGameTime();
    }

    private static boolean protectedHolder(LivingEntity npc) {
        return npc.hasEffect(D4CAddon.LOVE_TRAIN) || npc.hasEffect(D4CAddon.LOVE_TRAIN_LIGHT_WALL)
                || D4CLoveTrainManga.isCarrying(npc);
    }

    private static boolean eligible(ServerPlayer writer, LivingEntity npc) {
        CompoundTag claim = npc.getPersistentData().getCompound(D4CSaintCorpse.CLAIM_KEY);
        if (claim.hasUUID("claimant") && claim.contains("until", Tag.TAG_LONG)
                && claim.getLong("until") >= npc.level().getGameTime()) {
            return writer.getUUID().equals(claim.getUUID("claimant"));
        }
        LivingEntity killer = npc.getKillCredit();
        return npc.isDeadOrDying() && (killer == writer || killer instanceof StandEntity stand && stand.getUser() == writer);
    }

    private record Plan(String code, @Nullable Part part, @Nullable Slot destination) {
        Plan(String refusal) { this(refusal, null, null); }
    }

    private static Plan plan(ServerPlayer writer, LivingEntity npc, String operation) {
        if (npc instanceof Player || npc instanceof StandEntity || BossLikeEntities.is(npc)
                || npc.level() != writer.level() || npc.isRemoved()
                || !writer.isAlive() || !npc.isAlive() && !TRANSFER.equals(operation)) return new Plan("WRONG_TARGET");
        if (protectedHolder(npc)) return new Plan("PROTECTED");
        var slots = slots(npc);
        var parts = held(npc, slots, D4CCorpseRegistry.get(writer.server));
        if (parts.isEmpty()) return new Plan("TARGET_LOST");
        if (distinct(parts).size() == D4CSaintCorpse.parts().size()) return new Plan("PROTECTED");
        return switch (operation) {
            case SUPPRESS -> new Plan(suppressed(npc) ? "ALREADY_EXISTS" : "OK");
            case UNSLOT -> {
                Part body = parts.stream().filter(part -> part.source == null).findFirst().orElse(null);
                if (body == null) yield new Plan("TARGET_LOST");
                Slot free = freeSlot(slots);
                yield free == null ? new Plan("LIMIT_REACHED") : new Plan("OK", body, free);
            }
            case TRANSFER -> {
                if (!eligible(writer, npc)) yield new Plan("NO_PERMISSION");
                int free = writer.getInventory().getFreeSlot();
                if (free < 0) yield new Plan("LIMIT_REACHED");
                yield new Plan("OK", parts.getFirst(), new Slot("writer", ItemStack.EMPTY,
                        stack -> writer.getInventory().setItem(free, stack), free));
            }
            default -> new Plan("WRONG_TARGET");
        };
    }

    public static String preview(ServerPlayer writer, LivingEntity npc, String operation) {
        return plan(writer, npc, operation).code;
    }

    public static String part(ServerPlayer writer, LivingEntity npc, String operation) {
        Part part = plan(writer, npc, operation).part;
        return part == null ? "" : D4CSaintCorpse.id(part.item).toString();
    }

    public static @Nullable CompoundTag suppressPassives(ServerPlayer writer, LivingEntity npc, UUID record, long expiresAt) {
        if (!preview(writer, npc, SUPPRESS).equals("OK")) return null;
        CompoundTag receipt = new CompoundTag();
        receipt.putUUID("npc", npc.getUUID());
        receipt.putUUID("record", record);
        receipt.putLong("until", expiresAt);
        npc.getPersistentData().putLong(SILENCE_GENERATION, suppressionGeneration(npc) + 1);
        npc.getPersistentData().put(SILENCE, receipt.copy());
        D4CCorpseService.refreshCompanion(npc, Set.of());
        return receipt;
    }

    static long suppressionGeneration(LivingEntity npc) {
        return npc.getPersistentData().getLong(SILENCE_GENERATION);
    }

    static CompoundTag suppression(LivingEntity npc) {
        return npc.getPersistentData().getCompound(SILENCE).copy();
    }

    /** Called only for the host's still-live dependency. A later suppression wins even if it has already ended. */
    static boolean resumeSuppression(LivingEntity npc, CompoundTag original, long generation) {
        if (!original.hasUUID("npc") || !npc.getUUID().equals(original.getUUID("npc"))
                || !original.hasUUID("record") || original.getLong("until") <= npc.getServer().overworld().getGameTime()
                || suppressionGeneration(npc) != generation || npc.getPersistentData().contains(SILENCE)) return false;
        npc.getPersistentData().put(SILENCE, original.copy());
        D4CCorpseService.refreshCompanion(npc, Set.of());
        return true;
    }

    public static @Nullable CompoundTag transfer(ServerPlayer writer, LivingEntity npc) {
        return move(writer, npc, TRANSFER);
    }

    public static @Nullable CompoundTag unslot(ServerPlayer writer, LivingEntity npc) {
        return move(writer, npc, UNSLOT);
    }

    private static @Nullable CompoundTag move(ServerPlayer writer, LivingEntity npc, String operation) {
        Plan plan = plan(writer, npc, operation);
        if (plan.part == null || plan.destination == null) return null;
        Part part = plan.part;
        boolean transfer = TRANSFER.equals(operation);
        ItemStack stack = part.source == null ? fromBody(npc, part.item) : part.source.stack;
        if (stack.isEmpty()) return null;
        if (part.source == null) removeBody(npc, part.item);
        else part.source.put.accept(ItemStack.EMPTY);
        D4CCorpseRegistry.get(writer.server).moveOriginal(part.entry, transfer ? writer : npc, stack);
        plan.destination.put.accept(stack);
        if (transfer) D4CCorpseEvents.refreshHeld(writer);

        CompoundTag receipt = new CompoundTag();
        receipt.putUUID("npc", npc.getUUID());
        receipt.putUUID("token", part.entry.token);
        receipt.putInt("version", part.entry.version);
        receipt.putString("source", part.source == null ? BODY : part.source.key);
        receipt.putString("destination", plan.destination.key);
        if (transfer) {
            receipt.putUUID("writer", writer.getUUID());
            receipt.putInt("index", plan.destination.index);
        }
        if (npc.isDeadOrDying()) {
            receipt.putString("dimension", npc.level().dimension().location().toString());
            receipt.putLong("death", npc.blockPosition().asLong());
        }
        return receipt;
    }

    // Keep non-custody components with the absorbed body. Only the registry owns token and version.
    static String components(Item part) {
        return "rotp_d4c:body_components/" + D4CSaintCorpse.id(part).getPath();
    }

    public static boolean absorb(LivingEntity npc, ItemStack stack) {
        if (npc instanceof Player || npc instanceof StandEntity || D4CCompanions.isCompanion(npc)
                || !(npc.level() instanceof ServerLevel level) || !npc.isAlive()
                || !D4CSaintCorpse.isCorpse(stack) || stack.getCount() != 1 || D4CParallelItemService.isParallel(stack)
                || stack.has(D4CSaintCorpse.SEALED_STAND.get())
                || BossLikeEntities.is(npc) || protectedHolder(npc)) return false;
        var registry = D4CCorpseRegistry.get(level.getServer());
        var slot = slots(npc).stream().filter(candidate -> candidate.stack == stack).findFirst().orElse(null);
        if (slot == null || registry.recalled(stack)) return false;
        boolean plain = !D4CCorpseRegistry.enforced(level.getServer()) && !stack.has(D4CSaintCorpse.TOKEN.get())
                && !stack.has(D4CSaintCorpse.VERSION.get());
        if (D4CCorpseRegistry.isWrapper(stack.getItem())) {
            var parts = D4CCorpseRegistry.wrappedKinds(stack.getItem());
            if (parts.stream().anyMatch(part -> D4CSaintCorpse.hasAbsorbed(npc, part))
                    || !plain && !registry.absorbNpcWrapper(npc, stack)) return false;
            slot.put.accept(ItemStack.EMPTY);
            if (plain) storePlainChildren(npc, parts);
            var body = new LinkedHashSet<>(D4CSaintCorpse.absorbed(npc));
            parts.forEach(part -> body.add(D4CSaintCorpse.id(part)));
            D4CSaintCorpse.setAbsorbed(npc, body);
            D4CCorpseEyes.onAbsorbed(npc, parts);
            keep(npc);
            return true;
        }
        var entry = plain ? null : registry.npcStack(npc, stack);
        // As for a wrapper: a right eye taken in alone also cures the body's infection.
        Item part = stack.getItem();
        if (!(plain || entry != null) || !intoBody(registry, npc, entry, slot)) return false;
        D4CCorpseEyes.onAbsorbed(npc, List.of(part));
        keep(npc);
        return true;
    }

    // An ordinary despawn would take the absorbed body with it.
    private static void keep(LivingEntity npc) {
        if (npc instanceof Mob mob) mob.setPersistenceRequired();
    }

    private static boolean intoBody(D4CCorpseRegistry registry, LivingEntity npc, @Nullable Entry entry, Slot slot) {
        Item item = slot.stack.getItem();
        var payload = bodyPayload(registry, npc, entry, slot.stack);
        if (payload == null) return false;
        slot.put.accept(ItemStack.EMPTY);
        takeIn(registry, npc, entry, item, payload);
        return true;
    }

    /** What the body would keep of this part's own components, or null when it cannot take the part in. */
    private static @Nullable Tag bodyPayload(D4CCorpseRegistry registry, LivingEntity npc, @Nullable Entry entry,
            ItemStack stack) {
        Item item = stack.getItem();
        return npc instanceof StandEntity || registry.body(item, npc.getUUID()) != null
                || D4CSaintCorpse.hasAbsorbed(npc, item) || !D4CSaintCorpse.isPart(item) || entry != null && entry.sealed
                        ? null : bodyComponents(npc, stack);
    }

    private static void takeIn(D4CCorpseRegistry registry, LivingEntity npc, @Nullable Entry entry, Item item, Tag payload) {
        if (entry != null) registry.moveOriginal(entry, npc, null);
        storeComponents(npc, item, payload, entry != null);
        var body = new LinkedHashSet<>(D4CSaintCorpse.absorbed(npc));
        body.add(D4CSaintCorpse.id(item));
        D4CSaintCorpse.setAbsorbed(npc, body);
    }

    static @Nullable Tag bodyComponents(LivingEntity npc, ItemStack stack) {
        var patch = stack.getComponentsPatch().forget(type -> type == D4CSaintCorpse.TOKEN.get()
                || type == D4CSaintCorpse.VERSION.get() || type == D4CSaintCorpse.SEALED_STAND.get());
        return DataComponentPatch.CODEC.encodeStart(npc.registryAccess().createSerializationContext(NbtOps.INSTANCE),
                patch).result().orElse(null);
    }

    // Spring recalls invalidate only originals. An ordinary item's custom name carries no custody.
    static void storeComponents(LivingEntity npc, Item item, Tag payload, boolean original) {
        npc.getPersistentData().put(components(item) + (original ? "" : "/plain"), payload);
    }

    // The wrapper's children of a plain absorption need the same marker as a single plain part.
    static void storePlainChildren(LivingEntity npc, List<Item> parts) {
        for (Item part : parts) {
            Tag payload = bodyComponents(npc, new ItemStack(part));
            if (payload != null) storeComponents(npc, part, payload, false);
        }
    }

    /** Absorbed while uniqueness was off: no registry entry was ever made for this body part. */
    static boolean plain(LivingEntity npc, Item item) {
        return npc.getPersistentData().contains(components(item) + "/plain");
    }

    // Once adopted the part is an original. A later retired entry must not be adopted again.
    static void markOriginal(LivingEntity npc, Item item) {
        Tag payload = npc.getPersistentData().get(components(item) + "/plain");
        if (payload == null) return;
        npc.getPersistentData().remove(components(item) + "/plain");
        npc.getPersistentData().put(components(item), payload);
    }

    static ItemStack fromBody(LivingEntity npc, Item item) {
        var stack = new ItemStack(item);
        var payload = npc.getPersistentData().get(components(item));
        if (payload == null) payload = npc.getPersistentData().get(components(item) + "/plain");
        if (payload != null) {
            var patch = DataComponentPatch.CODEC.parse(npc.registryAccess().createSerializationContext(NbtOps.INSTANCE),
                    payload).result().orElse(null);
            if (patch == null) return ItemStack.EMPTY;
            stack.applyComponents(patch);
        }
        return stack;
    }

    static boolean canDraw(LivingEntity npc, Item item, @Nullable Entry entry) {
        if (entry == null) {
            // A saved original without its registry entry may have been recalled by the spring.
            return !D4CCorpseRegistry.enforced(npc.getServer()) && !npc.getPersistentData().contains(components(item));
        }
        return entry.state == State.ABSORBED && entry.holderKind == HolderKind.NPC && !entry.pending;
    }

    static ItemStack takeOut(ServerPlayer receiver, LivingEntity npc, Item item) {
        if (!D4CSaintCorpse.isPart(item) || !D4CSaintCorpse.hasAbsorbed(npc, item)) return ItemStack.EMPTY;
        var registry = D4CCorpseRegistry.get(receiver.server);
        Entry entry = registry.body(item, npc.getUUID());
        if (!canDraw(npc, item, entry)) return ItemStack.EMPTY;
        ItemStack stack = fromBody(npc, item);
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (entry != null) {
            if (!registry.restoreSeal(entry, stack, receiver.serverLevel())) return ItemStack.EMPTY;
            registry.moveOriginal(entry, receiver, stack);
        }
        removeBody(npc, item);
        return stack;
    }

    static void removeBody(LivingEntity npc, Item item) {
        var body = new LinkedHashSet<>(D4CSaintCorpse.absorbed(npc));
        body.remove(D4CSaintCorpse.id(item));
        D4CSaintCorpse.setAbsorbed(npc, body);
        clearComponents(npc, item);
    }

    static void clearComponents(LivingEntity npc, Item item) {
        npc.getPersistentData().remove(components(item));
        npc.getPersistentData().remove(components(item) + "/plain");
    }

    public static boolean restore(@Nullable ServerPlayer writer, LivingEntity target, CompoundTag receipt) {
        boolean defeated = receipt.contains("death");
        if (!(target.level() instanceof ServerLevel level) || !receipt.hasUUID("npc")) return false;
        if (defeated) {
            if (target != writer || !receipt.hasUUID("writer")) return false;
        } else if (target instanceof Player || target instanceof StandEntity || BossLikeEntities.is(target)
                || !target.getUUID().equals(receipt.getUUID("npc"))) return false;
        if (receipt.hasUUID("record")) {
            if (!receipt.equals(target.getPersistentData().getCompound(SILENCE))) return false;
            target.getPersistentData().remove(SILENCE);
            D4CCorpseService.tickCompanion(target);
            return true;
        }
        if (!receipt.hasUUID("token") || !target.isAlive() || !defeated && protectedHolder(target)) return false;
        var registry = D4CCorpseRegistry.get(level.getServer());
        String destination = receipt.getString("destination");
        String source = receipt.getString("source");
        List<Slot> slots = defeated ? List.of() : slots(target);
        boolean transfer = receipt.hasUUID("writer");
        Slot current;
        if (transfer) {
            if (writer == null || !writer.isAlive() || !writer.getUUID().equals(receipt.getUUID("writer"))) return false;
            var inventory = writer.getInventory();
            int index = receipt.getInt("index");
            if (index < 0 || index >= inventory.items.size() || !destination.equals("writer")) return false;
            current = new Slot(destination, inventory.getItem(index), stack -> inventory.setItem(index, stack));
        } else {
            current = slots.stream().filter(slot -> slot.key.equals(destination)).findFirst().orElse(null);
        }
        if (current == null || !registry.activeStack(current.stack)) return false;
        Entry entry = registry.instance(current.stack.getItem(), receipt.getUUID("token"));
        if (entry == null || entry.pending || entry.version != receipt.getInt("version")
                || !entry.token.equals(current.stack.get(D4CSaintCorpse.TOKEN.get()))
                || entry.holderKind != (transfer ? HolderKind.PLAYER : HolderKind.NPC)
                || !(transfer ? writer : target).getUUID().equals(entry.holder)) return false;
        if (defeated) {
            var dimension = ResourceLocation.tryParse(receipt.getString("dimension"));
            if (dimension == null) return false;
            ServerLevel at = level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            var pos = BlockPos.of(receipt.getLong("death"));
            if (at == null || !at.hasChunkAt(pos)
                    || !registry.dropOriginal(at, Vec3.atCenterOf(pos), current.stack.copy(), entry)) return false;
            current.put.accept(ItemStack.EMPTY);
        } else if (BODY.equals(source)) {
            if (!intoBody(registry, target, entry, current)) return false;
        } else {
            Slot original = slots.stream().filter(slot -> slot.key.equals(source)).findFirst().orElse(null);
            if (original == null || !original.stack.isEmpty()) return false;
            current.put.accept(ItemStack.EMPTY);
            registry.moveOriginal(entry, target, current.stack);
            original.put.accept(current.stack);
        }
        if (transfer) D4CCorpseEvents.refreshHeld(writer);
        return true;
    }

    /** Settle body and dislodged slots before normal equipment drops or a second death callback. */
    static void settleDeath(LivingEntity npc, @Nullable ServerPlayer claimant, D4CCorpseRegistry registry) {
        if (npc instanceof Player || !npc.isDeadOrDying()) return;
        settle(npc, claimant, registry);
    }

    /**
     * What a creature has taken in goes over to the body it turns into, and so does the note of its last rescue. Called on
     * the server before the old body leaves, which lays down what it still has then. A second call finds nothing to move.
     */
    public static void turnedInto(LivingEntity from, LivingEntity into) {
        if (from instanceof Player || into instanceof Player || into instanceof StandEntity
                || !(from.level() instanceof ServerLevel level)) return;
        D4CWholeCorpse.carrySavedAt(from, into);
        if (!D4CSaintCorpse.absorbed(from).isEmpty()
                || StandSlots.powers(from).stream().anyMatch(power -> power.getPowerType() == D4CAddon.D4C.get())) {
            D4CInfiniteSpin.follow(from, into);
        }
        if (D4CSaintCorpse.absorbed(from).isEmpty()) return;
        var registry = D4CCorpseRegistry.existing(level.getServer());
        boolean enforced = D4CCorpseRegistry.enforced(level.getServer());
        var left = new LinkedHashSet<>(D4CSaintCorpse.absorbed(from));
        var body = new LinkedHashSet<>(D4CSaintCorpse.absorbed(into));
        boolean moved = false;
        for (Item part : D4CSaintCorpse.parts()) {
            ResourceLocation id = D4CSaintCorpse.id(part);
            if (!left.contains(id) || registry != null && registry.body(part, into.getUUID()) != null) continue;
            Entry entry = registry == null ? null : registry.body(part, from.getUUID());
            // With uniqueness on, one without an original falls and is judged where it lands.
            if (entry == null ? enforced
                    : entry.state != State.ABSORBED || entry.holderKind != HolderKind.NPC || entry.pending) continue;
            if (entry != null) registry.moveOriginal(entry, into, null);
            for (String key : List.of(components(part), components(part) + "/plain")) {
                Tag own = from.getPersistentData().get(key);
                if (own != null) into.getPersistentData().put(key, own);
            }
            clearComponents(from, part);
            left.remove(id);
            body.add(id);
            moved = true;
        }
        if (moved) {
            D4CSaintCorpse.setAbsorbed(from, left);
            D4CSaintCorpse.setAbsorbed(into, body);
            keep(into);
        }
        // On the event NeoForge copies the list of parts, those that stay behind too. The registry knows whose they are.
        if (enforced && registry != null) registry.restoreNpcBody(into);
    }

    /**
     * A holder that goes without dying leaves its originals where it stood, as a death does: discarded (despawn, peaceful),
     * or killed like an armour stand, which drops nothing by /kill or by the blow of a creative player.
     */
    public static void removing(Entity entity, Entity.RemovalReason reason) {
        // A frame that breaks lets a shulker box fall whole after this, with what is in it.
        if (reason.shouldDestroy() && (entity instanceof ItemFrame frame && D4CSaintCorpse.isCorpse(frame.getItem())
                || entity instanceof Display)) layShown(entity);
        if (!reason.shouldDestroy() || !(entity instanceof LivingEntity npc) || npc instanceof Player
                || npc.isDeadOrDying() || !(npc.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !D4CCorpseRegistry.enforced(level.getServer())) return;
        if (HistoryRuntime.guardingJoins) {
            layAfterRewind(npc, level);
            return;
        }
        if (D4CCompanions.isCompanion(npc) || isOnlyACopy(npc)) return;
        var registry = D4CCorpseRegistry.existing(level.getServer());
        if (registry == null) return;
        settle(npc, null, registry);
        for (Slot slot : slots(npc)) {
            if (registry.recalled(slot.stack)) {
                if (registry.settleReceipt(slot.stack, HolderKind.NPC, npc.getUUID(), null, level, npc.blockPosition(),
                        null, 0)) slot.put.accept(ItemStack.EMPTY);
            } else {
                // Not settled: one that waits for its old place, and those in a box or a bundle, which nobody has booked.
                D4CCorpseEvents.layDown(level, npc.position(), slot.stack, slot.put);
            }
        }
    }

    /**
     * Lays down the originals an item frame or an item display shows, where vanilla would drop them.
     *
     * @return false when it shows none, or a rewind is at work, which lays down what things hold itself
     */
    public static boolean layShown(Entity holder) {
        if (!(holder.level() instanceof ServerLevel level) || !level.getServer().isSameThread() || !holder.isAddedToLevel()
                || HistoryRuntime.guardingJoins) return false;
        var slot = holder.getSlot(0);
        return D4CCorpseEvents.layDown(level, holder.position(), slot.get(), slot::set);
    }

    // History lays down the contents of the slots itself. Only after the exchange do we know who is gone.
    static void layAfterRewind(LivingEntity npc, ServerLevel level) {
        if (!D4CSaintCorpse.absorbed(npc).isEmpty()) {
            Vec3 at = npc.position();
            WorldHistory.runAtSafePoint(level.getServer(), () -> layBody(npc, level, at));
        }
    }

    private static void layBody(LivingEntity npc, ServerLevel level, Vec3 at) {
        if (InMemoryEntities.find(level.getServer(), npc.getUUID()) != null) return;
        var registry = D4CCorpseRegistry.get(level.getServer());
        List<ItemStack> stacks = new ArrayList<>();
        for (Part part : held(npc, List.of(), registry)) {
            ItemStack original = registry.drawnOut(part.item, level, npc.getUUID(), null, BlockPos.containing(at));
            original.applyComponents(fromBody(npc, part.item).getComponentsPatch());
            stacks.add(original);
            removeBody(npc, part.item);
        }
        WorldCopies.lay(level, at, stacks);
    }

    private static void settle(LivingEntity npc, @Nullable ServerPlayer claimant, D4CCorpseRegistry registry) {
        boolean enforced = D4CCorpseRegistry.enforced(npc.getServer());
        if (!D4CCompanions.isCompanion(npc)) {
            for (var id : D4CSaintCorpse.absorbed(npc)) {
                Item item = D4CSaintCorpse.part(id);
                // With uniqueness on, only a part absorbed while it was off leaves unmarked: adopted where it lands, or a replica.
                if (item == null || registry.body(item, npc.getUUID()) != null || enforced && !plain(npc, item)) continue;
                ItemStack stack = fromBody(npc, item);
                if (!stack.isEmpty() && (claimant != null && registry.deliverClaim(stack, null, claimant)
                        || registry.dropOriginal((ServerLevel) npc.level(), npc.position(), stack, null))) removeBody(npc, item);
            }
        }
        for (Part part : held(npc, slots(npc), registry)) {
            // One it holds may still be booked elsewhere: just put there, or waiting. At a death a pack's falls with the pack.
            if ((part.source == null || part.entry.holderKind == HolderKind.CONTAINER && npc.isDeadOrDying())
                    && (part.entry.holderKind != HolderKind.NPC || !npc.getUUID().equals(part.entry.holder))) continue;
            ItemStack stack = part.source == null ? fromBody(npc, part.item) : part.source.stack.copy();
            if (stack.isEmpty()) continue;
            if (claimant != null && registry.deliverClaim(stack, part.entry, claimant)
                    || registry.dropOriginal((ServerLevel) npc.level(), npc.position(), stack, part.entry)) {
                if (part.source == null) removeBody(npc, part.item);
                else part.source.put.accept(ItemStack.EMPTY);
            }
        }
    }
}
