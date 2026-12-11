package rotp.addons.diverdown.ability;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

final class DiverDownItemTags {
    static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));

    private DiverDownItemTags() {}
}
