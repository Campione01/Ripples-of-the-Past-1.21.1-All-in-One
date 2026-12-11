package rotp.addons.waytoheaven.item;

import java.util.List;

import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerSoulLedger;

import rotp.addons.waytoheaven.WayToHeavenAddon;
import rotp.addons.waytoheaven.evolution.HeavenEvolutionService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * DIO's bone. Its progress is the core's shared sinner-soul component; the kinds and the total come from the core
 * quotas. The old plain 0..36 count survives only as a legacy component that is moved once into wildcard souls.
 */
public final class SinnerBoneItem extends Item {
    /** The bone's priority in the core sinner-vessel dispatcher. */
    public static final int VESSEL_PRIORITY = 0;
    /** The most the old plain count could hold; only the legacy component's codec is bounded by it. */
    public static final int LEGACY_MAX_SINNERS = 36;

    public SinnerBoneItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static int total() {
        return SinnerQuotas.current().total();
    }

    /**
     * Moves the legacy plain count of a bone into wildcard souls and drops the legacy component in the same step,
     * so a stack is migrated at most once: with the component gone there is nothing left to move.
     *
     * @return whether the stack held a legacy count
     */
    public static boolean migrateLegacy(ItemStack stack) {
        if (!stack.is(WayToHeavenAddon.BONE.get())) {
            return false;
        }
        Integer legacy = stack.get(WayToHeavenAddon.LEGACY_SINNERS.get());
        if (legacy == null) {
            return false;
        }
        SinnerSoulLedger.migrateLegacyCount(stack, legacy);
        stack.remove(WayToHeavenAddon.LEGACY_SINNERS.get());
        return true;
    }

    /** The stack as it reads once migrated; a stack that still holds a legacy count is read through a copy. */
    private static ItemStack migrated(ItemStack stack) {
        if (!stack.has(WayToHeavenAddon.LEGACY_SINNERS.get())) {
            return stack;
        }
        ItemStack view = stack.copy();
        migrateLegacy(view);
        return view;
    }

    public static int sinners(ItemStack stack) {
        if (!stack.is(WayToHeavenAddon.BONE.get())) {
            return 0;
        }
        return SinnerSoulLedger.effective(migrated(stack));
    }

    public static boolean isFull(ItemStack stack) {
        return stack.is(WayToHeavenAddon.BONE.get())
                && SinnerSoulLedger.isComplete(migrated(stack));
    }

    /** Finds the first incomplete bone in a Whitesnake user's inventory. */
    public static ItemStack findVessel(Player player, LivingEntity victim) {
        if (!HeavenEvolutionService.isStandUser(player, WayToHeavenAddon.WHITESNAKE_ID)) {
            return ItemStack.EMPTY;
        }
        for (int slot = 0;
                slot < player.getInventory().getContainerSize();
                slot++) {
            ItemStack stack =
                    player.getInventory().getItem(slot);
            if (stack.is(WayToHeavenAddon.BONE.get())) {
                migrateLegacy(stack);
                if (!isFull(stack)) {
                    return stack;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void inventoryTick(
            ItemStack stack,
            Level level,
            Entity entity,
            int slotId,
            boolean isSelected) {
        if (!level.isClientSide()) {
            migrateLegacy(stack);
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return sinners(stack) < total();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(
                13.0F * sinners(stack) / Math.max(1, total()));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        float progress =
                (float) sinners(stack) / Math.max(1, total());
        return Mth.hsvToRgb(
                Math.max(0.0F, progress) / 3.0F,
                1.0F,
                1.0F);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltip,
            TooltipFlag flag) {
        tooltip.add(Component.translatable(
                        "item.rotp_waytoheaven.bone.sinners",
                        sinners(stack),
                        total())
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.rotp_waytoheaven.bone.whitesnake_only")
                .withStyle(ChatFormatting.GRAY));
    }
}
