package rotp.addons.anubis.dwelling;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.SwordStacks;

/** What our mixins ask: rules for stacks that the game keeps by item and that hold here for whichever sword the spirit lives in. */
public final class HostRules {
    // Tag keys with one name are one object, so the comparison costs nothing for all the others.
    private static final TagKey<Item> STAND_PROOF = core("stand_proof");
    private static final TagKey<Item> LEAVES_STAND_RIGHT_CLICK = core("leaves_stand_right_click");
    private static final TagKey<Item> USABLE_WITH_STAND_OUT = core("usable_with_stand_out");

    private HostRules() {}

    private static TagKey<Item> core(String name) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", name));
    }

    /** Whether this very stack counts as tagged; the game itself asks only for its item. */
    public static boolean isTagged(ItemStack stack, TagKey<Item> tag, boolean itemIsTagged) {
        if (tag == USABLE_WITH_STAND_OUT) {
            // The blade is in the Stand's hand, and so is what the button does.
            return itemIsTagged && !SwordStacks.isLent(stack);
        }
        return itemIsTagged || tag == STAND_PROOF && Dwelling.of(stack) != null
                || tag == LEAVES_STAND_RIGHT_CLICK && SwordStacks.isDisplay(stack);
    }

    /** No use and no blow wears a sword the spirit lives in; it is as good as whole, and what it had lost before waits for the day the spirit leaves. */
    public static boolean doesNotWear(ItemStack stack) {
        return Dwelling.of(stack) != null;
    }

    /** Whether a creature's own habits have to leave this hand of theirs alone: they put things away for good, or others in their place. */
    public static boolean staysInHand(LivingEntity creature, EquipmentSlot hand) {
        return Dwelling.of(creature.getItemBySlot(hand)) != null;
    }

    /** Whether something made of this would use up the sword the spirit lives in. */
    public static boolean usesUpItsHome(RecipeInput input) {
        for (int slot = 0; slot < input.size(); slot++) {
            if (Dwelling.of(input.getItem(slot)) != null) {
                return true;
            }
        }
        return false;
    }

    /** The game's own way of making a sword a better one keeps everything that lies on it. */
    public static boolean keepsWhatLiesOnTheSword(Recipe<?> recipe) {
        return recipe instanceof SmithingTransformRecipe;
    }
}
