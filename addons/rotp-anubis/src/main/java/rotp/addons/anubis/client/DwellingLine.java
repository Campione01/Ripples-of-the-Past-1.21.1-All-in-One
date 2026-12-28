package rotp.addons.anubis.client;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Dwelling;

/**
 * The one line under the name of whatever sword it lives in. Only whoever has drawn it knows: nothing gives an unknown find away.
 * One the world has not seen yet says so too, or the two antique swords of the creative tab would look the same.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class DwellingLine {
    private static final String KEY = "tooltip." + AnubisAddon.MOD_ID + ".dwells";

    private DwellingLine() {}

    @SubscribeEvent
    static void onTooltip(ItemTooltipEvent event) {
        Dwelling dwelling = Dwelling.of(event.getItemStack());
        if (dwelling != null && dwelling.spirit().map(identity -> ClientSword.facts(identity.token()) != null).orElse(true)) {
            event.getToolTip().add(1, Component.translatable(KEY).withStyle(ChatFormatting.GOLD));
        }
    }
}
