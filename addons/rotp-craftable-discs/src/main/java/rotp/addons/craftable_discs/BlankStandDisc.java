package rotp.addons.craftable_discs;

import com.mojang.serialization.Codec;

import net.minecraft.advancements.critereon.ItemSubPredicate;
import net.minecraft.world.item.ItemStack;
import rotp.core.init.ModItemDataComponents;

/**
 * A Stand disc with no Stand written on it, read from the stack alone: an entity NBT test would serialize the whole
 * player for every slot it looks at.
 */
public enum BlankStandDisc implements ItemSubPredicate {
    INSTANCE;

    public static final Codec<BlankStandDisc> CODEC = Codec.unit(INSTANCE);

    @Override
    public boolean matches(ItemStack stack) {
        return !stack.has(ModItemDataComponents.DISC_STAND.get());
    }
}
