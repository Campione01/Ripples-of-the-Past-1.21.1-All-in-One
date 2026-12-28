package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.past.PastDeed.Blocks;
import rotp.addons.twoh.overwrite.past.PastDeed.Chased;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectTook;
import rotp.addons.twoh.overwrite.past.PastDeed.Fed;
import rotp.addons.twoh.overwrite.past.PastDeed.Healed;
import rotp.addons.twoh.overwrite.past.PastDeed.Moved;
import rotp.addons.twoh.overwrite.past.PastDeed.Stopped;
import rotp.addons.twoh.overwrite.past.PastDeed.Thing;
import rotp.addons.twoh.overwrite.past.PastDeed.Traded;
import rotp.addons.twoh.overwrite.past.PastDeed.Work;
import rotp.addons.twoh.overwrite.past.PastDeed.Wound;

/** What of the same sort belongs together, so that a fight is one line and not seven. */
final class PastJoin {
    /** Loose items of one entry that can be found again; the rest comes from the record. */
    private static final int MOST_LOOSE_ITEMS = 16;

    private PastJoin() {}

    /** The earlier entry with the later one in it, or null when they are two things. */
    @Nullable
    static PastEntry join(PastEntry earlier, PastEntry later, PastRules.Join rules) {
        if (earlier.undoneBy().isPresent() || earlier.deed().type() != later.deed().type() || !earlier.sameOther(later)) return null;
        long gap = later.from() - earlier.until();
        long span = later.until() - earlier.from();
        PastDeed joined = switch (later.deed()) {
            case Wound wound -> wound((Wound) earlier.deed(), wound, later.other().isPresent(), gap, span, rules);
            case Healed healed -> gap > rules.lastingGapTicks() ? null
                    : new Healed(((Healed) earlier.deed()).health() + healed.health(), ((Healed) earlier.deed()).before());
            case EffectTook took -> effect((EffectTook) earlier.deed(), took, gap);
            case Chased chased -> gap > rules.chaseGapTicks() ? null
                    : new Chased(((Chased) earlier.deed()).provoked() || chased.provoked());
            case Traded traded -> new Traded(((Traded) earlier.deed()).deals() + traded.deals());
            case Fed fed -> gap > rules.batchGapTicks() ? null : meal((Fed) earlier.deed(), fed);
            case Thing thing -> gap > rules.batchGapTicks() ? null : things((Thing) earlier.deed(), thing);
            case Moved moved -> gap > rules.batchGapTicks() || moved.crossed() || ((Moved) earlier.deed()).crossed() ? null
                    : earlier.deed();
            case Blocks blocks -> gap > rules.batchGapTicks() ? null
                    : blocks((Blocks) earlier.deed(), blocks, rules.batchMaxBlocks());
            // A stop that is held off for a moment goes on as another one.
            case Stopped stopped -> gap > rules.lastingGapTicks() ? null
                    : new Stopped(((Stopped) earlier.deed()).health() + stopped.health(), ((Stopped) earlier.deed()).golden() + stopped.golden());
            default -> null;
        };
        return joined == null ? null : earlier.with(joined, later.until());
    }

    @Nullable
    private static PastDeed wound(Wound earlier, Wound later, boolean opponent, long gap, long span, PastRules.Join rules) {
        if (opponent ? gap > rules.fightGapTicks() || span > rules.fightSpanTicks()
                : gap > rules.lastingGapTicks() || earlier.how() != later.how()) return null;
        Wound joined = new Wound(earlier.how(), earlier.health() + later.health(), earlier.golden() + later.golden(),
                earlier.blows() + later.blows(), Math.max(earlier.fireTicks(), later.fireTicks()), earlier.effects());
        for (MobEffectInstance effect : later.effects()) joined = joined.with(effect);
        return joined;
    }

    /** Taking the same thing again while it still works only makes it last. */
    @Nullable
    private static PastDeed effect(EffectTook earlier, EffectTook later, long gap) {
        MobEffectInstance was = earlier.effect();
        MobEffectInstance now = later.effect();
        if (!was.getEffect().equals(now.getEffect()) || !was.isInfiniteDuration() && gap > was.getDuration()) return null;
        boolean stronger = now.getAmplifier() > was.getAmplifier();
        boolean longer = now.getAmplifier() == was.getAmplifier() && (now.isInfiniteDuration()
                || !was.isInfiniteDuration() && now.getDuration() > was.getDuration());
        return stronger || longer ? later : earlier;
    }

    @Nullable
    private static PastDeed meal(Fed earlier, Fed later) {
        if (!ItemStack.isSameItemSameComponents(earlier.meal(), later.meal())) return null;
        return new Fed(count(earlier.meal(), later.meal()), earlier.food() + later.food(), earlier.saturation() + later.saturation(),
                earlier.health() + later.health(), earlier.growthTicks() + later.growthTicks(), earlier.temper() + later.temper(),
                earlier.courting() || later.courting());
    }

    @Nullable
    private static PastDeed things(Thing earlier, Thing later) {
        if (earlier.act() != later.act() || !earlier.whole() || earlier.stacks().size() != 1 || later.stacks().size() != 1) return null;
        List<ItemStack> stacks = together(earlier.stacks(), later.stacks());
        List<ItemStack> given = together(earlier.given(), later.given());
        if (stacks == null || given == null) return null;
        List<UUID> loose = new ArrayList<>(earlier.loose());
        for (UUID id : later.loose()) {
            if (loose.size() < MOST_LOOSE_ITEMS && !loose.contains(id)) loose.add(id);
        }
        return new Thing(earlier.act(), stacks, loose, given);
    }

    /** The same things stack by stack, or null when they are others or more than their stacks hold. */
    @Nullable
    private static List<ItemStack> together(List<ItemStack> earlier, List<ItemStack> later) {
        if (earlier.size() != later.size()) return null;
        List<ItemStack> sums = new ArrayList<>(earlier.size());
        for (int i = 0; i < earlier.size(); i++) {
            ItemStack stack = earlier.get(i);
            int count = stack.getCount() + later.get(i).getCount();
            if (!ItemStack.isSameItemSameComponents(stack, later.get(i)) || count > stack.getMaxStackSize()) return null;
            sums.add(stack.copyWithCount(count));
        }
        return sums;
    }

    private static ItemStack count(ItemStack first, ItemStack second) {
        return first.copyWithCount(Math.min(first.getCount() + second.getCount(), first.getMaxStackSize()));
    }

    @Nullable
    private static PastDeed blocks(Blocks earlier, Blocks later, int mostBlocks) {
        PastCells was = earlier.cells();
        PastCells now = later.cells();
        if (earlier.work() != later.work() || !was.dimension().equals(now.dimension()) || was.cells().isEmpty()
                || now.cells().isEmpty() || !sameBlock(earlier.work(), was.cells().getFirst(), now.cells().getFirst())) return null;
        PastCells joined = was.and(now);
        // What comes to nothing together stays two acts: a line of no block could not be told.
        return joined.count() == 0 || joined.count() > mostBlocks ? null : new Blocks(earlier.work(), joined);
    }

    private static boolean sameBlock(Work work, PastCells.Cell one, PastCells.Cell other) {
        return work == Work.PLACED ? one.after().is(other.after().getBlock()) : one.before().is(other.before().getBlock());
    }
}
