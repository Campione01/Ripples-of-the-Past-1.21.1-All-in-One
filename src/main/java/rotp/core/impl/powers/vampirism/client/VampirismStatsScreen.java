package rotp.core.impl.powers.vampirism.client;

import rotp.core.client.ui.utils.CjkText;
import java.util.List;
import java.util.Locale;

import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_power.AbilityBars;
import rotp.core.client.ui.hud_power.BarLook;
import rotp.core.client.ui.hud_power.BarSprites;
import rotp.core.client.ui.hud_power.Bars;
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
    private static final int CLASSIC_BAR_X = 14;
    /** From the blood number's top to the bar's: in the R775 look 5 px of air between the digits and the bar's rim. */
    private static final int CLASSIC_NUMBER_RISE = 11;
    private static final int NUMBER_RISE = 13;

    private final BarLook bloodLook = new BarLook(BarSprites.Kind.VAMPIRE);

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
        PaperKit.text(gui, font, bloodText, classic ? windowX + CLASSIC_BAR_X : x,
                barY - (classic ? CLASSIC_NUMBER_RISE : NUMBER_RISE), PaperKit.INK);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (classic) {
            Bars.renderHorizontalBar(gui.pose(), windowX + CLASSIC_BAR_X, barY, bloodRatio, Bars.BAR_HORIZONTAL_FILL, VampirismPowerType.COLOR, 1.0F);
        }
        else {
            AbilityBars.render(gui.pose(), x + BarSprites.BIG_LEFT, barY, BarSprites.Shaft.VAMPIRE_PAGE, bloodLook.fill(bloodRatio));
        }

        int textY = barY + 20;
        textY = drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.full_power",
                statusText(data.isVampireAtFullPower())), x, textY, contentWidth, PaperKit.INK);
        textY = drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.high_blood",
                statusText(data.isHighOnBlood(localPlayer))), x, textY + 3, contentWidth, PaperKit.INK);
        textY = drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.curing_stage",
                data.getCuringStage(localPlayer)), x, textY + 3, contentWidth, PaperKit.INK);
        textY = drawWrapped(gui, hamonUserLine(statusText(data.isVampireHamonUser()), data.getPrevHamonCharacter()),
                x, textY + 3, contentWidth, PaperKit.INK);
        drawWrapped(gui, Component.translatable("jojo_ripples.vampirism.stats.backbone",
                backboneSeconds(data.getBackboneTicks())), x, textY + 5, contentWidth, PaperKit.INK_SOFT);
    }

    /** The backbone counter runs in game ticks; the screen shows seconds. */
    public static String backboneSeconds(int ticks) {
        return String.format(Locale.ROOT, "%.1f", Math.max(ticks, 0) / 20.0F);
    }

    /** Whether he uses Hamon, and in brackets the character whose technique he had; {@code character} is empty for none. */
    public static Component hamonUserLine(Component status, String character) {
        return character.isEmpty() ? Component.translatable("jojo_ripples.vampirism.stats.hamon_user.unnamed", status)
                : Component.translatable("jojo_ripples.vampirism.stats.hamon_user", status, character);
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
