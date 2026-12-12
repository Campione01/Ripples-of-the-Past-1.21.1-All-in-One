package rotp.addons.twoh.client.overwrite;

import com.mojang.blaze3d.platform.InputConstants;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohStands;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/**
 * The next and previous quick-write keys: add-on shortcuts, so unbound by default (the wheel stays the way in). Each
 * press asks the server for the next filled slot, marks only included ({@link QuickPick#cycle}).
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class QuickKeys {
    public static final KeyMapping NEXT = new KeyMapping("key.rotp_twoh.quick_next", KeyConflictContext.IN_GAME,
            InputConstants.UNKNOWN, "key.categories.rotp_twoh");
    public static final KeyMapping PREVIOUS = new KeyMapping("key.rotp_twoh.quick_previous",
            KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.rotp_twoh");

    private QuickKeys() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        int step = 0;
        while (NEXT.consumeClick()) {
            step++;
        }
        while (PREVIOUS.consumeClick()) {
            step--;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (step == 0 || minecraft.player == null || minecraft.screen != null || !TwohStands.isTwoh(minecraft.player)
                || OwState.twohDisabled()) {
            return;
        }
        OwModel.Armed armed = OwState.armed();
        int current = armed != null ? armed.presetSlot() : QuickPick.MARKS_ONLY;
        OwRequests.presetPick(QuickPick.cycle(current, OwState.presets(), step));
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent event) {
            event.register(NEXT);
            event.register(PREVIOUS);
        }
    }
}
