package rotp.addons.twoh.client.fx;

import java.util.List;

import rotp.addons.twoh.CorpsePower;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/** The items of the rite's parts: 0 the heart in the hand, then the others on the ring. Empty without rotp-d4c. */
final class CorpseRelicItems {
    /** The small ones, eyes and ears, are the last. */
    static final List<String> PARTS = List.of("heart", "head", "thorax", "spine", "left_arm", "right_arm", "left_leg",
            "right_leg", "left_eye", "right_eye", "ears");

    private CorpseRelicItems() {}

    static ItemStack of(int relic) {
        return BuiltInRegistries.ITEM.getOptional(CorpsePower.d4cPart(PARTS.get(relic))).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }
}
