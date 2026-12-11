package rotp.addons.scarymonsters.tool;

import java.util.ArrayList;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import rotp.addons.scarymonsters.ScaryMonstersAddon;

public final class DinosaurToolRepairRecipe extends net.minecraft.world.item.crafting.RepairItemRecipe {
    public DinosaurToolRepairRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        if (input.items().stream().noneMatch(DinosaurTools::isDinosaurized)) return super.assemble(input, registries);
        var restored = new ArrayList<ItemStack>(input.size());
        for (ItemStack stack : input.items()) {
            restored.add(DinosaurTools.isDinosaurized(stack) ? DinosaurTools.grindstoneRestore(stack) : stack);
        }
        return super.assemble(CraftingInput.of(input.width(), input.height(), restored), registries);
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ScaryMonstersAddon.DINOSAUR_TOOL_REPAIR.get();
    }
}
