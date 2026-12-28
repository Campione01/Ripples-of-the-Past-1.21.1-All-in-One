package rotp.addons.sbrextras.wardrobe;

import java.util.Set;

import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.core.init.ModItemDataComponents;
import rotp.core.mechanics.clothes.itemdata.ClothesDataComponent;
import rotp.core.mechanics.clothes.itemdata.ClothesSet;

public final class StorySets {
    public static final ResourceLocation VALKYRIE = ExtrasAddon.id("valkyrie");
    public static final ResourceLocation CAMEL = ExtrasAddon.id("urmds_camel");
    private static final Set<ResourceLocation> SETS = Set.of(ExtrasAddon.id("gyro_zeppeli"),
            ExtrasAddon.id("johnny_joestar"), ExtrasAddon.id("hot_pants_race"), VALKYRIE, CAMEL);

    private StorySets() {}

    public static boolean isTack(ItemStack stack) {
        ClothesDataComponent piece = stack.get(ModItemDataComponents.CLOTHES_PIECE);
        return piece != null && (piece.getClothesSet().is(VALKYRIE) || piece.getClothesSet().is(CAMEL));
    }

    public static boolean available(Holder<ClothesSet> set, @Nullable FeatureState state) {
        return state != null && state.allowsNew(Feature.CLOTHING_AND_TACK)
                || set.unwrapKey().map(key -> !SETS.contains(key.location())).orElse(true);
    }

    public static boolean available(ItemStack output, @Nullable FeatureState state) {
        ClothesDataComponent piece = output.get(ModItemDataComponents.CLOTHES_PIECE);
        return piece == null || available(piece.getClothesSet(), state);
    }
}
