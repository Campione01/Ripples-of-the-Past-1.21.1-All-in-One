package rotp.addons.killerqueen.client.btd;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.killerqueen.KillerQueenAddon;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * A player host's HUD (DESIGN-btd.md 4.6): Killer Queen's eye at the top of the screen while it is in him, filling as
 * someone's gaze or stay builds towards a trigger, and once, at the lodge, the title that tells him whose it is. Both
 * sit under the boss bars and the title shrinks to the screen's width.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = KillerQueenAddon.MOD_ID, value = Dist.CLIENT)
public final class BtdHostHudLayer implements LayeredDraw.Layer {
    private static final float ICON = BtdHudPlacement.EYE;

    @SubscribeEvent
    public static void startFrame(RenderGuiEvent.Pre event) {
        BtdHudPlacement.startFrame();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        BtdHudPlacement.bossBar(event.getY());
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui) {
            return;
        }
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        int bossBars = BtdHudPlacement.bossBarsBottom();
        if (BtdLook.hostLodged()) {
            eye(graphics, BtdHudPlacement.eyeTop(bossBars));
        }
        identity(graphics, minecraft.font, partialTick, bossBars);
    }

    private static void eye(GuiGraphics graphics, float top) {
        float cx = graphics.guiWidth() / 2.0F;
        BtdScreen.image(graphics, BtdScreen.EYE_MARK, cx, top + ICON / 2.0F, ICON, ICON, 0.0F,
                0.55F, 0.45F, 0.6F, 0.8F);
        float progress = Mth.clamp(BtdLook.hostProgress(), 0.0F, 1.0F);
        if (progress > 0.0F) {
            // the lower part of the eye in full colour, as high as the gaze or the stay has come
            float filled = ICON * progress;
            BtdScreen.image(graphics, BtdScreen.EYE_MARK, 0.0F, 1.0F - progress, 1.0F, 1.0F,
                    cx, top + ICON - filled / 2.0F, ICON, filled, 0.0F, 1.0F, 0.45F, 0.85F, 1.0F);
        }
    }

    private static void identity(GuiGraphics graphics, Font font, float partialTick, int bossBars) {
        float age = BtdLook.identityAge(partialTick);
        String name = BtdLook.identityName();
        if (age < 0.0F || name == null) {
            return;
        }
        float alpha = Math.min(BtdScreen.ramp(age, 0.0F, 0.12F), 1.0F - BtdScreen.ramp(age, 0.8F, 1.0F));
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        if (a < 8) {
            return;
        }
        Component title = Component.translatable("rotp_zkq.bites_the_dust.client.identity", name);
        float scale = BtdHudPlacement.identityScale(font.width(title), graphics.guiWidth());
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(graphics.guiWidth() / 2.0F, BtdHudPlacement.identityTop(graphics.guiHeight(), bossBars),
                BtdScreen.DEPTH);
        pose.scale(scale, scale, 1.0F);
        graphics.drawString(font, title, -font.width(title) / 2, 0, (a << 24) | 0xF2B8FF, true);
        pose.popPose();
        graphics.flush();
    }
}
