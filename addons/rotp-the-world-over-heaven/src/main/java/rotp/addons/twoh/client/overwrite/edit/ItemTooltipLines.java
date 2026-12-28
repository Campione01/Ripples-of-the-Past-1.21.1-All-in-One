package rotp.addons.twoh.client.overwrite.edit;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.OptionalText;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.overwrite.ItemProperties;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * The lines a granted stack shows (canon brief 9), wherever its tooltip is drawn and on the Truth Page's Held item tab:
 * "While held: 7:30 left" or "permanent", "When eaten: 0:30", each effect with its level in its category's colour,
 * "Extra durability +1250", "Never consumed". The two TWOH components are read through the backend's accessors; the
 * extra durability from the vanilla component against the item's own maximum.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class ItemTooltipLines {
    private ItemTooltipLines() {}

    /** Minutes and seconds, as "7:30". */
    public static String clock(int seconds) {
        int s = Math.max(0, seconds);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    /** The heading of a held grant: what is left of its time, or permanent. */
    public static String auraKey(int remainingTicks) {
        return remainingTicks < 0 ? "tooltip.rotp_twoh.item_aura.permanent" : "tooltip.rotp_twoh.item_aura.left";
    }

    /** The heading of an eaten grant: how long it lasts, or permanent. */
    public static String mealKey(int ticks) {
        return ticks < 0 ? "tooltip.rotp_twoh.item_meal.permanent" : "tooltip.rotp_twoh.item_meal";
    }

    @Nullable
    private static Holder<MobEffect> effect(ResourceLocation id) {
        return BuiltInRegistries.MOB_EFFECT.getHolder(ResourceKey.create(Registries.MOB_EFFECT, id)).orElse(null);
    }

    private static Component effectLine(ResourceLocation id, int level) {
        Holder<MobEffect> h = effect(id);
        MutableComponent name = h != null ? h.value().getDisplayName().copy()
                : Component.literal(OwText.words(id.toString()));
        if (level > 1) {
            name.append(" ").append(Component.translatableWithFallback("enchantment.level." + level,
                    Integer.toString(level)));
        }
        Component line = Component.literal("  ").append(name);
        return h != null ? line.copy().withStyle(h.value().getCategory().getTooltipFormatting()) : line;
    }

    private static void grant(List<Component> out, Component heading, List<OwItems.Effect> effects) {
        OptionalText.add(out, heading.copy().withStyle(ChatFormatting.GRAY));
        for (OwItems.Effect e : effects) {
            out.add(effectLine(e.effect(), e.level()));
        }
    }

    /** A held stack's properties as the page knows them. */
    public static List<Component> grantLines(OwItems.Props p, boolean extra) {
        List<Component> out = new ArrayList<>();
        if (p.aura() != null) {
            int left = p.aura().permanent() ? -1 : p.aura().remainingTicks() / 20;
            grant(out, Component.translatable(auraKey(left), clock(left)), p.aura().effects());
        }
        if (p.meal() != null) {
            grant(out, Component.translatable(mealKey(p.meal().ticks()), clock(p.meal().ticks() / 20)),
                    p.meal().effects());
        }
        if (extra && p.extraDurability() > 0) {
            OptionalText.add(out, Component.translatable("tooltip.rotp_twoh.extra_durability", p.extraDurability())
                    .withStyle(ChatFormatting.GRAY));
        }
        if (p.neverConsumed()) {
            OptionalText.add(out, Component.translatable("tooltip.rotp_twoh.never_consumed").withStyle(ChatFormatting.GOLD));
        }
        return out;
    }

    /**
     * A stack's lines, read from the stack itself: the backend exposes never consumed on the stack (ItemProperties);
     * its grants have no stack accessor until their executor is wired (the main line's v2 handoff), so the page's
     * snapshot (lines(Props)) is where they show.
     */
    public static List<Component> lines(ItemStack stack) {
        List<Component> out = new ArrayList<>();
        int extra = extraDurability(stack.getMaxDamage(), stack.getItem().getDefaultInstance().getMaxDamage());
        if (extra > 0) {
            OptionalText.add(out, Component.translatable("tooltip.rotp_twoh.extra_durability", extra)
                    .withStyle(ChatFormatting.GRAY));
        }
        if (ItemProperties.neverConsumed(stack)) {
            OptionalText.add(out, Component.translatable("tooltip.rotp_twoh.never_consumed").withStyle(ChatFormatting.GOLD));
        }
        return out;
    }

    /** What the stack's maximum durability has above the item's own (the vanilla component), never below 0. */
    public static int extraDurability(int stackMax, int itemMax) {
        return itemMax > 0 ? Math.max(0, stackMax - itemMax) : 0;
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        List<Component> lines = lines(event.getItemStack());
        if (!lines.isEmpty()) {
            List<Component> tooltip = event.getToolTip();
            tooltip.addAll(Math.min(1, tooltip.size()), lines);
        }
    }
}
