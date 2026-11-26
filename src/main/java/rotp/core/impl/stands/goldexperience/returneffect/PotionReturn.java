package rotp.core.impl.stands.goldexperience.returneffect;

import javax.annotation.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.alchemy.PotionContents;

final class PotionReturn {
    private PotionReturn() {}

    @Nullable
    static ItemStack apply(ReturnContext context, ItemStack stack) {
        if (stack.getItem() instanceof ThrowablePotionItem) {
            var pos = context.origin();
            ThrownPotion potion = new ThrownPotion(context.level(), pos.x, pos.y, pos.z);
            potion.setItem(stack);
            potion.setOwner(context.creator());
            if (context.target() == null) {
                return ProjectileReturn.impactAtOrigin(context, potion) ? ItemStack.EMPTY : null;
            }
            var aim = context.aim();
            potion.shoot(aim.x, aim.y, aim.z, 0.5F, 0.0F);
            return context.level().addFreshEntity(potion) ? ItemStack.EMPTY : null;
        }
        if (!(context.target() instanceof LivingEntity drinker)) {
            return null;
        }
        PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!(stack.getItem() instanceof net.minecraft.world.item.PotionItem) && !contents.hasEffects()) {
            return null;
        }
        contents.forEachEffect(effect -> {
            var type = effect.getEffect().value();
            if (drinker instanceof Player player && context.creator() != null && player != context.creator()
                    && !type.isBeneficial() && !context.creator().canHarmPlayer(player)) {
                return;
            }
            if (type.isInstantenous()) {
                type.applyInstantenousEffect(context.creator(), context.creator(), drinker, effect.getAmplifier(), 1.0D);
            } else {
                drinker.addEffect(new MobEffectInstance(effect), context.creator());
            }
        });
        return new ItemStack(Items.GLASS_BOTTLE);
    }
}
