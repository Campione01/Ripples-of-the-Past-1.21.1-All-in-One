package rotp.addons.tusk.client;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import rotp.addons.tusk.TuskAddon;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;

/**
 * 0.8.0 ActSelectionKeys: an unbound "hold to select ACT" key opens the ACT wheel while held; the wheel the Select Act
 * ability opens stays up while the key that used the ability is held.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class ActSelectionKeys {
    public static final KeyMapping SELECT = new KeyMapping("key.rotp_t.select_act", KeyConflictContext.IN_GAME,
            InputConstants.UNKNOWN, "key.categories.rotp_t");
    private static boolean wasDown;

    private ActSelectionKeys() {}

    /** The key as it physically is (screens do not let key mappings see their keys). */
    public static boolean physicalDown(@Nullable KeyMapping binding) {
        if (binding == null || binding.isUnbound()) {
            return false;
        }
        long window = Minecraft.getInstance().getWindow().getWindow();
        InputConstants.Key key = binding.getKey();
        return switch (key.getType()) {
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case KEYSYM -> InputConstants.isKeyDown(window, key.getValue());
            case SCANCODE -> scancodeDown(window, key.getValue());
        };
    }

    private static boolean scancodeDown(long window, int scancode) {
        for (int code = 32; code <= 348; code++) {
            if (GLFW.glfwGetKeyScancode(code) == scancode) {
                return InputConstants.isKeyDown(window, code);
            }
        }
        return false;
    }

    /**
     * The wheel is for a living Tusk user who can use his power. At Resolve 0 it opens too, to show what unlocks each
     * ACT; choosing stays gated by the evolution.
     */
    public static boolean available() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.isAlive() || player.isSpectator() || !TuskAddon.isTuskUser(player)) {
            return false;
        }
        StandPower power = StandPower.get(player);
        return power != null && power.canUsePower();
    }

    /** The key that used Select Act and is still held: this key, the special-ability use key, or the use button. */
    @Nullable
    public static KeyMapping heldTrigger() {
        Minecraft minecraft = Minecraft.getInstance();
        if (physicalDown(SELECT)) {
            return SELECT;
        }
        KeyMapping useSpecial = ModStands.USE_SPECIAL.toClientKeybind();
        if (physicalDown(useSpecial)) {
            return useSpecial;
        }
        return physicalDown(minecraft.options.keyUse) ? minecraft.options.keyUse : null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean down = minecraft.player != null && physicalDown(SELECT);
        if (down && !wasDown && minecraft.screen == null && available()) {
            minecraft.setScreen(new ChangeActScreen(SELECT));
        }
        wasDown = down;
    }

    @EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent event) {
            event.register(SELECT);
        }
    }
}
