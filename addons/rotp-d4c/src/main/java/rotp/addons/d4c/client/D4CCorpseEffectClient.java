package rotp.addons.d4c.client;

import java.util.List;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CCorpseService;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * The Saint's Corpse effect stands for what the parts held grant (G6-D10; the parts' own instances carry no HUD icon,
 * D4CCorpseService.refresh). It shows neither in the game screen's effect box nor in the inventory's effect list (owner's
 * call, 2026-12-04): the player sees his parts and what they grant on the Saint's Corpse tab, a JoJo menu category of
 * its own (D4CCorpseTab, R775 PFB-4). Nothing of the effects themselves changes.
 */
public final class D4CCorpseEffectClient {
    private D4CCorpseEffectClient() {}

    /** The lines under the corpse's name: the parts' effects with their levels, in the order the player has them. */
    public static List<Component> partLines(Iterable<MobEffectInstance> effects) {
        List<Component> out = new java.util.ArrayList<>();
        for (MobEffectInstance effect : effects) {
            if (!D4CCorpseService.partEffect(effect)) {
                continue;
            }
            MutableComponent line = Component.translatable(effect.getDescriptionId());
            if (effect.getAmplifier() > 0) {
                line.append(" ").append(Component.translatable("enchantment.level." + (effect.getAmplifier() + 1)));
            }
            out.add(line.withStyle(ChatFormatting.GRAY));
        }
        return out;
    }

    @EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void onClientExtensions(RegisterClientExtensionsEvent event) {
            event.registerMobEffect(new IClientMobEffectExtensions() {
                @Override
                public boolean isVisibleInInventory(MobEffectInstance instance) {
                    return false;
                }

                @Override
                public boolean isVisibleInGui(MobEffectInstance instance) {
                    return false;
                }
            }, D4CAddon.SAINTS_CORPSE.get());
        }
    }
}
