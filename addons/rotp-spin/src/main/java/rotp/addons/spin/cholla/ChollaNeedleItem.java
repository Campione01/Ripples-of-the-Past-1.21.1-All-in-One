package rotp.addons.spin.cholla;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.addons.spin.config.ChollaThrowConfig;
import rotp.addons.spin.power.SpinData;

public final class ChollaNeedleItem extends Item {
    public ChollaNeedleItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        if (level instanceof ServerLevel server) {
            float cost = ChollaThrowConfig.COST.get().floatValue();
            int lesson = ChollaThrowConfig.SPIN.get() && SpinData.hasEnergy(player, cost)
                    ? SpinData.effectiveLessonOf(player) : 0;
            var needle = ChollaNeedleEntity.fromHand(server, player, lesson);
            // The core infuses fresh AbstractArrows on join and applies the charge on projectile impact.
            if (!server.addFreshEntity(needle)) return InteractionResultHolder.fail(stack);
            if (lesson > 0 && cost > 0) {
                SpinData.consumeEnergy(player, cost);
                SpinData.sync(player);
            }
            stack.consume(1, player);
            int cooldown = ChollaThrowConfig.COOLDOWN.get();
            if (cooldown > 0) player.getCooldowns().addCooldown(this, cooldown);
            player.awardStat(Stats.ITEM_USED.get(this));
            server.playSound(null, player, SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.5F, 1.5F);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
