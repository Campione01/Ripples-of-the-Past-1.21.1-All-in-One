package rotp.addons.twoh.overwrite.slots;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** One cell as it is now. Looked up anew for every look and every write; server thread. */
public abstract class Cell {
    private final CellRef ref;

    Cell(CellRef ref) {
        this.ref = ref;
    }

    public final CellRef ref() {
        return ref;
    }

    /** What lies here. Belongs to the holder: copied before it is kept or changed. */
    public abstract ItemStack stack();

    /** How many of this item the cell takes. */
    public abstract int limit(ItemStack stack);

    /** Whether the holder itself would let somebody put this here. */
    abstract boolean accepts(ItemStack stack);

    abstract void set(ItemStack stack);

    abstract void changed();

    abstract ServerLevel level();

    abstract Vec3 place();

    /** Whether this can take the place of what lies here. What nobody could have put here, like a furnace's product, gives way to all. */
    public final boolean takes(ItemStack next) {
        return next.isEmpty() || next.getCount() <= limit(next) && (accepts(next) || !stack().isEmpty() && !accepts(stack()));
    }

    /**
     * Puts {@code next} here instead of what lies here now. A holder that refuses, alters or cuts it keeps what it had.
     *
     * @return whether exactly {@code next} lies here now
     */
    public final boolean write(ItemStack next) {
        var before = stack().copy();
        try {
            set(next.isEmpty() ? ItemStack.EMPTY : next.copy());
            if (ItemStack.matches(stack(), next)) {
                changed();
                return true;
            }
        } catch (RuntimeException failure) {
            LogUtils.getLogger().warn("The holder of {} broke off a write", ref, failure);
        }
        giveBack(before);
        return false;
    }

    private void giveBack(ItemStack before) {
        try {
            if (!ItemStack.matches(stack(), before)) set(before.copy());
            changed();
            if (ItemStack.matches(stack(), before)) return;
        } catch (RuntimeException failure) {
            LogUtils.getLogger().warn("The holder of {} does not take back what it had", ref, failure);
        }
        if (!before.isEmpty()) drop(level(), place(), before);
    }

    /**
     * A stack nobody has a place for; it does not vanish with time.
     *
     * @return the stack as it lies there; null if the level did not take it
     */
    @Nullable
    static ItemEntity drop(ServerLevel level, Vec3 place, ItemStack stack) {
        var item = new ItemEntity(level, place.x, place.y, place.z, stack.copy(), 0, 0, 0);
        item.setDefaultPickUpDelay();
        item.setUnlimitedLifetime();
        return level.addFreshEntity(item) ? item : null;
    }
}
