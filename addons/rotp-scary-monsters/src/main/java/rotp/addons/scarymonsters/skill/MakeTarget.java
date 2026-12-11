package rotp.addons.scarymonsters.skill;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.scarymonsters.ScaryMonstersService.Made;
import rotp.addons.scarymonsters.object.ObjectRules;

/** What Make Dinosaur aims at: a creature, a non-living entity, a placed block, the item in the off hand, or a refusal. */
public sealed interface MakeTarget {
    record Creature(LivingEntity living) implements MakeTarget {}

    record Thing(Entity entity) implements MakeTarget {}

    record Placed(BlockPos pos, BlockState state) implements MakeTarget {}

    /** The off hand's stack itself (the channel watches that it stays there). */
    record Carried(ItemStack held) implements MakeTarget {}

    record Refused(Made made, @Nullable ObjectRules.Refusal refusal) implements MakeTarget {}

    /** Whether two aims are at the same thing (the channel's crosshair rule). */
    static boolean same(MakeTarget first, MakeTarget second) {
        if (first instanceof Creature a && second instanceof Creature b) return a.living() == b.living();
        if (first instanceof Thing a && second instanceof Thing b) return a.entity() == b.entity();
        if (first instanceof Placed a && second instanceof Placed b) return a.pos().equals(b.pos());
        return false;
    }
}
