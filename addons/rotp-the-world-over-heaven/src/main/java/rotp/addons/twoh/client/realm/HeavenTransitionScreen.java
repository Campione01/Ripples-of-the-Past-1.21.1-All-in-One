package rotp.addons.twoh.client.realm;

import java.util.function.BooleanSupplier;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The screen while the realm or the way back loads (REALM-FX.md 4.2), in place of the dirt or panorama and the loading
 * text: a warm white page, a gold ring turning slowly in the middle, light purple square stars coming out one by one. It
 * stays as long as the load takes, as the vanilla screen does, and tells the realm's state to fade in once it closes.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenTransitionScreen extends ReceivingLevelScreen {
    private static final int WARM_WHITE = 0xFFFFF8EC;
    private static final int LIGHT_PURPLE = 0xC9A7F0;
    private static final int STARS = 48;
    private final long openedAt = System.nanoTime();

    private HeavenTransitionScreen(BooleanSupplier levelReceived, Reason reason) {
        super(levelReceived, reason);
    }

    static ReceivingLevelScreen incoming(BooleanSupplier levelReceived, Reason reason) {
        HeavenRealmState.expectArrival();
        return new HeavenTransitionScreen(levelReceived, reason);
    }

    static ReceivingLevelScreen outgoing(BooleanSupplier levelReceived, Reason reason) {
        HeavenRealmState.expectReturn();
        return new HeavenTransitionScreen(levelReceived, reason);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, WARM_WHITE);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        float seconds = (System.nanoTime() - openedAt) / 1.0E9F;
        int unit = Math.max(1, Math.min(width, height) / 120);
        for (int i = 0; i < STARS; i++) {
            float appear = 0.15F + hash(i, 1) * 2.4F;
            float a = Mth.clamp((seconds - appear) / 0.4F, 0.0F, 1.0F);
            if (a <= 0.0F) continue;
            float twinkle = 0.75F + 0.25F * Mth.sin(seconds * (1.1F + hash(i, 2) * 1.6F) + hash(i, 3) * 6.28F);
            int x = Math.round(hash(i, 4) * (width - unit));
            int y = Math.round(hash(i, 5) * (height - unit));
            int size = hash(i, 6) < 0.3F ? unit * 2 : unit;
            int alpha = Math.round(a * twinkle * 0.8F * 255.0F);
            graphics.fill(x, y, x + size, y + size, alpha << 24 | LIGHT_PURPLE);
        }
        int ring = Math.max(32, Math.min(width, height) / 3);
        graphics.pose().pushPose();
        graphics.pose().translate(width / 2.0F, height / 2.0F, 0.0F);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(seconds * 12.0F));
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(HeavenRealm.TRANSITION_RING, -ring / 2, -ring / 2, ring, ring, 0.0F, 0.0F, 64, 64, 64, 64);
        RenderSystem.disableBlend();
        graphics.pose().popPose();
    }

    private static float hash(int i, int salt) {
        int h = i * 374761393 + salt * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / 16777216.0F;
    }
}
