package rotp.addons.twoh.client.fx;

import rotp.addons.twoh.CorpsePower;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/** The items of the rite's ten parts: 0 the heart in the hand, then the nine on the ring. Empty without rotp-d4c. */
final class CorpseRelicItems {
    private static final String[] PARTS = {
            "heart", "head", "thorax", "spine", "left_arm", "right_arm", "legs", "left_eye", "right_eye", "ears"
    };

    private CorpseRelicItems() {}

    static ItemStack of(int relic) {
        return BuiltInRegistries.ITEM.getOptional(CorpsePower.d4cPart(PARTS[relic])).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }
}
