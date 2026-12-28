package rotp.addons.sbrextras.cigarettes;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class CigaretteItem extends Item {
    public static final int MAX_BURN = 12;
    private static final int DRAW_TICKS = 160;

    CigaretteItem(Properties properties) {
        super(properties);
    }

    public static int burn(ItemStack stack) {
        return stack.getOrDefault(CigarettesFeature.BURN.get(), 0);
    }

    public static boolean isLit(ItemStack stack) {
        return burn(stack) > 0;
    }

    private static InteractionHand other(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return isLit(stack) ? DRAW_TICKS : 25;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.CUSTOM;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (isLit(stack)) {
            if (player.getAirSupply() < 40) {
                return InteractionResultHolder.fail(stack);
            }
            if (!level.isClientSide()) {
                player.removeData(CigarettesFeature.EXHALE);
            }
        } else if (!player.getItemInHand(other(hand)).is(Items.FLINT_AND_STEEL)) {
            return InteractionResultHolder.fail(stack);
        } else if (!level.isClientSide()) {
            strike(level, player, 1.2F);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    private static void strike(Level level, Player player, float pitch) {
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                SoundEvents.FLINTANDSTEEL_USE, player.getSoundSource(), 1F, pitch);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        boolean lit = isLit(stack);
        if (level.isClientSide()) {
            if (remaining % (lit ? 4 : 6) == 0) {
                // The filter is off centre and the raised tip angles out towards the holding arm.
                HumanoidArm arm = user.getUsedItemHand() == InteractionHand.MAIN_HAND
                        ? user.getMainArm() : user.getMainArm().getOpposite();
                Vec3 look = user.getLookAngle();
                Vec3 up = user.getUpVector(1F);
                Vec3 tip = user.getEyePosition().add(look.scale(0.54)).add(up.scale(-0.15))
                        .add(look.cross(up).scale(arm == HumanoidArm.RIGHT ? 0.15 : -0.15));
                level.addParticle(lit ? ParticleTypes.SMOKE : ParticleTypes.SMALL_FLAME,
                        tip.x, tip.y, tip.z, 0, 0.01, 0);
            }
        } else if (lit) {
            // This cost stacks with the native underwater drain. On land the user recovers air between ticks.
            user.setAirSupply(Math.max(0, user.getAirSupply() - 5 - stack.getCount()));
            if (user.getAirSupply() == 0) {
                user.releaseUsingItem();
            }
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        if (!level.isClientSide() && user instanceof Player player && isLit(stack)) {
            exhale(stack, player, DRAW_TICKS - remaining);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (level.isClientSide() || !(user instanceof Player player)) {
            return stack;
        }
        if (isLit(stack)) {
            exhale(stack, player, DRAW_TICKS);
            return stack;
        }
        InteractionHand hand = other(player.getUsedItemHand());
        ItemStack flint = player.getItemInHand(hand);
        if (flint.is(Items.FLINT_AND_STEEL)) {
            flint.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            strike(level, player, 0.9F);
            ItemStack spare = player.isShiftKeyDown() ? ItemStack.EMPTY : stack.split(stack.getCount() - 1);
            stack.set(CigarettesFeature.BURN.get(), MAX_BURN);
            if (!spare.isEmpty()) {
                player.getInventory().placeItemBackInInventory(spare);
            }
        }
        return stack;
    }

    private static void exhale(ItemStack stack, Player player, int ticks) {
        if (ticks < 5) {
            return;
        }
        float draw = ticks * stack.getCount() / (float) DRAW_TICKS;
        float strength = Math.min(1F, draw);
        ExhaleState.start(player, 10 + (int) (70 * draw));
        player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                SoundEvents.FIRE_EXTINGUISH, player.getSoundSource(), 0.1F + strength * 0.5F, 2F - strength);
        if (player.getAirSupply() <= 0) {
            player.hurt(player.damageSources().drown(), 1 + stack.getCount());
        }
        int left = burn(stack) - Math.max(1, Math.round(strength * 4));
        if (left <= 0) {
            stack.setCount(0);
        } else {
            stack.set(CigarettesFeature.BURN.get(), left);
        }
    }
}
