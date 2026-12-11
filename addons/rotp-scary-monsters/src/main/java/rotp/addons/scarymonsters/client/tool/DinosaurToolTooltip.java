package rotp.addons.scarymonsters.client.tool;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.tool.DinosaurToolRules;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.addons.scarymonsters.tool.DinosaurizedNames;
import rotp.addons.scarymonsters.tool.ToolKind;

/**
 * The tooltip of a dinosaurized item (design 6.2): "[Dinosaurized]" right under the name, then grey lines for what
 * the attribute block does not show. Efficiency, damage and defence are attributes, which vanilla lists itself.
 */
@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT)
public final class DinosaurToolTooltip {
    public static final String TAG_KEY = "scary_monsters.dinosaurized.tag";
    public static final String DURABILITY_KEY = "scary_monsters.dinosaurized.durability";
    public static final String KILLS_KEY = "scary_monsters.dinosaurized.kills";
    public static final String RANGED_KEY = "scary_monsters.dinosaurized.ranged";

    private DinosaurToolTooltip() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        var tool = DinosaurTools.get(stack);
        if (tool == null) return;
        insert(event.getToolTip(), DinosaurTools.baseMax(stack), stack.getMaxDamage(), tool.kills(),
                DinosaurToolRules.kinds(stack).contains(ToolKind.RANGED), DinosaurTools.tuning());
    }

    /** The tooltip lines after the name (index 0), in the order of the approved sheet 02-tooltip. */
    public static void insert(List<Component> tooltip, int baseMax, int maxDamage, int kills, boolean ranged,
            DinosaurTools.Tuning tuning) {
        if (tooltip.isEmpty()) return;
        int at = 1;
        tooltip.add(at++, Component.translatable(TAG_KEY).withColor(DinosaurizedNames.PREFIX_RGB));
        tooltip.add(at++, Component.translatable(DURABILITY_KEY, percent(tuning.durability()), baseMax, maxDamage)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(at++, Component.translatable(KILLS_KEY, kills).withStyle(ChatFormatting.GRAY));
        // not an attribute, so vanilla's attribute block cannot show it
        if (ranged) tooltip.add(at, Component.translatable(RANGED_KEY, percent(tuning.damage())).withStyle(ChatFormatting.GRAY));
    }

    /** A bonus fraction as vanilla writes attribute numbers (0.25 -> "25", 0.125 -> "12.5"). */
    public static String percent(double fraction) {
        return ItemAttributeModifiers.ATTRIBUTE_MODIFIER_FORMAT.format(fraction * 100.0D);
    }
}
