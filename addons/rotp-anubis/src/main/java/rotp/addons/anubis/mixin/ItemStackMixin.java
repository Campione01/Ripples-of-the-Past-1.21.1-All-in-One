package rotp.addons.anubis.mixin;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.anubis.dwelling.HostRules;

/** The sword the spirit lives in does not wear and shows none; its item knows nothing of that, whatever mod it is from. */
@Mixin(ItemStack.class)
abstract class ItemStackMixin {
    // All ways to wear an item end here, before its own class has a say.
    @Inject(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"), cancellable = true)
    private void anubis$doesNotWear(int amount, ServerLevel level, @Nullable LivingEntity user, Consumer<Item> onBreak, CallbackInfo ci) {
        if (HostRules.doesNotWear((ItemStack) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "setDamageValue", at = @At("HEAD"), cancellable = true)
    private void anubis$keepsWhatItHadLost(int damage, CallbackInfo ci) {
        if (HostRules.doesNotWear((ItemStack) (Object) this)) {
            ci.cancel();
        }
    }

    @ModifyReturnValue(method = "getDamageValue", at = @At("RETURN"))
    private int anubis$isAsGoodAsWhole(int damage) {
        return HostRules.doesNotWear((ItemStack) (Object) this) ? 0 : damage;
    }

    // Some mods show a bar for whole swords too.
    @ModifyReturnValue(method = "isBarVisible", at = @At("RETURN"))
    private boolean anubis$showsNoBar(boolean visible) {
        return visible && !HostRules.doesNotWear((ItemStack) (Object) this);
    }

    @ModifyReturnValue(method = "is(Lnet/minecraft/tags/TagKey;)Z", at = @At("RETURN"))
    private boolean anubis$isTagged(boolean itemIsTagged, TagKey<Item> tag) {
        return HostRules.isTagged((ItemStack) (Object) this, tag, itemIsTagged);
    }
}
