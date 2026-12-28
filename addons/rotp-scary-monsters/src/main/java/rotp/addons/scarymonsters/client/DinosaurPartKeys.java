package rotp.addons.scarymonsters.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.scarymonsters.ChoosePartPayload;
import rotp.addons.scarymonsters.DinosaurParts.Part;
import rotp.addons.scarymonsters.ScaryMonstersAddon;

@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT)
public final class DinosaurPartKeys {
    private static final KeyMapping HEAD = key("key.scary_monsters.cycle_head");
    private static final KeyMapping TORSO = key("key.scary_monsters.cycle_torso");
    private static final KeyMapping TAIL = key("key.scary_monsters.cycle_tail");

    private DinosaurPartKeys() {}

    private static KeyMapping key(String name) {
        return new KeyMapping(name, KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.scary_monsters");
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        cycle(HEAD, Part.HEAD);
        cycle(TORSO, Part.TORSO);
        cycle(TAIL, Part.TAIL);
    }

    private static void cycle(KeyMapping key, Part part) {
        while (key.consumeClick()) {
            var minecraft = Minecraft.getInstance();
            if (minecraft.player != null && minecraft.screen == null && ScaryMonstersAddon.isUser(minecraft.player)) {
                PacketDistributor.sendToServer(new ChoosePartPayload(part, null));
            }
        }
    }

    @EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(HEAD);
            event.register(TORSO);
            event.register(TAIL);
        }
    }
}
