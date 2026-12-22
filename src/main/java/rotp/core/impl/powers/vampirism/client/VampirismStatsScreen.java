package rotp.core.impl.powers.vampirism.client;

import rotp.core.client.ui.utils.CjkText;
import java.util.List;
import java.util.Locale;

import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_power.BarLook;
import rotp.core.client.ui.hud_power.Bars;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.hud_power.SteelBars;
import rotp.core.client.ui.screen_jojomenu.PlaceholderScreen;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismPowerType;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * A vampire's state on the JoJo menu's plain paper: the blood as the HUD's own blood bar, its numbers above it, and the
 * rest in the paper's ink.
 */
public class VampirismStatsScreen extends PlaceholderScreen {
    private static final ResourceLocation WINDOW = JojoMod.resLoc("textures/gui/paper_style/empty3.png");
    private static final int BAR_X = 14;
    /** The new look's bar, its socket on the text's left edge; its label stands right of the icon, over the fill. */
    private static final int STEEL_BAR_X = 34;
    private static final int STEEL_LABEL_X = STEEL_BAR_X + SteelBars.FILL_START;

    public VampirismStatsScreen(Component title, TabCategory category, Tab tab) {
        super(title, category, tab, WINDOW);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
        Player localPlayer = Minecraft.getInstance().player;
        if (localPlayer == null) {
            return;
        }
        VampirismData data = PlayerPower.getPowerData(localPlayer, ModPlayerPowers.VAMPIRISM).orElse(null);

        int windowX = getWindowX(this);
        int x = windowX + 18;
        int y = getWindowY(this) + 20;
        int contentWidth = getWindowWidth() - 36;

        Component title = Component.translatable("jojo_ripples.vampirism.stats.tab");
        PaperKit.text(gui, font, title, windowX + (getWindowWidth() - font.width(title)) / 2, y, PaperKit.INK);
        if (data == null) {
            return;
        }

        float currentBlood = data.getBloodLevel();
        float maxBlood = data.getMaxBlood(localPlayer);
        float bloodRatio = maxBlood > 0.0F ? Mth.clamp(currentBlood / maxBlood, 0.0F, 1.0F) : 0.0F;
        Component bloodText = Component.translatable("jojo_ripples.vampirism.stats.blood",
                String.format(Locale.ROOT, "%.1f / %.1f", currentBlood, maxBlood));
        int barY = y + 30;
        boolean classic = UiLook.classic();
        PaperKit.text(gui, font, bloodText, windowX + (classic ? BAR_X : STEEL_LABEL_X), barY - 11, PaperKit.INK);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (classic) {
            Bars.renderHorizontalBar(gui.pose(), windowX + BAR_X, barY, bloodRatio, Bars.BAR_HORIZONTAL_FILL, VampirismPowerType.COLOR, 1.0F);
        }
        else {
            int barX = windowX + STEEL_BAR_X;
            SteelBars.renderStyled(gui.pose(), barX, barY, new BarLook(SteelBars.VAMPIRE, bloodRatio)
                    .mark(BarLook.Mark.VAMPIRE_PIN).jewel(data.isHighOnBlood(localPlayer)));
            SteelBars.renderSocket(gui.pose(), barX, barY, SteelBars.Socket.NORMAL, 0, PowerHud.VampireEnergy.ICON,
                    SteelBars.iconTint(bloodRatio, false), SteelBars.Crossbar.NONE);
        }

        int textY = barY + 20;
        textY = drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.full_power",
                statusText(data.isVampireAtFullPower())), x, textY, contentWidth, PaperKit.INK);
        textY = drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.high_blood",
                statusText(data.isHighOnBlood(localPlayer))), x, textY + 3, contentWidth, PaperKit.INK);
        textY = drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.curing_stage",
                data.getCuringStage(localPlayer)), x, textY + 3, contentWidth, PaperKit.INK);
        textY = drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.hamon_user",
                statusText(data.isVampireHamonUser()), data.getPrevHamonCharacter()),
                x, textY + 3, contentWidth, PaperKit.INK);
        drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.backbone",
                backboneSeconds(data.getBackboneTicks())), x, textY + 5, contentWidth, PaperKit.INK_SOFT);
    }

    /** The backbone counter runs in game ticks; the screen shows seconds. */
    public static String backboneSeconds(int ticks) {
        return String.format(Locale.ROOT, "%.1f", Math.max(ticks, 0) / 20.0F);
    }

    private Component statusText(boolean value) {
        return Component.translatable(value ? "options.on" : "options.off");
    }

    private int drawWrapped(GuiGraphics gui, Component text, int x, int y, int width, int color) {
        List<FormattedCharSequence> lines = CjkText.split(font, text, width);
        for (FormattedCharSequence line : lines) {
            gui.drawString(font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }
}
