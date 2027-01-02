package rotp.addons.mandom.state;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.api.history.BlockCopy;

/**
 * Transfer endpoints in one level. Adapted from Aevum's Boundary.Journal (MIT, see SOURCE_AND_LICENSE.md).
 * Keep only detached data here. A menu, a slot or even a live ItemStack can retain the level.
 */
final class MandomTransferHistory {
    record Link(Object from, Object to) {}
    private record Asset(String item, Tag components) {}
    private static final Asset EXPERIENCE = new Asset("xp", null);
    // A transfer no hook saw passes between holders within reach of each other. Equal changes farther apart are
    // unrelated (one eats a bread while another crafts one), and linking them holds the near one's cargo back.
    private static final double INFERRED_REACH_SQUARED = 16.0D * 16.0D;

    private static final class Frame {
        private final long tick;
        private final Map<Object, Set<Object>> outgoing = new HashMap<>();
        private final Set<Object> departed = new HashSet<>();

        private Frame(long tick) {
            this.tick = tick;
        }

        private void link(Object from, Object to) {
            outgoing.computeIfAbsent(from, k -> new HashSet<>(2)).add(to);
        }

        private void forEachLink(BiConsumer<Object, Object> visit) {
            outgoing.forEach((from, targets) -> targets.forEach(to -> visit.accept(from, to)));
        }
    }

    private final ArrayDeque<Frame> frames = new ArrayDeque<>();
    private final Map<UUID, Long> protectedDrops = new HashMap<>();
    private final Map<UUID, CompoundTag> observed = new HashMap<>();
    // Omitted holders keep their stock. Only an explicit empty observation clears a holder.
    private final Map<Object, Map<Asset, Integer>> stock = new HashMap<>();
    private final Map<Object, Map<Asset, Integer>> next = new HashMap<>();
    private final Map<Object, Vec3> where = new HashMap<>();
    private final Map<Object, Vec3> nextWhere = new HashMap<>();
    // Holders nobody can look into this tick.
    private final Set<Object> unreadable = new HashSet<>();

    private Frame frame(long tick) {
        if (frames.isEmpty() || frames.getLast().tick != tick) {
            frames.addLast(new Frame(tick));
        }
        return frames.getLast();
    }

    private static Object key(Object side) {
        if (side instanceof Entity entity) return entity.getUUID();
        if (side instanceof BlockEntity block) return block.getBlockPos().immutable();
        if (side instanceof BlockPos pos) return pos.immutable();
        return side instanceof UUID ? side : null;
    }

    void link(long tick, Object from, Object to) {
        Object left = key(from);
        Object right = key(to);
        if (left != null && right != null && !left.equals(right)) {
            frame(tick).link(left, right);
        }
    }

    void departed(long tick, Object side) {
        frame(tick).departed.add(key(side));
    }

    /**
     * A block entity that can neither be saved nor looked into. It does not go back, and whatever a holder near it gained
     * or lost this tick without a known partner may have come from it or gone into it, so that holder keeps its cargo too.
     */
    void unreadable(long tick, BlockPos pos) {
        departed(tick, pos);
        unreadable.add(pos.immutable());
        nextWhere.put(pos.immutable(), Vec3.atCenterOf(pos));
    }

    void protectedDrop(long tick, UUID id) {
        protectedDrops.put(id, tick);
    }

    /** What a block holds now. */
    void observe(BlockCopy block) {
        Map<Asset, Integer> counts = new HashMap<>();
        block.forEachStack((stack, amount) -> count(counts, stack, amount));
        settle(block.pos(), counts, Vec3.atCenterOf(block.pos()));
    }

    /** What an entity holds now, and where it is. */
    void observeEntity(MandomEntitySnapshot now) {
        UUID holder = now.uuid();
        CompoundTag previous = observed.put(holder, now.tag());
        if (previous != null && now.ownsTheSame(previous)) {
            if (stock.containsKey(holder)) where.put(holder, now.position());
            return;
        }
        Map<Asset, Integer> counts = new HashMap<>();
        if (now.copy() == null) {
            countSaved(counts, now.tag());
        }
        else if (now.kind() == MandomEntitySnapshot.Kind.ORB) {
            countOrb(counts, now.tag());
        }
        else {
            now.copy().forEachStack((stack, amount) -> count(counts, stack, amount));
        }
        settle(holder, counts, now.position());
    }

    // A transfer can cross more than one holder in a tick. Event links retain intermediate hops.
    // Net changes also find silent transfers, including stacks split across several destinations.
    void observe(Object holder, CompoundTag saved, boolean orb) {
        Map<Asset, Integer> counts = new HashMap<>();
        if (orb) countOrb(counts, saved);
        else countSaved(counts, saved);
        settle(holder, counts, position(holder, saved));
    }

    private static void countOrb(Map<Asset, Integer> counts, CompoundTag saved) {
        counts.put(EXPERIENCE, saved.getInt("Value") * saved.getInt("Count"));
    }

    private static void countSaved(Map<Asset, Integer> counts, CompoundTag saved) {
        int xp = saved.getInt("XpTotal");
        if (xp != 0) counts.put(EXPERIENCE, xp);
        for (String field : ITEM_LISTS) {
            for (Tag stack : saved.getList(field, Tag.TAG_COMPOUND)) {
                count(counts, (CompoundTag) stack);
            }
        }
        for (String field : SINGLE_ITEMS) {
            if (saved.get(field) instanceof CompoundTag stack) count(counts, stack);
        }
        if (backpack(saved) instanceof CompoundTag pack) {
            for (Tag stack : pack.getList("Items", Tag.TAG_COMPOUND)) count(counts, (CompoundTag) stack);
        }
    }

    private void settle(Object holder, Map<Asset, Integer> counts, @Nullable Vec3 at) {
        if (!counts.isEmpty() && at != null) nextWhere.put(holder, at);
        if (!counts.isEmpty() || stock.containsKey(holder) || next.containsKey(holder)) {
            next.put(holder, counts);
        }
    }

    void removed(Object holder) {
        if (holder instanceof UUID id) observed.remove(id);
        if (stock.containsKey(holder) || next.containsKey(holder)) next.put(holder, Map.of());
    }

    static boolean sameCargo(CompoundTag before, CompoundTag after) {
        for (String field : ITEM_LISTS) {
            if (!java.util.Objects.equals(before.get(field), after.get(field))) return false;
        }
        for (String field : SINGLE_ITEMS) {
            if (!java.util.Objects.equals(before.get(field), after.get(field))) return false;
        }
        return before.getInt("XpTotal") == after.getInt("XpTotal")
                && java.util.Objects.equals(backpack(before), backpack(after));
    }

    private static Tag backpack(CompoundTag tag) {
        return tag.get(AttachmentHolder.ATTACHMENTS_NBT_KEY) instanceof CompoundTag data
                ? data.get("jojo_ripples:creature_backpack") : null;
    }

    private static Vec3 position(Object holder, CompoundTag saved) {
        if (holder instanceof BlockPos pos) return Vec3.atCenterOf(pos);
        ListTag pos = saved.getList("Pos", Tag.TAG_DOUBLE);
        return pos.size() == 3 ? new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)) : null;
    }

    // A holder gone this tick is where it was last seen.
    private boolean near(Object a, Object b) {
        Vec3 left = nextWhere.getOrDefault(a, where.get(a));
        Vec3 right = nextWhere.getOrDefault(b, where.get(b));
        return left != null && right != null && left.distanceToSqr(right) <= INFERRED_REACH_SQUARED;
    }

    private static final List<String> ITEM_LISTS = List.of(
            "Items", "Inventory", "EnderItems", "ArmorItems", "HandItems", "MandomInputs");
    private static final List<String> SINGLE_ITEMS = List.of(
            "Item", "item", "RecordItem", "SaddleItem", "body_armor_item", "MandomCursor");

    private static void count(Map<Asset, Integer> counts, CompoundTag stack) {
        if (stack.contains("id", Tag.TAG_STRING)) {
            count(counts, stack, stack.contains("count") ? stack.getInt("count") : 1);
        }
    }

    private static void count(Map<Asset, Integer> counts, CompoundTag stack, int amount) {
        counts.merge(new Asset(stack.getString("id"), stack.get("components")), amount, Integer::sum);
    }

    void finish(long tick) {
        Map<Asset, Map<Object, Integer>> changes = new HashMap<>();
        next.forEach((holder, after) -> {
            var before = stock.getOrDefault(holder, Map.of());
            before.forEach((asset, amount) -> {
                int delta = after.getOrDefault(asset, 0) - amount;
                if (delta != 0) changes.computeIfAbsent(asset, k -> new HashMap<>()).put(holder, delta);
            });
            after.forEach((asset, amount) -> {
                if (!before.containsKey(asset)) changes.computeIfAbsent(asset, k -> new HashMap<>()).put(holder, amount);
            });
        });
        for (var delta : changes.values()) {
            if (delta.size() < 2) {
                linkUnexplained(tick, delta);
                continue;
            }
            // Settle known pairs first so two independent transfers of the same material stay independent.
            Frame current = frame(tick);
            // Both ends must have changed, so indexing just the recorded source visits each candidate once.
            for (Object from : delta.keySet()) {
                for (Object to : current.outgoing.getOrDefault(from, Set.of())) {
                    pair(delta, from, to);
                }
            }
            List<Object> gains = new ArrayList<>();
            List<Object> losses = new ArrayList<>();
            delta.forEach((side, count) -> {
                if (count > 0) gains.add(side);
                if (count < 0) losses.add(side);
            });
            for (Object from : losses) {
                for (Object to : gains) {
                    if (delta.get(from) == 0) break;
                    if (near(from, to) && pair(delta, from, to)) link(tick, from, to);
                }
            }
            linkUnexplained(tick, delta);
        }
        unreadable.clear();
        next.forEach((holder, after) -> {
            if (after.isEmpty()) {
                stock.remove(holder);
                where.remove(holder);
            }
            else {
                stock.put(holder, after);
                Vec3 at = nextWhere.get(holder);
                if (at != null) where.put(holder, at);
            }
        });
        next.clear();
        nextWhere.clear();
    }

    private void linkUnexplained(long tick, Map<Object, Integer> changes) {
        for (Object holder : unreadable) {
            changes.forEach((side, count) -> {
                if (count != 0 && near(side, holder)) link(tick, side, holder);
            });
        }
    }

    private static boolean pair(Map<Object, Integer> changes, Object a, Object b) {
        int left = changes.getOrDefault(a, 0);
        int right = changes.getOrDefault(b, 0);
        if (left == 0 || right == 0 || (left < 0) == (right < 0)) return false;
        int exchanged = Integer.signum(left) * Math.min(Math.abs(left), Math.abs(right));
        changes.put(a, left - exchanged);
        changes.put(b, right + exchanged);
        return true;
    }

    // A carrier is restored as one inventory. Its connected transfers have to agree even if an
    // intermediate holder no longer exists. Leaving the cargo live does not exempt its owner's body.
    Set<Object> retained(long cutoff, Predicate<Object> participates) {
        Set<Object> retained = new HashSet<>();
        Map<Object, Set<Object>> adjacent = new HashMap<>();
        for (Frame frame : frames) {
            if (frame.tick <= cutoff) continue;
            retained.addAll(frame.departed);
            frame.forEachLink((from, to) -> {
                if (protectedDrops.containsKey(from) || protectedDrops.containsKey(to)) return;
                adjacent.computeIfAbsent(from, k -> new HashSet<>()).add(to);
                adjacent.computeIfAbsent(to, k -> new HashSet<>()).add(from);
            });
        }
        for (Object endpoint : adjacent.keySet()) {
            if (!participates.test(endpoint)) retained.add(endpoint);
        }
        ArrayDeque<Object> queue = new ArrayDeque<>(retained);
        while (!queue.isEmpty()) {
            for (Object other : adjacent.getOrDefault(queue.removeFirst(), Set.of())) {
                if (retained.add(other)) queue.addLast(other);
            }
        }
        return retained;
    }

    // A committed rewind moved back every transfer after its cutoff that it did not retain. Its own record of that has
    // to stay, or a later rewind that reaches one holder but not the other gives the item back a second time.
    List<Link> inverse(long cutoff, Set<Object> retained) {
        List<Link> inverse = new ArrayList<>();
        for (Frame frame : frames) {
            if (frame.tick <= cutoff) continue;
            frame.forEachLink((from, to) -> {
                if (!retained.contains(from) && !retained.contains(to)
                        && !protectedDrops.containsKey(from) && !protectedDrops.containsKey(to)) {
                    inverse.add(new Link(to, from));
                }
            });
        }
        return inverse;
    }

    void reversed(List<Link> inverse, long tick) {
        Frame current = frame(tick);
        for (Link link : inverse) current.link(link.from, link.to);
    }

    void clear() {
        frames.clear();
        stock.clear();
        next.clear();
        where.clear();
        nextWhere.clear();
        protectedDrops.clear();
        observed.clear();
        unreadable.clear();
    }

    void prune(long cutoff) {
        while (!frames.isEmpty() && frames.getFirst().tick <= cutoff) frames.removeFirst();
        protectedDrops.values().removeIf(tick -> tick < cutoff);
    }
}
