package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.D4CCorpseRegistry.Verdict;

/** Owner interactions and carried maid inventories share the existing NPC custody records. */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCompanions {
    private static final String MESSAGE = "message.rotp_d4c.corpse.companion.";

    private D4CCompanions() {}

    static boolean isCompanion(LivingEntity entity) {
        return !(entity instanceof Player) && (entity instanceof OwnableEntity owned && owned.getOwnerUUID() != null
                || D4CMaidBaubles.isMaid(entity));
    }

    /** The owner's consent to vessel duty, for a companion of a type that Love Train may not use without it. */
    static boolean setVesselAllowed(ServerPlayer owner, LivingEntity pet, boolean allowed) {
        if (!owns(owner, pet) || !D4CLoveTrainManga.requiresAllow(pet)) return false;
        D4CLoveTrainManga.setAllowed(pet, allowed);
        return true;
    }

    static boolean owns(ServerPlayer player, LivingEntity pet) {
        return pet instanceof OwnableEntity owned && player.getUUID().equals(owned.getOwnerUUID())
                && pet.isAlive() && pet.level() == player.level();
    }

    // Resolve both hands before a follower's HIGH interaction can use an unrelated main-hand item.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        Player actor = event.getEntity();
        if (!actor.isShiftKeyDown() || !(event.getTarget() instanceof LivingEntity pet)
                || !(pet instanceof OwnableEntity owned) || owned.getOwnerUUID() == null) return;
        ItemStack hand = event.getItemStack();
        if (event.getHand() == InteractionHand.MAIN_HAND && !D4CSaintCorpse.isCorpse(hand)
                && D4CSaintCorpse.isCorpse(actor.getOffhandItem())) hand = actor.getOffhandItem();
        if (!D4CSaintCorpse.isCorpse(hand)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(actor.level().isClientSide()));
        if (actor instanceof ServerPlayer owner && D4CCorpseSlots.accessible(owner, pet) && !absorb(owner, pet, hand)) {
            owner.displayClientMessage(Component.translatable(MESSAGE + "unavailable"), true);
        }
    }

    static boolean absorb(ServerPlayer owner, LivingEntity pet, ItemStack stack) {
        return (stack == owner.getMainHandItem() || stack == owner.getOffhandItem()) && absorbStack(owner, pet, stack);
    }

    static boolean absorbInventory(ServerPlayer owner, LivingEntity pet, int index) {
        var inventory = owner.getInventory();
        if (index < 0 || index >= inventory.items.size() || !D4CCorpseSlots.accessible(owner, pet)) return false;
        ItemStack stack = inventory.items.get(index);
        if (stack != inventory.getItem(index) || !absorbStack(owner, pet, stack)) return false;
        inventory.setChanged();
        return true;
    }

    private static boolean absorbStack(ServerPlayer owner, LivingEntity pet, ItemStack stack) {
        if (!owns(owner, pet) || D4CLoveTrainManga.isCarrying(pet) || !D4CSaintCorpse.isCorpse(stack)
                || stack.getCount() != 1 || D4CParallelItemService.isParallel(stack)) return false;
        Item item = stack.getItem();
        boolean wrapper = D4CCorpseRegistry.isWrapper(item);
        List<Item> incoming = wrapper ? D4CCorpseRegistry.wrappedKinds(item) : List.of(item);
        var body = new LinkedHashSet<>(D4CSaintCorpse.absorbed(pet));
        if (incoming.stream().anyMatch(part -> body.contains(D4CSaintCorpse.id(part)))) return false;
        var registry = D4CCorpseRegistry.get(owner.server);
        if (!registry.mayUseStack(owner, stack)) return false;
        Tag payload = wrapper ? null : D4CNpcCustody.bodyComponents(pet, stack);
        if (!wrapper && payload == null) return false;
        boolean original = D4CCorpseRegistry.enforced(owner.server) || registry.activeStack(stack);
        if (original) {
            if (!registry.absorbStack(owner, pet, stack)) return false;
        } else if (stack.has(D4CSaintCorpse.SEALED_STAND.get())
                && (!D4CCorpseRegistry.untrackedEye(owner, stack)
                        || !D4CCorpseAwakenings.acceptSeal(owner, pet, stack))) {
            return false;
        }
        if (payload != null) D4CNpcCustody.storeComponents(pet, item, payload, original);
        else if (!original) D4CNpcCustody.storePlainChildren(pet, incoming);
        incoming.forEach(part -> body.add(D4CSaintCorpse.id(part)));
        D4CSaintCorpse.setAbsorbed(pet, body);
        ItemStack received = stack.copyWithCount(1);
        stack.shrink(1);
        D4CCorpseEvents.refreshHeld(owner);
        D4CCorpseEyes.onAbsorbed(pet, incoming);
        D4CCompanionAwakening.received(pet, List.of(received), body);
        return true;
    }

    static boolean extract(ServerPlayer owner, LivingEntity pet, Item item) {
        if (!owns(owner, pet) || D4CLoveTrainManga.isCarrying(pet)) return false;
        ItemStack stack = D4CNpcCustody.takeOut(owner, pet, item);
        if (stack.isEmpty()) return false;
        D4CCorpseSlots.giveOrDrop(owner, stack);
        D4CCorpseEvents.refreshHeld(owner);
        return true;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof LivingEntity maid)) return;
        var old = D4CMaidBaubles.legacySlots(maid);
        if (old == null) return;
        var pack = D4CMaidBaubles.storage(maid).getFirst();
        for (int i = 0; i < old.getSlots(); i++) {
            var stack = old.getStackInSlot(i);
            if (!D4CSaintCorpse.isCorpse(stack)) continue;
            var registry = D4CCorpseRegistry.get(level.getServer());
            UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
            if (registry.recalled(stack)) {
                if (!registry.settleReceipt(stack, HolderKind.NPC, maid.getUUID(), null, level, maid.blockPosition(),
                        null, 0)) continue;
            } else if ((token == null || !D4CNpcCustody.carries(maid, token, stack)) && real(maid, registry, stack)) {
                var left = ItemHandlerHelper.insertItem(pack, stack.copy(), false);
                if (!left.isEmpty() && !registry.dropOriginal(level, maid.position(), left, registry.npcStack(maid, stack))) {
                    continue;
                }
            }
            old.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity pet) || !(pet.level() instanceof ServerLevel)
                || !pet.isAlive() || pet instanceof Player) return;
        boolean scanDue = pet.tickCount % D4CCorpseEvents.SCAN_INTERVAL_TICKS == 0;
        // No event tells of what goes into a pack.
        if (scanDue && pet instanceof InventoryCarrier carrier
                && carrier.getInventory().hasAnyMatching(D4CSaintCorpse::isCorpse)) D4CCorpseEvents.ask(pet);
        if (isCompanion(pet)) {
            if (scanDue) scan(pet);
        } else if (!scanDue || !pet.hasData(D4CSaintCorpse.ABSORBED)
                && !(pet instanceof InventoryCarrier || pet instanceof AbstractChestedHorse || pet instanceof net.minecraft.world.Container)) {
            return;
        }
        D4CCorpseService.tickCompanion(pet);
    }

    // Every way into a creature's hands or onto its body ends here, at its next tick: found, given, dispensed, put there by a
    // mod, or in them when it turned or was loaded.
    @SubscribeEvent
    static void equipmentChanged(LivingEquipmentChangeEvent event) {
        LivingEntity npc = event.getEntity();
        if (npc.level() instanceof ServerLevel && !(npc instanceof Player) && npc.isAlive()
                && (D4CSaintCorpse.isCorpse(event.getFrom()) || D4CSaintCorpse.isCorpse(event.getTo()))) {
            D4CCorpseEvents.ask(npc);
            D4CCorpseService.tickCompanion(npc);
        }
    }

    static void scan(LivingEntity pet) {
        if (!(pet.level() instanceof ServerLevel level) || !isCompanion(pet)) return;
        var registry = D4CCorpseRegistry.get(level.getServer());
        List<ItemStack> carried = new ArrayList<>();
        if (D4CMaidBaubles.isMaid(pet)) {
            var seen = new HashSet<UUID>();
            for (var storage : D4CMaidBaubles.storage(pet)) {
                for (int i = 0; i < storage.getSlots(); i++) {
                    if (clearStack(pet, registry, storage.getStackInSlot(i), seen, carried)) {
                        storage.setStackInSlot(i, ItemStack.EMPTY);
                    }
                }
            }
            for (var slot : EquipmentSlot.values()) {
                if (clearStack(pet, registry, pet.getItemBySlot(slot), seen, carried)) pet.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        if (D4CCorpseRegistry.enforced(level.getServer())) {
            var body = new LinkedHashSet<>(D4CSaintCorpse.absorbed(pet));
            for (Item part : D4CSaintCorpse.parts()) {
                var id = D4CSaintCorpse.id(part);
                var entry = registry.body(part, pet.getUUID());
                if (entry != null && entry.state() == State.ABSORBED && entry.holderKind() == HolderKind.NPC) {
                    body.add(id);
                } else if (!body.contains(id)) {
                    continue;
                } else if (entry == null && D4CNpcCustody.plain(pet, part) && registry.adoptNpcBody(pet, part)) {
                    // Absorbed while uniqueness was off: it takes a free slot as an unmarked stack would.
                    D4CNpcCustody.markOriginal(pet, part);
                } else {
                    body.remove(id);
                    ItemStack plain = entry == null && D4CNpcCustody.plain(pet, part)
                            ? D4CNpcCustody.fromBody(pet, part) : ItemStack.EMPTY;
                    pet.getPersistentData().remove(D4CNpcCustody.components(part));
                    pet.getPersistentData().remove(D4CNpcCustody.components(part) + "/plain");
                    if (!plain.isEmpty()) pet.spawnAtLocation(D4CCorpseEvents.replicaOf(plain));
                }
            }
            if (!body.equals(D4CSaintCorpse.absorbed(pet))) D4CSaintCorpse.setAbsorbed(pet, body);
            registry.observeCompanion(pet);
        }
        var body = D4CSaintCorpse.absorbed(pet);
        if (pet.isAlive() && (!carried.isEmpty() || !body.isEmpty())) D4CCompanionAwakening.received(pet, carried, body);
    }

    private static boolean clearStack(LivingEntity pet, D4CCorpseRegistry registry, ItemStack stack,
            Set<UUID> seen, List<ItemStack> carried) {
        if (!D4CSaintCorpse.isCorpse(stack)) return false;
        UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
        if (registry.recalled(stack)) {
            return registry.settleReceipt(stack, HolderKind.NPC, pet.getUUID(), null, (ServerLevel) pet.level(),
                    pet.blockPosition(), null, 0);
        }
        if (token != null && seen.contains(token) || !real(pet, registry, stack)) return true;
        token = stack.get(D4CSaintCorpse.TOKEN.get());
        if (token != null) seen.add(token);
        carried.add(stack);
        return false;
    }

    static boolean real(LivingEntity pet, D4CCorpseRegistry registry, ItemStack stack) {
        if (registry.recalled(stack)) return false;
        return registry.sight(stack, HolderKind.NPC, pet.getUUID(), (ServerLevel) pet.level(), pet.blockPosition())
                != Verdict.REPLICA;
    }

    static Set<Item> activeParts(LivingEntity pet) {
        var body = D4CSaintCorpse.absorbed(pet);
        boolean maid = D4CMaidBaubles.isMaid(pet);
        boolean pack = D4CCorpseStorage.isStorageCarrier(pet);
        if (!maid && !pack && body.isEmpty()) return Set.of();
        var parts = new LinkedHashSet<Item>();
        var registry = D4CCorpseRegistry.get(pet.level().getServer());
        for (var id : body) {
            var part = D4CSaintCorpse.part(id);
            if (part == null) continue;
            var entry = registry.body(part, pet.getUUID());
            if (!D4CCorpseRegistry.enforced(pet.level().getServer())
                    || entry != null && entry.state() == State.ABSORBED && entry.holderKind() == HolderKind.NPC) {
                parts.add(part);
            }
        }
        if (maid || pack) {
            D4CNpcCustody.visitSlots(pet, (slot, stack) -> {
                if (!D4CSaintCorpse.isCorpse(stack)) return;
                boolean held = maid ? real(pet, registry, stack) : slot.startsWith("pack/")
                        && (!D4CCorpseRegistry.enforced(pet.getServer()) || registry.npcStack(pet, stack) != null);
                if (!held) return;
                if (D4CCorpseRegistry.isWrapper(stack.getItem())) parts.addAll(D4CCorpseRegistry.wrappedKinds(stack.getItem()));
                else parts.add(stack.getItem());
            });
        }
        return parts;
    }

    static @Nullable ServerPlayer deathRecipient(LivingEntity pet, @Nullable ServerPlayer claimant) {
        if (claimant != null || !(pet instanceof OwnableEntity owned) || owned.getOwnerUUID() == null
                || !(pet.level() instanceof ServerLevel level)
                || !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY)) return claimant;
        var owner = level.getServer().getPlayerList().getPlayer(owned.getOwnerUUID());
        if (owner == null && owned.getOwner() instanceof ServerPlayer local) owner = local;
        return owner != null && owner.isAlive() ? owner : null;
    }

    /** Run after Love Train returns its loan, before TLM snapshots the tombstone and revival film. */
    static void settleDeath(LivingEntity pet, @Nullable ServerPlayer claimant, D4CCorpseRegistry registry) {
        if (!isCompanion(pet) || !pet.isDeadOrDying()) return;
        var level = (ServerLevel) pet.level();
        claimant = deathRecipient(pet, claimant);
        if (D4CMaidBaubles.isMaid(pet)) {
            for (var handler : D4CMaidBaubles.storage(pet)) settleSlots(pet, handler, claimant, registry);
            for (var slot : EquipmentSlot.values()) {
                if (settleStack(pet, pet.getItemBySlot(slot), claimant, registry)) pet.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        for (var id : D4CSaintCorpse.absorbed(pet)) {
            Item part = D4CSaintCorpse.part(id);
            if (part == null) continue;
            var entry = registry.body(part, pet.getUUID());
            if (entry == null && D4CCorpseRegistry.enforced(level.getServer())) {
                // A part absorbed while uniqueness was off leaves unmarked: adopted where it lands, or a replica.
                ItemStack plain = D4CNpcCustody.plain(pet, part) ? D4CNpcCustody.fromBody(pet, part) : ItemStack.EMPTY;
                if (!plain.isEmpty() && !(claimant != null && registry.deliverClaim(plain, null, claimant)
                        || registry.dropOriginal(level, pet.position(), plain, null))) continue;
                D4CNpcCustody.removeBody(pet, part);
                continue;
            }
            if (entry != null && (entry.state() != State.ABSORBED || entry.holderKind() != HolderKind.NPC)) continue;
            ItemStack stack = D4CNpcCustody.fromBody(pet, part);
            if (!stack.isEmpty() && deliver(pet, claimant, registry, stack, entry)) D4CNpcCustody.removeBody(pet, part);
        }
    }

    private static void settleSlots(LivingEntity pet, IItemHandlerModifiable slots,
            @Nullable ServerPlayer claimant, D4CCorpseRegistry registry) {
        for (int i = 0; i < slots.getSlots(); i++) {
            if (settleStack(pet, slots.getStackInSlot(i), claimant, registry)) slots.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    private static boolean settleStack(LivingEntity pet, ItemStack stack, @Nullable ServerPlayer claimant,
            D4CCorpseRegistry registry) {
        if (!D4CSaintCorpse.isCorpse(stack)) return false;
        if (!real(pet, registry, stack)) return true;
        return deliver(pet, claimant, registry, stack.copy(), registry.npcStack(pet, stack));
    }

    private static boolean deliver(LivingEntity pet, @Nullable ServerPlayer claimant, D4CCorpseRegistry registry,
            ItemStack stack, @Nullable D4CCorpseRegistry.Entry entry) {
        if (entry == null && D4CCorpseRegistry.enforced(pet.level().getServer())) return false;
        return claimant != null && registry.deliverClaim(stack, entry, claimant)
                || registry.dropOriginal((ServerLevel) pet.level(), pet.position(), stack, entry);
    }

    /** TLM's scheduled backup has no custody of its own. Preserve all other inventory data. */
    public static CompoundTag stripBackup(CompoundTag backup) {
        for (String key : List.of("MaidBaubleInventory", "MaidInventory", "MaidHideInventory", "MaidTaskInventory")) {
            ListTag items = backup.getCompound(key).getList("Items", Tag.TAG_COMPOUND);
            for (int i = items.size() - 1; i >= 0; i--) {
                if (corpseItem(items.getCompound(i))) items.remove(i);
            }
        }
        for (String key : List.of("HandItems", "ArmorItems")) {
            ListTag equipment = backup.getList(key, Tag.TAG_COMPOUND);
            for (int i = 0; i < equipment.size(); i++) {
                if (corpseItem(equipment.getCompound(i))) equipment.set(i, new CompoundTag());
            }
        }
        backup.getCompound("neoforge:attachments").remove(D4CSaintCorpse.ABSORBED_ID.toString());
        return backup;
    }

    private static boolean corpseItem(CompoundTag stack) {
        ResourceLocation id = ResourceLocation.tryParse(stack.getString("id"));
        return id != null && D4CSaintCorpse.isCorpse(BuiltInRegistries.ITEM.get(id));
    }
}
