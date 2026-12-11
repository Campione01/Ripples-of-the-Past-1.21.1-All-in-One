package rotp.addons.bdth.item;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.entity.GhostBulletEntity;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.addons.bdth.ghost.GhostUtil;

public class GhostPistolItem extends GhostItem {
    public static final int FIRE_COOLDOWN = 10;
    public static final float BULLET_SPEED = 2.5F;

    public GhostPistolItem(GhostObjectType type, Properties properties) {
        super(type, properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!GhostUtil.canTouchGhosts(player)) {
            return InteractionResultHolder.pass(stack);
        }
        if (!level.isClientSide()) {
            GhostBulletEntity bullet = new GhostBulletEntity(player, level);
            bullet.shootFromRotation(player, BULLET_SPEED, 0.0F);
            level.addFreshEntity(bullet);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DISPENSER_LAUNCH, SoundSource.PLAYERS,
                    0.6F, 1.6F);
        }
        player.getCooldowns().addCooldown(this, FIRE_COOLDOWN);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    @Nullable
    protected Component getUsageHint() {
        return Component.translatable("tooltip.burningdownthehouse.pistol_hint").withStyle(ChatFormatting.DARK_GRAY);
    }
}
