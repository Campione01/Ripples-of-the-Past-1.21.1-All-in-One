package rotp.addons.kingcrimson.epitaph.sandbox;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp.ItemMove;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp.ItemPlace;

/**
 * What a phantom holds, wears and keeps in its bag, or the stack it is as an item on the ground, as the room last saw it.
 * What a tick changed of that is recorded as moves from place to place, so that the same can be done for real with the
 * things that are really there.
 */
public final class ItemWatch {
    private static final EquipmentSlot[] SLOTS = EquipmentSlot.values();

    /** An item that was laid down, and what it was then. */
    record Laid(ActorKey item, ItemStack stack) {}

    private final Entity entity;
    private final ActorKey key;
    private final List<Seen> worn = new ArrayList<>();
    /** Null for one without. */
    @Nullable
    private List<Seen> bag;
    @Nullable
    private Seen lying;

    private ItemWatch(Entity entity) {
        this.entity = entity;
        this.key = ActorKey.of(entity);
        look();
    }

    /** Null for an entity that can have nothing. In the room: a look into a chest may roll its loot. */
    @Nullable
    static ItemWatch of(Entity entity) {
        return entity instanceof ItemEntity || entity instanceof LivingEntity || bagOf(entity) != null ? new ItemWatch(entity)
                : null;
    }

    /** The bag of a creature or the chest of a vehicle, null for one without. */
    @Nullable
    public static Container bagOf(Entity entity) {
        return entity instanceof ContainerEntity chest ? chest
                : entity instanceof InventoryCarrier carrier ? carrier.getInventory() : null;
    }

    /**
     * Records what changed hands in the tick of this phantom. Before what has gone is taken out of the room: it may have
     * left its things to somebody.
     */
    static void note(SandboxRoom room, SandboxRoom.Phantom actor, List<SandboxRoom.Phantom> all) {
        Changes changes = new Changes();
        for (SandboxRoom.Phantom other : all) {
            if (!other.ended && other.items != null && other.items.lying != null) {
                other.items.report(changes);
            }
        }
        if (actor.items != null && actor.items.lying == null && !actor.ended && !actor.dying) {
            actor.items.report(changes);
        }
        for (Laid laid : actor.laid) {
            changes.come.add(new Part(new ItemPlace.Laid(laid.item), laid.stack, laid.stack.getCount(), true));
        }
        actor.laid.clear();
        if (changes.gone.isEmpty() && changes.come.isEmpty()) {
            return;
        }
        List<ItemMove> moves = new ArrayList<>();
        changes.match(moves);
        for (SandboxRoom.Phantom other : all) {
            // Out of somebody else's hand or bag, or into it: a chest cart that is broken open, a weapon knocked away. All
            // that only happened to them is theirs to report.
            if (other != actor && !other.ended && !other.dying && other.items != null && other.items.lying == null
                    && changes.isOpen()) {
                Changes theirs = new Changes();
                other.items.compare(theirs);
                if (changes.meets(theirs)) {
                    other.items.look();
                    changes.gone.addAll(theirs.gone);
                    changes.come.addAll(theirs.come);
                    changes.match(moves);
                }
            }
        }
        for (Part part : changes.come) {
            if (part.isLeft()) {
                moves.add(new ItemMove(ItemPlace.Nowhere.NOWHERE, part.place, part.stack.copyWithCount(part.left)));
            }
        }
        for (Part part : changes.gone) {
            if (part.isLeft()) {
                moves.add(new ItemMove(part.place, ItemPlace.Nowhere.NOWHERE, part.stack.copyWithCount(part.left)));
            }
        }
        if (!moves.isEmpty()) {
            room.record(new RecordedOp.ItemMoves(actor.key, List.copyOf(moves)));
        }
    }

    private void report(Changes changes) {
        if (compare(changes)) {
            look();
        }
    }

    private void look() {
        worn.clear();
        if (entity instanceof LivingEntity living) {
            for (EquipmentSlot slot : SLOTS) {
                worn.add(new Seen(living.getItemBySlot(slot)));
            }
        }
        List<ItemStack> inBag = inBag();
        bag = inBag != null ? inBag.stream().map(Seen::new).toList() : null;
        lying = entity instanceof ItemEntity ? new Seen(onGround()) : null;
    }

    // True when something is not as it was seen.
    private boolean compare(Changes changes) {
        boolean changed = false;
        if (lying != null && !lying.isStill(onGround())) {
            changes.add(new ItemPlace.Lying(key), lying, onGround());
            changed = true;
        }
        for (int slot = 0; slot < worn.size(); slot++) {
            ItemStack now = ((LivingEntity) entity).getItemBySlot(SLOTS[slot]);
            if (!worn.get(slot).isStill(now)) {
                changes.add(new ItemPlace.Worn(key, SLOTS[slot]), worn.get(slot), now);
                changed = true;
            }
        }
        List<ItemStack> inBag = inBag();
        if (bag != null && inBag != null) {
            boolean still = bag.size() == inBag.size();
            for (int slot = 0; still && slot < bag.size(); slot++) {
                still = bag.get(slot).isStill(inBag.get(slot));
            }
            if (!still) {
                changes.addBag(new ItemPlace.Stored(key), bag, inBag);
                changed = true;
            }
        }
        return changed;
    }

    private ItemStack onGround() {
        return entity.isRemoved() ? ItemStack.EMPTY : ((ItemEntity) entity).getItem();
    }

    // A chest nobody has opened yet rolls its loot with the first look into it, from its own seed: as its body will.
    @Nullable
    private List<ItemStack> inBag() {
        Container container = bagOf(entity);
        if (container == null) {
            return null;
        }
        List<ItemStack> stacks = new ArrayList<>(container.getContainerSize());
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            stacks.add(container.getItem(slot));
        }
        return stacks;
    }

    /** A stack as it was seen: the object itself, and what it was then. */
    private static final class Seen {
        private ItemStack object;
        private final ItemStack was;

        private Seen(ItemStack stack) {
            object = stack;
            was = stack.copy();
        }

        // Wear, or a crossbow drawn, is no change: the real hits wear the real things.
        private boolean isStill(ItemStack now) {
            if (now == object) {
                return ItemStack.isSameItem(was, now) && was.getCount() == now.getCount();
            }
            if (!ItemStack.matches(was, now)) {
                return false;
            }
            object = now;
            return true;
        }
    }

    /** So many of one thing that left a place, or came to one. */
    private static final class Part {
        private final ItemPlace place;
        private final ItemStack stack;
        /** How many of them nobody knows the other end of. */
        private int left;
        /**
         * It has an op of its own, the spawn or the removal of an item, that says it all when nothing of it changed hands: an
         * egg that was laid, bread that was eaten off the ground.
         */
        private boolean told;

        private Part(ItemPlace place, ItemStack stack, int count, boolean told) {
            this.place = place;
            this.stack = stack;
            this.left = count;
            this.told = told;
        }

        private boolean isLeft() {
            return left > 0 && !told;
        }
    }

    /** What left its place in a tick, and what came to one. */
    private static final class Changes {
        private final List<Part> gone = new ArrayList<>();
        private final List<Part> come = new ArrayList<>();

        private void add(ItemPlace place, Seen seen, ItemStack now) {
            ItemStack was = seen.was;
            boolean same = ItemStack.isSameItemSameComponents(was, now) || now == seen.object && ItemStack.isSameItem(was, now);
            int kept = same ? Math.min(was.getCount(), now.getCount()) : 0;
            boolean onGround = place instanceof ItemPlace.Lying;
            if (was.getCount() > kept) {
                gone.add(new Part(place, was, was.getCount() - kept, onGround && now.isEmpty()));
            }
            if (now.getCount() > kept) {
                come.add(new Part(place, now.copy(), now.getCount() - kept, onGround));
            }
        }

        // What only changed its slot in the bag has not gone anywhere.
        private void addBag(ItemPlace place, List<Seen> before, List<ItemStack> now) {
            Changes inside = new Changes();
            for (Seen seen : before) {
                inside.gone.add(new Part(place, seen.was, seen.was.getCount(), false));
            }
            for (ItemStack stack : now) {
                inside.come.add(new Part(place, stack.copy(), stack.getCount(), false));
            }
            inside.match(new ArrayList<>());
            inside.gone.stream().filter(Part::isLeft).forEach(gone::add);
            inside.come.stream().filter(Part::isLeft).forEach(come::add);
        }

        // The very same thing first, then one that was worn down or marked on its way.
        private void match(List<ItemMove> moves) {
            for (boolean alike : new boolean[] {true, false}) {
                for (Part to : come) {
                    for (Part from : gone) {
                        int count = Math.min(from.left, to.left);
                        if (count > 0 && (alike ? ItemStack.isSameItemSameComponents(from.stack, to.stack)
                                : ItemStack.isSameItem(from.stack, to.stack))) {
                            from.left -= count;
                            to.left -= count;
                            if (!from.place.equals(to.place)) {
                                from.told = false;
                                to.told = false;
                                moves.add(new ItemMove(from.place, to.place, to.stack.copyWithCount(count)));
                            }
                        }
                    }
                }
            }
        }

        private boolean isOpen() {
            return gone.stream().anyMatch(part -> part.left > 0) || come.stream().anyMatch(part -> part.left > 0);
        }

        /** Whether something here may be the other end of something there. */
        private boolean meets(Changes others) {
            return meet(gone, others.come) || meet(others.gone, come);
        }

        private static boolean meet(List<Part> from, List<Part> to) {
            return from.stream().anyMatch(one -> one.left > 0
                    && to.stream().anyMatch(other -> other.left > 0 && ItemStack.isSameItem(one.stack, other.stack)));
        }
    }
}
