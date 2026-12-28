package rotp.addons.twoh.overwrite.taken;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The wear one blow left on each piece, and the pieces it broke or used up. */
final class TakenGear {
    private final Map<Integer, Integer> wear = new HashMap<>();
    private final List<Lost> lost = new ArrayList<>();

    enum Restored { NONE, SOME, ALL }

    private record Lost(@Nullable EquipmentSlot slot, ItemStack stack) {}

    boolean isEmpty() {
        return wear.isEmpty() && lost.isEmpty();
    }

    void wear(ItemStack live, int points) {
        wear.merge(PieceMark.put(live), points, Integer::sum);
    }

    /** Remembers the piece as it was before this blow: without the wear the blow gave it earlier. */
    void lose(@Nullable EquipmentSlot slot, ItemStack stack, int damage, int piece) {
        Integer worn = wear.remove(piece);
        PieceMark.remove(stack);
        if (stack.isDamageableItem()) stack.setDamageValue(Math.max(0, damage - (worn == null ? 0 : worn)));
        lost.add(new Lost(slot, stack));
    }

    /** A piece that is gone, or that somebody doubled, gets nothing back. */
    Restored restore(ServerPlayer player) {
        if (isEmpty()) return Restored.NONE;
        Map<Integer, List<Runnable>> found = new HashMap<>();
        if (!wear.isEmpty()) {
            PieceMark.visit(player, (stack, changed) -> {
                Integer worn = wear.get(PieceMark.of(stack));
                if (worn == null) return;
                found.computeIfAbsent(PieceMark.of(stack), piece -> new ArrayList<>()).add(() -> {
                    stack.setDamageValue(Math.max(0, stack.getDamageValue() - worn));
                    changed.run();
                });
            });
            found.values().removeIf(same -> same.size() != 1);
            found.values().forEach(same -> same.getFirst().run());
        }
        lost.forEach(piece -> give(player, piece));
        if (found.size() == wear.size()) return Restored.ALL;
        return found.isEmpty() && lost.isEmpty() ? Restored.NONE : Restored.SOME;
    }

    private static void give(ServerPlayer player, Lost piece) {
        if (piece.slot() != null && player.getItemBySlot(piece.slot()).isEmpty()) {
            player.setItemSlot(piece.slot(), piece.stack());
        } else if (!player.getInventory().add(piece.stack())) {
            player.drop(piece.stack(), false);
        }
    }

    /** Takes the numbers off the pieces no other blow remembers. One in a hand keeps it: the hand would dip. */
    void release(ServerPlayer player, List<TakenHit> others) {
        Set<Integer> free = new HashSet<>(wear.keySet());
        others.forEach(other -> free.removeAll(other.gear().wear.keySet()));
        if (free.isEmpty()) return;
        PieceMark.visit(player, (stack, changed) -> {
            if (free.contains(PieceMark.of(stack)) && stack != player.getMainHandItem() && stack != player.getOffhandItem()) {
                PieceMark.remove(stack);
                changed.run();
            }
        });
    }
}
