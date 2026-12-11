package rotp.addons.d4c.item;

import java.util.List;

import rotp.addons.d4c.D4CConfig;
import rotp.addons.d4c.D4CCorpseEvents;
import rotp.addons.d4c.D4CSaintCorpse;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

public final class SaintCorpsePartItem extends SaintCorpseItem {
    private static final String CURIOS_HINT =
            "item.rotp_d4c.saint_corpse.curios_hint";
    private static final String GENERAL =
            "item.rotp_d4c.saint_corpse.tooltip.general";

    public SaintCorpsePartItem(Properties properties) {
        super(properties);
    }

    // 1.16 ab.hasEffect: every corpse part always shines
    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            Item.TooltipContext context,
            List<Component> tooltip,
            TooltipFlag flag) {
        appendCorpseTooltip(getDescriptionId(), tooltip);
        var sealed = stack.get(D4CSaintCorpse.SEALED_STAND.get());
        if (D4CSaintCorpse.isEye(stack.getItem()) && sealed != null && sealed.isValid()) {
            tooltip.add(Component.translatable(getDescriptionId() + ".sealed",
                    sealed.getInstance().getStandName(true)).withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }

    // 1.16 ab.addInformation: curios hint, flavour lines, effect, general
    public static void appendCorpseTooltip(
            String itemKey, List<Component> tooltip) {
        boolean complete = itemKey.endsWith(".complete_saint_corpse");
        boolean xray = complete || itemKey.endsWith(".saint_corpse_right_eye")
                || itemKey.endsWith(".saint_corpse_eye_bundle");
        String prefix = itemKey + ".tooltip.";
        tooltip.add(Component.empty());
        addRows(tooltip, CURIOS_HINT, ChatFormatting.AQUA);
        tooltip.add(Component.empty());
        addRows(tooltip, prefix + "line1", ChatFormatting.GOLD);
        addRows(tooltip, prefix + "line2", ChatFormatting.YELLOW);
        addRows(tooltip, prefix + "line3", complete
                ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY);
        if (complete) {
            addRows(tooltip, prefix + "line4", ChatFormatting.AQUA);
        }
        addRows(tooltip, prefix + "effect", ChatFormatting.GREEN);
        if (xray) {
            addRows(tooltip, itemKey + ".tooltip2",
                    ChatFormatting.GRAY, ChatFormatting.ITALIC);
        }
        tooltip.add(Component.empty());
        addRows(tooltip, GENERAL,
                ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC);
    }

    // R773 absorption: sneak and hold use; a plain use stays Curios's equip-from-use
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return startAbsorbing(player, hand);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return D4CConfig.absorbTicks();
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        return finishAbsorbing(stack, entity);
    }

    public static InteractionResultHolder<ItemStack> startAbsorbing(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            return InteractionResultHolder.pass(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    public static ItemStack finishAbsorbing(ItemStack stack, LivingEntity entity) {
        return entity instanceof ServerPlayer player ? D4CCorpseEvents.absorb(player, stack) : stack;
    }

    // one tooltip row per '\n'; effect texts keep the stamina row after one
    private static void addRows(
            List<Component> tooltip, String key, ChatFormatting... style) {
        String text = Component.translatable(key).getString();
        if (text.indexOf('\n') < 0) {
            tooltip.add(Component.translatable(key).withStyle(style));
            return;
        }
        for (String row : text.split("\n")) {
            tooltip.add(Component.literal(row).withStyle(style));
        }
    }
}
