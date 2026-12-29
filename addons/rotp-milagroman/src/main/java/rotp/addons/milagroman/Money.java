package rotp.addons.milagroman;

import javax.annotation.Nullable;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The three kinds of cursed money, and what can be asked of a stack without knowing whose it is. */
public enum Money {
    EMERALD(Items.EMERALD),
    INGOT(Items.GOLD_INGOT),
    NUGGET(Items.GOLD_NUGGET);

    private static final int NUGGETS_PER_INGOT = 9;
    private static final int INTEREST_PERCENT = 10;
    static final int KINDS = values().length;

    final Item item;

    Money(Item item) {
        this.item = item;
    }

    @Nullable
    static Money of(ItemStack stack) {
        for (Money kind : values()) {
            if (stack.is(kind.item)) return kind;
        }
        return null;
    }

    public static boolean isCursed(ItemStack stack) {
        return !stack.isEmpty() && stack.has(Content.MARK);
    }

    @Nullable
    static MoneyMark mark(ItemStack stack) {
        return stack.isEmpty() ? null : stack.get(Content.MARK);
    }

    ItemStack stack(int count, MoneyMark mark) {
        var stack = new ItemStack(item, count);
        stack.set(Content.MARK, mark);
        return stack;
    }

    int maxStack() {
        return item.getDefaultMaxStackSize();
    }

    /** The same money without its mark, only to ask what an unmarked piece would do. Never handed to anybody. */
    static ItemStack asIfClean(ItemStack stack) {
        ItemStack clean = stack.copy();
        clean.remove(Content.MARK);
        return clean;
    }

    /** What comes on top of money that comes back: a tenth, at least one. Gold gets it in nuggets. */
    static int[] interestOn(int[] sums) {
        int[] interest = new int[KINDS];
        interest[EMERALD.ordinal()] = tenth(sums[EMERALD.ordinal()]);
        interest[NUGGET.ordinal()] = tenth(sums[INGOT.ordinal()] * NUGGETS_PER_INGOT) + tenth(sums[NUGGET.ordinal()]);
        return interest;
    }

    private static int tenth(int sum) {
        return Math.ceilDiv(sum * INTEREST_PERCENT, 100);
    }
}
