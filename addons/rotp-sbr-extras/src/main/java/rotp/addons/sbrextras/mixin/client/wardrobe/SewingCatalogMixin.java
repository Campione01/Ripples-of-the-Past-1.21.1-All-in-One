package rotp.addons.sbrextras.mixin.client.wardrobe;

import java.util.List;

import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.addons.sbrextras.wardrobe.StorySets;
import rotp.core.mechanics.clothes.itemdata.ClothesSet;
import rotp.core.mechanics.clothes.sewing.client.ClothesCharacterUIEntry;

@Mixin(value = ClothesCharacterUIEntry.class, remap = false)
abstract class SewingCatalogMixin {
    @ModifyVariable(method = "<init>", argsOnly = true, index = 3, at = @At(value = "FIELD",
            target = "Lrotp/core/mechanics/clothes/sewing/client/ClothesCharacterUIEntry;screen:Lrotp/core/mechanics/clothes/sewing/client/SewingMachineScreen;"))
    private List<Holder<ClothesSet>> sbrExtras$availableSets(List<Holder<ClothesSet>> sets) {
        var state = ExtrasClient.current();
        return sets.stream().filter(set -> StorySets.available(set, state)).toList();
    }
}
