package rotp.addons.d4c.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CCorpseFinderService;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.network.CorpseFinderRequestPayload;

@EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT)
public final class D4CCorpseFinderKey {
    private static final KeyMapping KEY = new KeyMapping("rotp_d4c.key.corpse_finder",
            KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.rotp_d4c");

    private D4CCorpseFinderKey() {}

    @EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(KEY);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        while (KEY.consumeClick()) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && minecraft.screen == null && available(minecraft)
                    && D4CCorpseFinderService.hasAnyPart(minecraft.player)) {
                PacketDistributor.sendToServer(CorpseFinderRequestPayload.INSTANCE);
            }
        }
    }

    @SubscribeEvent
    public static void showControl(ItemTooltipEvent event) {
        if (D4CSaintCorpse.isCorpse(event.getItemStack()) && available(Minecraft.getInstance())) {
            Component binding = KEY.isUnbound()
                    ? Component.translatable("rotp_d4c.key.unbound") : KEY.getTranslatedKeyMessage();
            event.getToolTip().add(Component.translatable("item.rotp_d4c.saint_corpse.finder_hint", binding)
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    private static boolean available(Minecraft minecraft) {
        var connection = minecraft.getConnection();
        return connection != null && connection.hasChannel(CorpseFinderRequestPayload.TYPE);
    }
}
