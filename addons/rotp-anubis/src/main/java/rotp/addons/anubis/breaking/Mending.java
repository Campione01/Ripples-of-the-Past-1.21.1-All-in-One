package rotp.addons.anubis.breaking;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.GrindstoneEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.addons.anubis.sword.AntiqueSwordState;
import rotp.addons.anubis.sword.SwordSetup;
import rotp.core.api.healing.CrazyDiamondItemRestoration;
import rotp.core.api.healing.CrazyDiamondItemRestorations;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * How our steel gets well again: an anvil puts the broken antique sword together, a grindstone takes the rust off, and Crazy Diamond does
 * both. What that means for the spirit is found out by {@link Dwellings#settle} as soon as somebody has the mended blade.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
public final class Mending {
    private static final int WITH_ITS_OWN_POINT_LEVELS = 5;
    private static final int WITH_NEW_STEEL_LEVELS = 8;
    private static final int NEW_STEEL_INGOTS = 4;
    private static final int A_NEW_NAME_LEVELS = 1;

    /** The core counts one stage of an anvil as 125. */
    private static final int A_STAGE_OF_RUST_DURABILITY_POINTS = 125;
    private static final int THE_BREAK_DURABILITY_POINTS = 250;

    private Mending() {}

    private static boolean isBrokenAntiqueSword(ItemStack stack) {
        return stack.is(SwordSetup.ANTIQUE_SWORD.get()) && AntiqueSwordState.of(stack).broken();
    }

    private static boolean isRusty(ItemStack stack) {
        return AntiqueSwordState.of(stack).rustStage() > 0;
    }

    /**
     * Whether an anvil can make one blade of these two: the half with the grip, and a point that is plain steel or that the same
     * spirit lives in. Both sides.
     */
    public static boolean fitTogether(ItemStack left, ItemStack right) {
        return isBrokenAntiqueSword(left) && right.is(SwordSetup.POINT.get())
                && (Dwelling.of(right) == null || isTheSameSpirit(left, right));
    }

    private static boolean isTheSameSpirit(ItemStack left, ItemStack right) {
        SwordIdentity one = SwordStacks.identity(left);
        SwordIdentity other = SwordStacks.identity(right);
        return one != null && other != null && one.token().equals(other.token());
    }

    @SubscribeEvent
    static void onAnvil(AnvilUpdateEvent event) {
        ItemStack hilt = event.getLeft();
        ItemStack more = event.getRight();
        boolean withItsPoint = fitTogether(hilt, more);
        if (!withItsPoint && !(isBrokenAntiqueSword(hilt) && more.is(Items.IRON_INGOT) && more.getCount() >= NEW_STEEL_INGOTS)) {
            return;
        }
        ItemStack whole = hilt.copy();
        AntiqueSwordState state = AntiqueSwordState.of(hilt);
        state.withBroken(false).withRust(Math.max(state.rustStage(), AntiqueSwordState.of(more).rustStage())).writeTo(whole);
        event.setCost((withItsPoint ? WITH_ITS_OWN_POINT_LEVELS : WITH_NEW_STEEL_LEVELS)
                + (rename(whole, event.getName()) ? A_NEW_NAME_LEVELS : 0));
        event.setMaterialCost(withItsPoint ? 1 : NEW_STEEL_INGOTS);
        event.setOutput(whole);
    }

    /** As the anvil does it, which leaves this too to whoever makes the result. */
    private static boolean rename(ItemStack result, String name) {
        if (StringUtil.isNullOrEmpty(name) || StringUtil.isBlank(name)) {
            return result.remove(DataComponents.CUSTOM_NAME) != null;
        }
        if (name.equals(result.getHoverName().getString())) {
            return false;
        }
        result.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return true;
    }

    /** Alone and rusty it only gets bright; its enchantments the stone takes when there is no rust left to take. */
    @SubscribeEvent
    static void onGrindstone(GrindstoneEvent.OnPlaceItem event) {
        ItemStack only = event.getTopItem().isEmpty() ? event.getBottomItem() : event.getTopItem();
        if (isRusty(only) && (event.getTopItem().isEmpty() || event.getBottomItem().isEmpty())) {
            ItemStack bright = only.copy();
            AntiqueSwordState.of(only).withRust(0).writeTo(bright);
            event.setOutput(bright);
            event.setXp(0);
        }
    }

    /** While mods are built. */
    public static void registerForCrazyDiamond() {
        CrazyDiamondItemRestorations.register(AnubisAddon.id("antique_sword"), new CrazyDiamondItemRestoration() {
            @Override
            public boolean canRestore(ItemStack stack) {
                return (isBrokenAntiqueSword(stack) || isRusty(stack)) && !SwordStacks.isLent(stack) && !SwordStacks.isDisplay(stack);
            }

            @Override
            public int restoreStep(LivingEntity user, StandEntity crazyDiamond, ItemStack stack) {
                return Mending.restoreStep(user, stack);
            }
        });
    }

    /** Server. Take off one stage of rust, or put the blade together only with its point. */
    public static boolean mendHeld(LivingEntity user, ItemStack stack) {
        if (!stack.is(SwordSetup.ANTIQUE_SWORD.get()) || SwordStacks.isLent(stack) || SwordStacks.isDisplay(stack)) {
            return false;
        }
        if (!isRusty(stack)) {
            if (!isBrokenAntiqueSword(stack)) {
                return false;
            }
            LooseBlade point = GroundKeeper.lying(SwordPart.POINT);
            if (point == null || !fitTogether(stack, point.sword())) {
                ItemStack other = stack == user.getMainHandItem() ? user.getOffhandItem() : user.getMainHandItem();
                if (!fitTogether(stack, other) || SwordStacks.isDisplay(other)) {
                    return false;
                }
                other.shrink(1);
            }
        }
        restoreStep(user, stack);
        return true;
    }

    private static int restoreStep(LivingEntity user, ItemStack stack) {
        AntiqueSwordState state = AntiqueSwordState.of(stack);
        if (isRusty(stack)) {
            state.withRust(state.rustStage() - 1).writeTo(stack);
            return A_STAGE_OF_RUST_DURABILITY_POINTS;
        }
        LooseBlade point = SwordStacks.identity(stack) == null ? null : GroundKeeper.lying(SwordPart.POINT);
        state.withBroken(false).writeTo(stack);
        if (Dwellings.settle(user, stack) && point != null) {
            // The pieces come back to where they belong.
            GroundKeeper.flyTo(user, point);
        }
        return THE_BREAK_DURABILITY_POINTS;
    }
}
