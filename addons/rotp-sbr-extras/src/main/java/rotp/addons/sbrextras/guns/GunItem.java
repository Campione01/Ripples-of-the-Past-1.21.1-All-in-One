package rotp.addons.sbrextras.guns;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.item.TommyGunItem;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

public final class GunItem extends Item {
    private final GunKind kind;

    GunItem(GunKind kind) {
        super(new Properties().stacksTo(1));
        this.kind = kind;
    }

    public GunKind kind() {
        return kind;
    }

    public int capacity() {
        return kind.capacity;
    }

    public int ammo(ItemStack stack) {
        return Math.min(capacity(), TommyGunItem.getAmmo(stack));
    }

    public int reloadDuration(ItemStack stack, Level level) {
        return GunReload.duration(this, stack, level);
    }

    public static boolean dual(LivingEntity user) {
        return user.getMainHandItem().getItem() instanceof GunItem && user.getOffhandItem().getItem() instanceof GunItem;
    }

    /** The hand the trigger keys drive: the main hand unless it is empty. The client and the server share it. */
    public static InteractionHand primary(LivingEntity user) {
        return user.getMainHandItem().isEmpty() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    /**
     * The hand whose revolver fires in its alternate mode when the Variation key is held with the attack key. Of two
     * guns it is a loaded revolver, the off hand's first. Null leaves the attack key its other uses. Both sides.
     */
    @Nullable
    public static InteractionHand alternateHand(LivingEntity user) {
        if (!dual(user)) {
            InteractionHand hand = primary(user);
            return revolver(user.getItemInHand(hand)) ? hand : null;
        }
        for (InteractionHand hand : new InteractionHand[] {InteractionHand.OFF_HAND, InteractionHand.MAIN_HAND}) {
            ItemStack stack = user.getItemInHand(hand);
            if (revolver(stack) && ((GunItem) stack.getItem()).ammo(stack) > 0 && LivingHandUseBlockers.canUseHand(user, hand)) {
                return hand;
            }
        }
        return null;
    }

    private static boolean revolver(ItemStack stack) {
        return stack.getItem() instanceof GunItem gun && gun.kind() == GunKind.REVOLVER;
    }

    public static boolean busy(LivingEntity user) {
        return GunState.of(user.getMainHandItem()).reloading() || GunState.of(user.getOffhandItem()).reloading();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        ItemStack stack = user.getItemInHand(hand);
        if (StandManualInput.isShiftHeld(user)) {
            if (hand == InteractionHand.MAIN_HAND && dual(user) && ammo(stack) == capacity()) {
                return InteractionResultHolder.pass(stack);
            }
            return GunReload.start(this, stack, user)
                    ? InteractionResultHolder.consume(stack) : InteractionResultHolder.fail(stack);
        }
        if (busy(user) || TimeStopRestrictions.isHeldByAbsoluteStop(user)) {
            return InteractionResultHolder.fail(stack);
        }
        user.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return 72000;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (user instanceof Player player && !level.isClientSide()) {
            if (busy(user) || remaining <= 1) {
                user.releaseUsingItem();
            } else if (!LivingHandUseBlockers.canUseHand(user, user.getUsedItemHand())
                    || GunState.of(stack).cooldownEndTick() <= level.getGameTime() && !fire(player, stack, false)) {
                user.releaseUsingItem();
            }
        }
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity entity, int remaining) {
        int raised = Math.min(4, getUseDuration(stack, entity) - remaining);
        stack.set(GunItems.GUN_STATE.get(), GunState.of(stack).lower(entity.level().getGameTime() - 4 + raised));
    }

    /** The secondary trigger and the normal use tick share the same per-stack cooldown. */
    public boolean fire(Player player, ItemStack stack, boolean alternate) {
        Level level = player.level();
        GunState state = GunState.of(stack);
        long now = level.getGameTime();
        if (level.isClientSide() || busy(player) || now < state.cooldownEndTick()
                || TimeStopRestrictions.isHeldByAbsoluteStop(player)) {
            return false;
        }
        if (ammo(stack) == 0) {
            GunReload.sound(player, kind.sounds.empty());
            return false;
        }
        var mode = kind.mode(stack, level, alternate);
        stack.set(GunItems.GUN_STATE.get(), state.shot(now, mode.interval()));
        if (!player.getAbilities().instabuild) {
            TommyGunItem.consumeAmmo(stack, 1);
        }
        GunShot.fire(player, stack, kind, mode);
        GunReload.sound(player, kind.sounds.shot());
        return true;
    }

    /** Read the server-confirmed shot mode for the local camera. */
    public float recoil(GunState state) {
        long interval = state.cooldownEndTick() - state.lastShotTick();
        if (kind == GunKind.REVOLVER) {
            if (interval == GunKind.RAPID.interval()) return GunKind.RAPID.recoil();
            if (interval == GunKind.ASSISTED.interval()) return GunKind.ASSISTED.recoil();
        }
        return kind.normal.recoil();
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide() && entity instanceof Player player) {
            GunState state = GunState.of(stack);
            if (state.reloading()) {
                GunReload.tick(this, stack, player, state);
            }
        }
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return true;
    }

    @Override
    public int getEnchantmentValue() {
        return 10;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack after, boolean slotChanged) {
        return before.getItem() != after.getItem();
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return ammo(stack) < capacity();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13F * ammo(stack) / capacity());
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return Mth.hsvToRgb(ammo(stack) / (3F * capacity()), 1, 1);
    }
}
