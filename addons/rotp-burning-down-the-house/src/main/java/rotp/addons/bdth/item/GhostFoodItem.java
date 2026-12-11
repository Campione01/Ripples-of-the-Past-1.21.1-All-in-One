package rotp.addons.bdth.item;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.addons.bdth.ghost.GhostUtil;

public class GhostFoodItem extends GhostItem {
    public static final int RE_EAT_COOLDOWN = 40;
    private final boolean drink;

    public GhostFoodItem(GhostObjectType type, boolean drink, Properties properties) {
        super(type, properties.food(new FoodProperties.Builder().nutrition(0).saturationModifier(0.0F).alwaysEdible().build()));
        this.drink = drink;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return drink ? UseAnim.DRINK : UseAnim.EAT;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!GhostUtil.canTouchGhosts(player)) {
            return InteractionResultHolder.pass(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    /** It has a taste but feeds nothing and is not used up. */
    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!level.isClientSide() && entity instanceof Player player) {
            player.displayClientMessage(Component.translatable("message.burningdownthehouse.taste." + getGhostType().getItemId())
                    .withStyle(ChatFormatting.ITALIC), true);
            ServerLevel server = (ServerLevel) level;
            server.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 0.9, player.getZ(), 8, 0.15, 0.3, 0.15, 0.02);
            server.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 0.1, player.getZ(), 4, 0.15, 0.0, 0.15, 0.01);
            player.getCooldowns().addCooldown(this, RE_EAT_COOLDOWN);
        }
        return stack;
    }

    @Override
    @Nullable
    protected Component getUsageHint() {
        return Component.translatable("tooltip.burningdownthehouse.food_hint").withStyle(ChatFormatting.DARK_GRAY);
    }
}
