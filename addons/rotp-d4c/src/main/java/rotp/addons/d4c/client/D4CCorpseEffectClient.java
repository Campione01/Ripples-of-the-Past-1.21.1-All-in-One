package rotp.addons.d4c.client;

import java.util.List;

import rotp.addons.d4c.D4CAddon;
import rotp.core.api.power.NativeGifts;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * The Saint's Corpse effect stands for what the parts held grant (G6-D10). It shows neither in the game screen's effect box nor in the inventory's effect list (owner's
 * call, 2026-12-04): the player sees his parts and what they grant on the Saint's Corpse tab, a JoJo menu category of
 * its own (D4CCorpseTab, R775 PFB-4). Nothing of the effects themselves changes.
 */
public final class D4CCorpseEffectClient {
    private D4CCorpseEffectClient() {}

    /** The lines under the corpse's name: what Love Train gives while it runs (D4CCorpseService), in the game's words for it. */
    public static List<Component> partLines(Player player) {
        List<Component> out = new java.util.ArrayList<>();
        if (player.hasEffect(D4CAddon.LOVE_TRAIN)) {
            if (NativeGifts.seesInTheDark(player)) {
                out.add(line(MobEffects.NIGHT_VISION));
            }
            out.add(line(MobEffects.MOVEMENT_SPEED));
            out.add(line(MobEffects.FIRE_RESISTANCE));
        }
        return out;
    }

    private static Component line(Holder<MobEffect> named) {
        return Component.translatable(named.value().getDescriptionId()).withStyle(ChatFormatting.GRAY);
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
