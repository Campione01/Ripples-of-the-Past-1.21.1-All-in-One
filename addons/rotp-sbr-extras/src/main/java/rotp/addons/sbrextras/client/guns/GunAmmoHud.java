package rotp.addons.sbrextras.client.guns;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.guns.GunItem;
import rotp.addons.sbrextras.guns.GunState;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_layout.Placement;

/** The rounds left in each held gun, grey while it is being reloaded, beside the hotbar on the main arm's side. */
@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class GunAmmoHud {
    public static final String ID = "rotp_sbr_extras:gun_ammo";

    private GunAmmoHud() {}

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ExtrasAddon.id("gun_ammo"), GunAmmoHud::render);
        HudLayout.register(HudSpec.builder(ID, ExtrasAddon.MOD_ID)
                .anchor(HudAnchor.outward(HudRef.HOTBAR_MAIN)).stack(HudStack.HOTBAR_MAIN_SIDE, HudTier.PERSISTENT)
                .tags("any")
                .box(frame -> box(frame.width(), frame.height(), frame.mainArmRight(), frame::textWidth,
                        frame.lineHeight(), shownOrSample()))
                .visible(() -> !lines(Minecraft.getInstance().player).isEmpty())
                .relevant(() -> !lines(Minecraft.getInstance().player).isEmpty())
                .preview((graphics, frame, box) -> draw(graphics, Minecraft.getInstance().font, shownOrSample(), box))
                .build());
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator()) {
            return;
        }
        List<Component> lines = lines(mc.player);
        if (lines.isEmpty()) {
            return;
        }
        HudBox box = box(graphics.guiWidth(), graphics.guiHeight(), mc.player.getMainArm() == HumanoidArm.RIGHT,
                mc.font::width, mc.font.lineHeight, lines);
        try (Placement p = HudLayout.place(graphics, ID, box)) {
            if (p.shown()) {
                draw(graphics, mc.font, lines, box);
            }
        }
    }

    /** The main hand's gun first, then the off hand's. */
    static List<Component> lines(Player player) {
        if (player == null) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>(2);
        for (ItemStack stack : List.of(player.getMainHandItem(), player.getOffhandItem())) {
            if (stack.getItem() instanceof GunItem gun) {
                lines.add(line(gun.ammo(stack), gun.capacity(), GunState.of(stack).reloading()));
            }
        }
        return lines;
    }

    private static Component line(int ammo, int capacity, boolean reloading) {
        return Component.translatable("item.rotp_sbr_extras.gun.ammo", ammo, capacity)
                .withColor(reloading ? 0xC0C0C0 : ammo == 0 ? 0xFF6A5A : 0xFFFFFF);
    }

    private static List<Component> shownOrSample() {
        List<Component> lines = lines(Minecraft.getInstance().player);
        return lines.isEmpty() ? List.of(Component.translatable("item.rotp_sbr_extras.gun.ammo", 4, 6)) : lines;
    }

    static HudBox box(int guiWidth, int guiHeight, boolean mainArmRight, ToIntFunction<Component> width,
            int lineHeight, List<Component> lines) {
        int w = 0;
        for (Component line : lines) {
            w = Math.max(w, width.applyAsInt(line));
        }
        return new HudBox(GunAmmoReadout.x(guiWidth, w, mainArmRight),
                GunAmmoReadout.y(guiHeight, lines.size(), lineHeight), w,
                GunAmmoReadout.height(lines.size(), lineHeight));
    }

    private static void draw(GuiGraphics graphics, Font font, List<Component> lines, HudBox box) {
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(font, lines.get(i), box.x(), box.y() + i * GunAmmoReadout.LINE, 0xFFFFFFFF, true);
        }
    }
}
