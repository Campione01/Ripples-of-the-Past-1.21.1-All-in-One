package rotp.addons.sbrextras.client;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.bear.BearFeature;
import rotp.addons.sbrextras.cigarettes.CigaretteItem;
import rotp.addons.sbrextras.cigarettes.CigarettePackItem;
import rotp.addons.sbrextras.cigarettes.CigarettesFeature;
import rotp.addons.sbrextras.explosives.ExtrasComponents;
import rotp.addons.sbrextras.explosives.ExtrasItems;
import rotp.addons.sbrextras.guns.GunEnchantments;
import rotp.addons.sbrextras.guns.GunItem;
import rotp.addons.sbrextras.guns.GunKind;
import rotp.addons.sbrextras.plate.NumberPlate;
import rotp.addons.sbrextras.plate.PlateFeature;
import rotp.core.client.input.controlscheme.VariationKeyName;

/** Item hover text for the add-on's items. Settings stay off item text; an item only leaves out what it cannot offer. */
@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class ExtrasTooltips {
    private static final String VILLAGER_CAMP_MAP = "filled_map.rotp_sbr_extras.villager_camp";

    private ExtrasTooltips() {}

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        List<Component> lines = event.getToolTip();
        Minecraft mc = Minecraft.getInstance();
        if (stack.getItem() instanceof GunItem gun) {
            gun(stack, gun, lines, mc);
        }
        else if (stack.is(Items.ENCHANTED_BOOK)) {
            EnchantmentHelper.getEnchantmentsForCrafting(stack).keySet().forEach(enchantment -> enchantmentHint(enchantment, lines));
        }
        else if (stack.is(ExtrasItems.EXPLOSIVE.get())) {
            lines.add(gray("tooltip.rotp_sbr_extras.explosive"));
        }
        else if (stack.is(ExtrasItems.KAMIKAZE_BELT.get())) {
            belt(stack, lines, mc);
        }
        else if (stack.is(ExtrasItems.DETONATOR.get())) {
            var detonator = stack.getOrDefault(ExtrasComponents.ITEM_DETONATOR.get(), ExtrasComponents.Detonator.IDLE);
            lines.add(Component.translatable("tooltip.rotp_sbr_extras.detonator_delay", seconds(detonator.delay()))
                    .withStyle(ChatFormatting.GRAY));
            lines.add(gray("tooltip.rotp_sbr_extras.detonator_link"));
        }
        else if (stack.is(CigarettesFeature.CIGARETTE.get())) {
            if (CigaretteItem.isLit(stack)) {
                lines.add(Component.translatable("item.rotp_sbr_extras.cigarette.burn", CigaretteItem.burn(stack),
                        CigaretteItem.MAX_BURN).withStyle(ChatFormatting.GRAY));
                lines.add(gray("item.rotp_sbr_extras.cigarette.air"));
            }
            else {
                lines.add(gray("item.rotp_sbr_extras.cigarette.use"));
            }
        }
        else if (stack.is(CigarettesFeature.PACK.get())) {
            lines.add(Component.translatable("item.rotp_sbr_extras.cigarette_pack.count", CigarettePackItem.count(stack),
                    CigarettePackItem.CAPACITY).withStyle(ChatFormatting.GRAY));
            lines.add(gray("item.rotp_sbr_extras.cigarette_pack.use"));
        }
        else if (stack.is(BearFeature.KUMA_CHAN.get())) {
            lines.add(gray("tooltip.rotp_sbr_extras.kuma_chan.sleep"));
        }
        else if (stack.is(PlateFeature.ITEM.get())) {
            lines.add(Component.translatable("tooltip.rotp_sbr_extras.number_plate", NumberPlate.get(stack).number())
                    .withStyle(ChatFormatting.GRAY));
            lines.add(gray("tooltip.rotp_sbr_extras.number_plate.use"));
        }
        else if (stack.is(Items.FILLED_MAP) && stack.get(DataComponents.ITEM_NAME) instanceof Component name
                && name.getContents() instanceof TranslatableContents translation
                && VILLAGER_CAMP_MAP.equals(translation.getKey())) {
            lines.add(gray("rotp_sbr_extras.camp.exploration"));
        }
    }

    private static void gun(ItemStack stack, GunItem gun, List<Component> lines, Minecraft mc) {
        lines.add(Component.translatable("item.rotp_sbr_extras.gun.ammo", gun.ammo(stack), gun.capacity())
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.rotp_sbr_extras.gun.reload_hint", VariationKeyName.get(),
                mc.options.keyUse.getTranslatedKeyMessage()).withStyle(ChatFormatting.DARK_GRAY));
        if (gun.kind() == GunKind.REVOLVER) {
            lines.add(Component.translatable("item.rotp_sbr_extras.gun.alternate_hint", VariationKeyName.get(),
                    mc.options.keyAttack.getTranslatedKeyMessage()).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static void enchantmentHint(Holder<Enchantment> enchantment, List<Component> lines) {
        String key = enchantment.is(GunEnchantments.DEADEYE) ? "item.rotp_sbr_extras.gun.deadeye_hint"
                : enchantment.is(GunEnchantments.KICKBACK) ? "item.rotp_sbr_extras.gun.kickback_hint"
                : enchantment.is(GunEnchantments.FAST_RELOAD) ? "item.rotp_sbr_extras.gun.fast_reload_hint" : null;
        if (key != null) {
            lines.add(gray(key));
        }
    }

    private static void belt(ItemStack stack, List<Component> lines, Minecraft mc) {
        lines.add(gray("tooltip.rotp_sbr_extras.kamikaze_belt"));
        var charge = stack.get(ExtrasComponents.ITEM_DETONATIVE.get());
        if (charge != null && charge.uuid().isPresent() && carriesDetonator(mc, charge.uuid())) {
            lines.add(Component.translatable("tooltip.rotp_sbr_extras.detonative_is_rigged").withStyle(ChatFormatting.RED));
        }
        if (ModList.get().isLoaded("scary_monsters")) {
            lines.add(gray("tooltip.rotp_sbr_extras.minion_belt"));
        }
    }

    private static boolean carriesDetonator(Minecraft mc, Optional<UUID> link) {
        if (mc.player == null) {
            return false;
        }
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack item = inventory.getItem(i);
            var detonator = item.get(ExtrasComponents.ITEM_DETONATOR.get());
            if (item.is(ExtrasItems.DETONATOR.get()) && detonator != null && detonator.uuid().equals(link)) {
                return true;
            }
        }
        return false;
    }

    private static String seconds(int ticks) {
        String text = String.format(Locale.ROOT, "%.1f", ticks / 20.0);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    private static MutableComponent gray(String key) {
        return Component.translatable(key).withStyle(ChatFormatting.GRAY);
    }
}
