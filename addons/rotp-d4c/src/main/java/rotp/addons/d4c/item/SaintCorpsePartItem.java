package rotp.addons.d4c.item;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import rotp.addons.d4c.D4CConfig;
import rotp.addons.d4c.D4CCorpseEvents;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.D4CNpcCustody;

import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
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
    private static final Map<ServerPlayer, Boolean> SEALED_USE = new WeakHashMap<>();
    private static final String ABSORB_HINT =
            "item.rotp_d4c.saint_corpse.absorb_hint";
    private static final String RELEASE_HINT =
            "item.rotp_d4c.saint_corpse.release_hint";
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
            addRows(tooltip, RELEASE_HINT, ChatFormatting.AQUA);
        }
    }

    public static void appendCorpseTooltip(
            String itemKey, List<Component> tooltip) {
        boolean complete = itemKey.endsWith(".complete_saint_corpse");
        String prefix = itemKey + ".tooltip.";
        tooltip.add(Component.empty());
        addRows(tooltip, ABSORB_HINT, ChatFormatting.AQUA);
        if (complete) {
            tooltip.add(Component.translatable("item.rotp_d4c.complete_saint_corpse.tooltip.love_train",
                    Component.translatable("rotp_d4c.ability.love_train")).withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.empty());
        addRows(tooltip, prefix + "line1", ChatFormatting.GOLD);
        addRows(tooltip, prefix + "line2", ChatFormatting.YELLOW);
        addRows(tooltip, prefix + "line3", complete
                ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY);
        addRows(tooltip, prefix + "separate", ChatFormatting.GRAY);
        if (complete) {
            addRows(tooltip, prefix + "line4", ChatFormatting.AQUA);
        }
        addRows(tooltip, prefix + "effect", ChatFormatting.GREEN);
        tooltip.add(Component.empty());
        addRows(tooltip, GENERAL,
                ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        boolean starting = !player.isUsingItem();
        var result = startAbsorbing(player, hand);
        if (player instanceof ServerPlayer server && starting && player.isUsingItem()) {
            if (sealedEye(player.getUseItem())) SEALED_USE.put(server, player.isShiftKeyDown());
            else SEALED_USE.remove(server);
        }
        return result;
    }

    private static boolean sealedEye(ItemStack stack) {
        return stack.has(D4CSaintCorpse.SEALED_STAND.get()) && D4CSaintCorpse.isEye(stack.getItem());
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (entity instanceof ServerPlayer player) {
            Boolean release = SEALED_USE.get(player);
            if (sealedEye(stack) != (release != null) || release != null && release != player.isShiftKeyDown()) {
                player.stopUsingItem();
            }
        }
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity entity, int remaining) {
        if (entity instanceof ServerPlayer player) SEALED_USE.remove(player);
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
        if (entity instanceof ServerPlayer player) {
            Boolean release = SEALED_USE.remove(player);
            if (release != null) {
                if (!sealedEye(stack) || release != player.isShiftKeyDown()) return stack;
                if (release) {
                    D4CCorpseEvents.releaseSeal(player, stack);
                    return stack;
                }
            }
        }
        return finishAbsorbing(stack, entity);
    }

    public static InteractionResultHolder<ItemStack> startAbsorbing(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    public static ItemStack finishAbsorbing(ItemStack stack, LivingEntity entity) {
        if (entity instanceof ServerPlayer player) return D4CCorpseEvents.absorb(player, stack);
        return D4CNpcCustody.absorb(entity, stack) ? ItemStack.EMPTY : stack;
    }

    // one tooltip row per '\n'; effect texts keep the stamina row after one; a row without a text is left out
    private static void addRows(
            List<Component> tooltip, String key, ChatFormatting... style) {
        if (Language.getInstance().has(key)) {
            addRows(tooltip, Component.translatable(key), style);
        }
    }

    static void addRows(
            List<Component> tooltip,
            MutableComponent line,
            ChatFormatting... style) {
        String text = line.getString();
        if (text.indexOf('\n') < 0) {
            tooltip.add(line.withStyle(style));
            return;
        }
        for (String row : text.split("\n")) {
            tooltip.add(Component.literal(row).withStyle(style));
        }
    }
}
