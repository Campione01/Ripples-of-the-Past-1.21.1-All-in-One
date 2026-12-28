package rotp.addons.kingcrimson.epitaph.replay;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp.ItemMove;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp.ItemPlace;
import rotp.addons.kingcrimson.epitaph.sandbox.ItemWatch;

/**
 * Does for real what changed hands in a foreseen tick: picked up, put on, laid down, used up. What moves is what is really
 * there, as it is now, and all of it or nothing: first everything is found and given its place, then it is written. What
 * somebody has taken since the press is not there to be moved, and an item proof against Stands is moved by nobody.
 */
final class ItemMover {
    /** The items whose removal, and those whose spawn, is a matter of the moves of a tick, carried out or not. */
    record Claims(Set<ActorKey> takenUp, Set<ActorKey> laidDown) {
        static Claims of(List<RecordedOp> ops) {
            Claims claims = new Claims(new HashSet<>(), new HashSet<>());
            for (RecordedOp op : ops) {
                if (op instanceof RecordedOp.ItemMoves moves) {
                    for (ItemMove move : moves.moves()) {
                        if (move.from() instanceof ItemPlace.Lying lying) {
                            claims.takenUp.add(lying.item());
                        }
                        if (move.to() instanceof ItemPlace.Laid laid) {
                            claims.laidDown.add(laid.item());
                        }
                    }
                }
            }
            return claims;
        }
    }

    /** So many of an item on the ground taken up by somebody, into a hand or an armour place, or (null) into their bag. */
    private record Pickup(LivingEntity by, ItemEntity item, int count, @Nullable EquipmentSlot slot) {}

    private final EpitaphSession session;
    private final List<RecordedOp> ops;
    /** What each hand, armour place and item on the ground will hold. */
    private final Map<ItemPlace, ItemStack> places = new LinkedHashMap<>();
    /** What the places of each bag will hold, and what is to be put into it then. */
    private final Map<ActorKey, List<ItemStack>> bags = new LinkedHashMap<>();
    private final Map<ActorKey, List<ItemStack>> stowed = new LinkedHashMap<>();
    private final List<Pickup> pickups = new ArrayList<>();

    private ItemMover(EpitaphSession session, List<RecordedOp> ops) {
        this.session = session;
        this.ops = ops;
    }

    /** False when it could not be done as foreseen, and nothing was. */
    static boolean carryOut(EpitaphSession session, int tick, List<RecordedOp> ops, RecordedOp.ItemMoves op) {
        ItemMover mover = new ItemMover(session, ops);
        if (!mover.plan(op.moves()) || !mover.layDown(tick)) {
            return false;
        }
        mover.write();
        return true;
    }

    // First everything leaves its place, then it comes to the next: a thing may take the place of another that goes.
    private boolean plan(List<ItemMove> moves) {
        List<ItemStack> stacks = new ArrayList<>();
        for (ItemMove move : moves) {
            ItemStack stack = EpitaphProtectedItems.protects(move.stack()) ? ItemStack.EMPTY : take(move.from(), move.stack());
            if (stack.isEmpty()) {
                return false;
            }
            stacks.add(stack);
        }
        for (int index = 0; index < moves.size(); index++) {
            ItemMove move = moves.get(index);
            ItemStack stack = stacks.get(index);
            if (!put(move.to(), stack)) {
                return false;
            }
            if (move.from() instanceof ItemPlace.Lying lying) {
                notePickup(lying, move.to(), stack.getCount());
            }
        }
        return true;
    }

    private void notePickup(ItemPlace.Lying lying, ItemPlace to, int count) {
        if (session.bodyOf(lying.item()) instanceof ItemEntity item && session.bodyOf(to.who()) instanceof LivingEntity by) {
            pickups.add(new Pickup(by, item, count, to instanceof ItemPlace.Worn worn ? worn.slot() : null));
        }
    }

    // Empty when it is not there. Of what lies on the ground less will do: somebody may have taken a part.
    private ItemStack take(ItemPlace from, ItemStack wanted) {
        return switch (from) {
            case ItemPlace.Nowhere nowhere -> wanted.copy();
            case ItemPlace.Stored stored -> takeOut(bag(stored.who()), wanted);
            case ItemPlace.Worn worn -> part(held(worn), wanted, wanted.getCount());
            case ItemPlace.Lying lying -> part(held(lying), wanted, 1);
            case ItemPlace.Laid laid -> ItemStack.EMPTY;
        };
    }

    private static ItemStack part(@Nullable ItemStack there, ItemStack wanted, int atLeast) {
        return there != null && ItemStack.isSameItem(there, wanted) && there.getCount() >= atLeast
                ? there.split(wanted.getCount()) : ItemStack.EMPTY;
    }

    // The very same thing, or if there is none, one of its kind.
    private static ItemStack takeOut(@Nullable List<ItemStack> bag, ItemStack wanted) {
        if (bag == null) {
            return ItemStack.EMPTY;
        }
        ItemStack kind = bag.stream().filter(stack -> ItemStack.isSameItemSameComponents(stack, wanted)).findFirst()
                .or(() -> bag.stream().filter(stack -> ItemStack.isSameItem(stack, wanted)
                        && !EpitaphProtectedItems.protects(stack)).findFirst()).orElse(ItemStack.EMPTY);
        ItemStack taken = kind.copyWithCount(wanted.getCount());
        int missing = wanted.getCount();
        for (ItemStack stack : bag) {
            if (missing > 0 && ItemStack.isSameItemSameComponents(stack, taken)) {
                missing -= stack.split(missing).getCount();
            }
        }
        return missing == 0 ? taken : ItemStack.EMPTY;
    }

    private boolean put(ItemPlace to, ItemStack stack) {
        if (to instanceof ItemPlace.Nowhere) {
            return true;
        }
        if (to instanceof ItemPlace.Stored stored) {
            return bag(stored.who()) != null && stowed.computeIfAbsent(stored.who(), who -> new ArrayList<>()).add(stack);
        }
        ItemStack there = held(to);
        if (there == null) {
            return false;
        }
        if (there.isEmpty()) {
            places.put(to, stack);
            return true;
        }
        if (!ItemStack.isSameItemSameComponents(there, stack) || there.getCount() + stack.getCount() > there.getMaxStackSize()) {
            return false;
        }
        there.grow(stack.getCount());
        return true;
    }

    // Null where there is no such place any more, or an item proof against Stands is in it.
    @Nullable
    private ItemStack held(ItemPlace place) {
        ItemStack held = places.get(place);
        if (held == null) {
            ItemStack now = switch (place) {
                case ItemPlace.Worn worn -> session.bodyOf(worn.who()) instanceof LivingEntity living && living.isAlive()
                        ? living.getItemBySlot(worn.slot()) : null;
                case ItemPlace.Lying lying -> session.bodyOf(lying.item()) instanceof ItemEntity item ? item.getItem() : null;
                case ItemPlace.Laid laid -> spawnOf(laid) != null ? ItemStack.EMPTY : null;
                default -> null;
            };
            if (now == null || EpitaphProtectedItems.protects(now)) {
                return null;
            }
            held = now.copy();
            places.put(place, held);
        }
        return held;
    }

    @Nullable
    private List<ItemStack> bag(ActorKey who) {
        Entity body = session.bodyOf(who);
        Container container = body != null && body.isAlive() ? ItemWatch.bagOf(body) : null;
        return container == null ? null : bags.computeIfAbsent(who, key -> {
            List<ItemStack> stacks = new ArrayList<>();
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                stacks.add(container.getItem(slot).copy());
            }
            return stacks;
        });
    }

    @Nullable
    private RecordedOp.Spawn spawnOf(ItemPlace.Laid laid) {
        for (RecordedOp op : ops) {
            if (op instanceof RecordedOp.Spawn spawn && spawn.child().equals(laid.item())) {
                return spawn;
            }
        }
        return null;
    }

    // Before anything is taken away: only this can still be refused, by whoever watches what comes into the world.
    private boolean layDown(int tick) {
        List<Entity> laidDown = new ArrayList<>();
        for (Map.Entry<ItemPlace, ItemStack> place : places.entrySet()) {
            if (place.getKey() instanceof ItemPlace.Laid laid) {
                Entity item = OpExecutor.layDown(session, tick, spawnOf(laid), place.getValue());
                if (item == null) {
                    laidDown.forEach(Entity::discard);
                    return false;
                }
                laidDown.add(item);
            }
        }
        return true;
    }

    private void write() {
        for (Pickup pickup : pickups) {
            pickup.by.onItemPickup(pickup.item);
            pickup.by.take(pickup.item, pickup.count);
        }
        places.forEach((place, stack) -> {
            if (place instanceof ItemPlace.Worn worn && session.bodyOf(worn.who()) instanceof LivingEntity living) {
                if (!ItemStack.matches(living.getItemBySlot(worn.slot()), stack)) {
                    living.setItemSlot(worn.slot(), stack);
                }
            } else if (place instanceof ItemPlace.Lying lying && session.bodyOf(lying.item()) instanceof ItemEntity item) {
                if (stack.isEmpty()) {
                    session.unbind(item);
                    item.discard();
                } else if (stack.getCount() != item.getItem().getCount()) {
                    item.setItem(stack);
                }
            }
        });
        bags.forEach(this::stow);
        for (Pickup pickup : pickups) {
            // As the game has it: what a creature took up it keeps, and drops when it dies.
            if (pickup.slot != null && pickup.by instanceof Mob mob) {
                mob.setGuaranteedDrop(pickup.slot);
                mob.setPersistenceRequired();
            }
        }
    }

    private void stow(ActorKey who, List<ItemStack> stacks) {
        Entity body = session.bodyOf(who);
        Container container = body != null ? ItemWatch.bagOf(body) : null;
        if (container == null) {
            return;
        }
        for (int slot = 0; slot < stacks.size(); slot++) {
            if (!ItemStack.matches(container.getItem(slot), stacks.get(slot))) {
                container.setItem(slot, stacks.get(slot));
            }
        }
        for (ItemStack stack : stowed.getOrDefault(who, List.of())) {
            ItemStack over = HopperBlockEntity.addItem(null, container, stack, null);
            if (!over.isEmpty()) {
                body.spawnAtLocation(over);
            }
        }
        container.setChanged();
    }
}
