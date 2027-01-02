package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nullable;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rotp.addons.d4c.D4CCorpseRegistry.Entry;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.api.D4CLoveTrainVessel.CorpseSource;

/**
 * The parts a Love Train runs with. They are taken from one holder, all of them or none, and kept on its user, a row for
 * each. When it ends every row goes back once, the way it was held. A creature's absorbed parts stay in its body.
 */
public final class D4CCorpseLoan {
    private static final String GOODS = "rotp_d4c.love_train.goods";
    /** Whose parts they are; absent for the user's own. */
    static final String LENDER = "rotp_d4c.love_train.corpse_from";
    /** Until R778: the parts of an absorbed body, without rows. */
    private static final String OLD_BODY = "rotp_d4c.phase2b.love_train_absorbed_form";
    static final List<String> KEYS = List.of(GOODS, LENDER, OLD_BODY);

    private static final String PART = "Part";
    private static final String BODY = "Body";
    private static final String ORIGINAL = "Original";
    private static final String SLOT = "Slot";
    private static final String COMPONENTS = "Components";
    private static final String SOURCE = "source:";
    private static final String BAG = "bag:";

    private static final List<CorpseSource> SOURCES = new CopyOnWriteArrayList<>();

    private D4CCorpseLoan() {}

    /** See {@link rotp.addons.d4c.api.D4CLoveTrainVessel#addCorpseSource}. */
    public static void addSource(CorpseSource source) {
        SOURCES.add(source);
    }

    /** One part as it will be taken: out of the body (no components), or a stack out of a slot. */
    private record Good(Item part, @Nullable Entry entry, String slot, @Nullable Tag components, Runnable remove) {
        CompoundTag save() {
            CompoundTag row = new CompoundTag();
            row.putString(PART, D4CSaintCorpse.id(part).toString());
            row.putBoolean(BODY, components == null);
            row.putBoolean(ORIGINAL, entry != null);
            row.putString(SLOT, slot);
            if (components != null) row.put(COMPONENTS, components);
            return row;
        }
    }

    private record Carried(String slot, ItemStack stack, Runnable remove) {}

    /** Whether this holder has every part, so that a Love Train can run with them. */
    static boolean canLend(LivingEntity holder) {
        return goods(holder) != null;
    }

    // One of each kind, or null when a kind is missing. Takes nothing.
    private static @Nullable List<Good> goods(LivingEntity holder) {
        var server = holder.getServer();
        boolean enforced = D4CCorpseRegistry.enforced(server);
        var registry = D4CCorpseRegistry.get(server);
        List<Good> goods = new ArrayList<>();
        List<Carried> carried = null;
        for (Item part : D4CSaintCorpse.parts()) {
            if (holder instanceof ServerPlayer player) {
                Entry body = enforced && D4CSaintCorpse.hasAbsorbed(player, part) ? registry.bodyToLend(player, part) : null;
                if (enforced ? body != null : D4CSaintCorpse.hasAbsorbed(player, part)) {
                    goods.add(new Good(part, body, "", null, () -> {}));
                    continue;
                }
            } else if (staysInBody(holder, part)) {
                continue;
            }
            if (carried == null) carried = carried(holder);
            Good found = null;
            for (Carried place : carried) {
                if (!place.stack.is(part)) continue;
                Entry entry = enforced ? registry.stackToLend(holder, place.stack) : null;
                Tag components = enforced && entry == null ? null : components(holder, place.stack, entry != null);
                if (components == null) continue;
                found = new Good(part, entry, place.slot, components, place.remove);
                break;
            }
            if (found == null) return null;
            goods.add(found);
        }
        return goods;
    }

    private static List<Carried> carried(LivingEntity holder) {
        List<Carried> carried = new ArrayList<>();
        if (holder instanceof Player player) {
            for (var place : D4CWholeCorpse.places(player)) {
                String slot = place.bagSlot() == D4CWholeCorpse.NO_BAG_SLOT ? "" : BAG + place.bagSlot();
                carried.add(new Carried(slot, place.stack(), place.empty()));
            }
            return carried;
        }
        D4CNpcCustody.visitSlots(holder, (slot, stack) ->
                carried.add(new Carried(slot, stack, () -> D4CNpcCustody.clearSlot(holder, slot))));
        for (int index = 0; index < SOURCES.size(); index++) {
            String slot = SOURCE + index;
            SOURCES.get(index).stacks(holder).forEach(stack -> carried.add(new Carried(slot, stack, () -> stack.shrink(1))));
        }
        return carried;
    }

    // A recalled part may already be gone from the registry while the body still lists it.
    private static boolean staysInBody(LivingEntity creature, Item part) {
        if (!D4CSaintCorpse.hasAbsorbed(creature, part)) return false;
        if (!D4CCorpseRegistry.enforced(creature.getServer())) return true;
        Entry entry = D4CCorpseRegistry.get(creature.getServer()).body(part, creature.getUUID());
        return entry != null && entry.state() == State.ABSORBED && entry.holderKind() == HolderKind.NPC
                && !entry.pendingConfirmation();
    }

    // The registry stamps an original anew when it comes back.
    private static @Nullable Tag components(LivingEntity holder, ItemStack stack, boolean original) {
        var patch = !original ? stack.getComponentsPatch() : stack.getComponentsPatch().forget(type ->
                type == D4CSaintCorpse.TOKEN.get() || type == D4CSaintCorpse.VERSION.get());
        return DataComponentPatch.CODEC.encodeStart(holder.registryAccess().createSerializationContext(NbtOps.INSTANCE), patch)
                .result().orElse(null);
    }

    /**
     * Takes every part of the holder's for this user's Love Train.
     *
     * @return false when one is missing; nothing has changed then
     */
    static boolean take(ServerPlayer user, LivingEntity holder) {
        List<Good> goods = goods(holder);
        if (goods == null) return false;
        var registry = D4CCorpseRegistry.get(user.server);
        Set<ResourceLocation> body = new LinkedHashSet<>(D4CSaintCorpse.absorbed(holder));
        ListTag rows = new ListTag();
        for (Good good : goods) {
            rows.add(good.save());
            if (good.components == null) body.remove(D4CSaintCorpse.id(good.part));
            if (good.entry != null) registry.lend(good.entry, holder);
            good.remove.run();
        }
        CompoundTag data = user.getPersistentData();
        data.put(GOODS, rows);
        if (holder == user) data.remove(LENDER);
        else data.putUUID(LENDER, holder.getUUID());
        D4CSaintCorpse.setAbsorbed(holder, body);
        return true;
    }

    /** Whether the parts that stayed in this creature's body are all there still. */
    static boolean isWholeWith(ServerPlayer user, LivingEntity vessel) {
        CompoundTag data = user.getPersistentData();
        if (vessel instanceof Player || !data.hasUUID(LENDER) || !vessel.getUUID().equals(data.getUUID(LENDER))) return true;
        Set<String> taken = new HashSet<>();
        for (Tag row : data.getList(GOODS, Tag.TAG_COMPOUND)) taken.add(((CompoundTag) row).getString(PART));
        return D4CSaintCorpse.parts().stream()
                .allMatch(part -> taken.contains(D4CSaintCorpse.id(part).toString()) || staysInBody(vessel, part));
    }

    /**
     * Gives every row back to whoever lent it: a player's into the body or its slot of the bag, else a free one, and with no
     * room it waits for some; a creature's into its slot, or where it stands when it is dead. The user has them when the
     * lender is not to be found. A second call finds nothing.
     *
     * @param lenderIsKept the lender is out of health and will not die: they get the parts back as a living one does
     */
    static void giveBack(ServerPlayer user, boolean lenderIsKept) {
        CompoundTag data = user.getPersistentData();
        UUID lender = data.hasUUID(LENDER) ? data.getUUID(LENDER) : user.getUUID();
        ListTag rows = data.getList(GOODS, Tag.TAG_COMPOUND);
        if (data.getBoolean(OLD_BODY)) rows = rowsOfOldBody(user, lender);
        KEYS.forEach(data::remove);
        if (rows.isEmpty()) return;

        LivingEntity to = lender.equals(user.getUUID()) ? user
                : D4CLoveTrainManga.findEntity(user.server, lender) instanceof LivingEntity found && !found.isRemoved() ? found : user;
        boolean dead = !(to instanceof ServerPlayer) && to.isDeadOrDying() && !lenderIsKept;
        if (dead) {
            ServerPlayer recipient = D4CCompanions.deathRecipient(to, null);
            if (recipient != null) {
                to = recipient;
                dead = false;
            }
        }
        var registry = D4CCorpseRegistry.get(user.server);
        Map<Item, Entry> intoBody = new LinkedHashMap<>();
        // First what finds its own slot of the bag free, before another part takes that slot as any free one.
        LivingEntity receiver = to;
        var inOrder = rows.stream().map(CompoundTag.class::cast)
                .sorted(Comparator.comparing(row -> ownBagSlot(receiver, lender, row) == D4CWholeCorpse.NO_BAG_SLOT)).toList();
        for (CompoundTag row : inOrder) {
            ResourceLocation id = ResourceLocation.tryParse(row.getString(PART));
            Item part = id == null ? null : D4CSaintCorpse.part(id);
            if (part == null) continue;
            Entry entry = registry.lent(part, lender);
            // The spring has called it back, or an operator has let it go: it is somewhere else already.
            if (entry == null && row.getBoolean(ORIGINAL)) continue;
            if (to instanceof ServerPlayer player) {
                if (row.getBoolean(BODY) && hasRoomInBody(player, part, entry, registry)) intoBody.put(part, entry);
                else giveStack(player, stack(user, part, row), ownBagSlot(player, lender, row), entry, registry,
                        player.isDeadOrDying() && !lenderIsKept);
            } else {
                giveToCreature(user, to, dead, stack(user, part, row), row.getString(SLOT), entry, registry);
            }
        }
        if (!intoBody.isEmpty()) {
            Set<ResourceLocation> body = new LinkedHashSet<>(D4CSaintCorpse.absorbed(to));
            for (var part : intoBody.entrySet()) {
                if (part.getValue() != null) registry.absorbEntry(part.getKey(), part.getValue(), to);
                body.add(D4CSaintCorpse.id(part.getKey()));
            }
            D4CSaintCorpse.setAbsorbed(to, body);
        }
        if (D4CMaidBaubles.isMaid(to)) D4CCompanions.scan(to);
    }

    private static boolean hasRoomInBody(ServerPlayer player, Item part, @Nullable Entry entry, D4CCorpseRegistry registry) {
        if (D4CSaintCorpse.hasAbsorbed(player, part)) return false;
        // With uniqueness off since, the rows it left say nothing about the body.
        if (!D4CCorpseRegistry.enforced(player.server)) return true;
        Entry there = registry.body(part, player.getUUID());
        return there == null || there == entry;
    }

    private static ItemStack stack(ServerPlayer user, Item part, CompoundTag row) {
        ItemStack stack = new ItemStack(part);
        if (row.contains(COMPONENTS)) {
            DataComponentPatch.CODEC.parse(user.registryAccess().createSerializationContext(NbtOps.INSTANCE),
                    row.get(COMPONENTS)).result().ifPresent(stack::applyComponents);
        }
        return stack;
    }

    /** The lender's slot the row was taken from, if it is empty now. */
    private static int ownBagSlot(LivingEntity receiver, UUID lender, CompoundTag row) {
        String slot = row.getString(SLOT);
        if (!slot.startsWith(BAG) || !(receiver instanceof Player player) || !player.getUUID().equals(lender)) {
            return D4CWholeCorpse.NO_BAG_SLOT;
        }
        int index = Integer.parseInt(slot.substring(BAG.length()));
        var bag = player.getInventory();
        return index < bag.getContainerSize() && bag.getItem(index).isEmpty() ? index : D4CWholeCorpse.NO_BAG_SLOT;
    }

    private static void giveStack(ServerPlayer player, ItemStack stack, int ownSlot, @Nullable Entry entry,
            D4CCorpseRegistry registry, boolean dead) {
        if (entry != null) registry.moveOriginal(entry, player, stack);
        int slot = ownSlot == D4CWholeCorpse.NO_BAG_SLOT ? player.getInventory().getFreeSlot() : ownSlot;
        if (dead || slot < 0) D4CCorpseEvents.keepUntilInventorySpace(player, stack);
        else player.getInventory().setItem(slot, stack);
    }

    private static void giveToCreature(ServerPlayer user, LivingEntity creature, boolean dead, ItemStack stack, String slot,
            @Nullable Entry entry, D4CCorpseRegistry registry) {
        if (entry != null) registry.moveOriginal(entry, creature, stack);
        ItemStack left = stack;
        if (!dead && slot.startsWith(SOURCE)) {
            int index = Integer.parseInt(slot.substring(SOURCE.length()));
            if (index < SOURCES.size()) left = SOURCES.get(index).insert(creature, stack);
        }
        if (left.isEmpty() || !dead && D4CNpcCustody.putBack(creature, slot, left, entry)) return;
        if (!registry.dropOriginal((ServerLevel) creature.level(), creature.position(), left, entry)) {
            giveStack(user, left, D4CWholeCorpse.NO_BAG_SLOT, entry, registry, user.isDeadOrDying());
        }
    }

    // The pair of legs of that time is gone. With uniqueness on, the registry knows which of the others were lent.
    private static ListTag rowsOfOldBody(ServerPlayer user, UUID lender) {
        var registry = D4CCorpseRegistry.get(user.server);
        boolean enforced = D4CCorpseRegistry.enforced(user.server);
        ListTag rows = new ListTag();
        for (Item part : D4CSaintCorpse.parts()) {
            Entry entry = registry.lent(part, lender);
            if (entry == null && (enforced || part == D4CAddon.SAINT_CORPSE_LEFT_LEG.get()
                    || part == D4CAddon.SAINT_CORPSE_RIGHT_LEG.get())) continue;
            rows.add(new Good(part, entry, "", null, () -> {}).save());
        }
        return rows;
    }
}
