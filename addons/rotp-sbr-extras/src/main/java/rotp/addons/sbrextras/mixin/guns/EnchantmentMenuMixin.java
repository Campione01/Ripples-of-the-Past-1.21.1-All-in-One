package rotp.addons.sbrextras.mixin.guns;

import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.guns.GunEnchantments;

@Mixin(EnchantmentMenu.class)
abstract class EnchantmentMenuMixin {
    @Shadow @Final private ContainerLevelAccess access;

    // Vanilla calls this for both clues and purchases. Filter before the weighted draw
    // so a book can still roll all ordinary enchantments, including hidden results.
    @ModifyArg(method = "getEnchantmentList", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;selectEnchantment("
                    + "Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/item/ItemStack;"
                    + "ILjava/util/stream/Stream;)Ljava/util/List;"))
    private Stream<Holder<Enchantment>> sbrExtras$tableChoices(Stream<Holder<Enchantment>> choices) {
        boolean enabled = access.evaluate((level, pos) -> {
            FeatureState state = FeatureState.get(level);
            return state != null && state.allowsNew(Feature.GUNS);
        }, false);
        return enabled ? choices : choices.filter(entry -> !GunEnchantments.isGunEnchantment(entry));
    }
}
