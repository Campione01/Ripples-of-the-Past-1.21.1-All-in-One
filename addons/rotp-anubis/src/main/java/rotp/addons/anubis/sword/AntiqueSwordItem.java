package rotp.addons.anubis.sword;

import java.util.Objects;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.SimpleTier;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.grip.Grips;

/**
 * The antique sword: good old steel with a scabbard, whether Anubis lives in it or not, and also when only half of its blade is
 * left. In its scabbard it neither cuts nor does anything else.
 */
public final class AntiqueSwordItem extends SwordItem {
    /** What it does to a being stands in {@link Edge}. */
    private static final Tier STEEL = new SimpleTier(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1561, 8, 3, 12,
            () -> Ingredient.of(Items.IRON_INGOT));
    /** Behind the key of its name while the blade is broken. */
    public static final String BROKEN_KEY = ".broken";

    AntiqueSwordItem() {
        super(STEEL, new Item.Properties().component(AntiqueSwordState.TYPE, AntiqueSwordState.NEW));
    }

    private static boolean isBare(ItemStack stack) {
        return AntiqueSwordState.of(stack).bare() && !SwordStacks.isDisplay(stack);
    }

    static SwordPart part(ItemStack stack) {
        return AntiqueSwordState.of(stack).broken() ? SwordPart.HILT : SwordPart.WHOLE;
    }

    @Override
    public String getDescriptionId(ItemStack stack) {
        return part(stack) == SwordPart.HILT ? getDescriptionId() + BROKEN_KEY : getDescriptionId();
    }

    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers(ItemStack stack) {
        return isBare(stack) ? Edge.inHand(part(stack), AntiqueSwordState.of(stack).rustStage()) : ItemAttributeModifiers.EMPTY;
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility ability) {
        return isBare(stack) && super.canPerformAction(stack, ability);
    }

    /**
     * Draws it out of its scabbard; bare, and with the sneak key held, it goes back in. A bare one leaves the click alone, and so does
     * the scabbard whose blade their Stand has: the other hand may have something to do.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        boolean bare = isBare(stack);
        if (SwordStacks.isLent(stack) || bare && !player.isSecondaryUseActive()) {
            return InteractionResultHolder.pass(stack);
        }
        if (!(player instanceof ServerPlayer holder) || !Grips.usesAnew(holder)) {
            return InteractionResultHolder.consume(stack);
        }
        if (Dwelling.of(stack) == null) {
            AntiqueSwordState.of(stack).withBare(!bare).writeTo(stack);
            AnubisServices.cues().send(player, bare ? Cue.SHEATHED : Cue.DRAWN);
            return InteractionResultHolder.consume(stack);
        }
        Outcome outcome = (bare ? Grips.sheathe(player) : Grips.draw(player, hand, HolderAct.DRAW)).tell(player);
        return outcome.done() ? InteractionResultHolder.consume(player.getItemInHand(hand)) : InteractionResultHolder.fail(stack);
    }

    /** A bare blade that nobody holds, or that has no hold on whoever does, goes back into its scabbard. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity carrier, int slot, boolean selected) {
        if (level.isClientSide() || !(carrier instanceof Player player) || !isBare(stack)) {
            return;
        }
        boolean inHand = player.getMainHandItem() == stack || player.getOffhandItem() == stack;
        if (!inHand || Dwelling.of(stack) != null && !Grips.holdsBare(player, stack)) {
            AntiqueSwordState.of(stack).withBare(false).writeTo(stack);
        }
    }

    /** A box that burns or falls out of the world takes along whatever is in it, and the spirit with that. */
    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || risesAnew(oldStack, newStack);
    }

    /**
     * Whether the hand rises anew when one stack takes the place of the other: for another blade or another way of holding it, not
     * for every small change on the stack.
     */
    static boolean risesAnew(ItemStack oldStack, ItemStack newStack) {
        return !newStack.is(oldStack.getItem()) || !AntiqueSwordState.of(oldStack).equals(AntiqueSwordState.of(newStack))
                || SwordStacks.isLent(oldStack) != SwordStacks.isLent(newStack)
                || !Objects.equals(token(oldStack), token(newStack));
    }

    private static Object token(ItemStack stack) {
        var identity = SwordStacks.identity(stack);
        return identity == null ? null : identity.token();
    }
}
