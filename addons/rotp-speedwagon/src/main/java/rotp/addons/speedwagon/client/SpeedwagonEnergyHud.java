package rotp.addons.speedwagon.client;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_power.AbilityBars;
import rotp.core.client.ui.hud_power.BarLook;
import rotp.core.client.ui.hud_power.BarMotion;
import rotp.core.client.ui.hud_power.BarReadout;
import rotp.core.client.ui.hud_power.BarSprites;
import rotp.core.client.ui.hud_power.Bars;
import rotp.core.client.ui.hud_power.HeldEnergy;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.powersystem.playerpower.PlayerPower;

import rotp.addons.speedwagon.SpeedwagonAddon;
import rotp.addons.speedwagon.power.SpeedwagonData;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Speedwagon's energy as an element of the core's HUD layout, in the row of the core's energy bars: the core's slim bar
 * with its number (BarReadout) at the end. The classic look is 1.16's: the core's own energy bar, white, with no icon, name
 * or number, as for every power without a bar of its own.
 */
public final class SpeedwagonEnergyHud
        implements LayeredDraw.Layer {
    public static final String ID = "rotp_sp:speedwagon_energy";
    private static final BarLook LOOK = new BarLook(BarSprites.Kind.SPIN);
    private static final int CLASSIC_COLOR = 0xFFFFFF;
    /** The widest number for the most energy. */
    static final Component NUMBER_SAMPLE = Component.literal("0000/0000");
    // what the energy did over the last ticks: the number of a full, still bar fades out
    private static final BarMotion MOTION = new BarMotion();
    // never ticked: the layout editor's number, shown unless the bar numbers are off
    private static final BarMotion PREVIEW_MOTION = new BarMotion();

    /**
     * The bar at its default place on a screen {@code screenWidth} GUI units wide, with its number, {@code numberWidth} wide,
     * unless the bar numbers are off (0).
     */
    static HudBox box(int numberWidth, int screenWidth) {
        if (UiLook.classic()) {
            return classicBox();
        }
        HudBox bar = CoreHudLayout.slimBar(CoreHudLayout.BAR_X, rowY(), screenWidth);
        return numberWidth > 0 ? bar.union(numberBox(numberWidth, screenWidth)) : bar;
    }

    private static HudBox numberBox(int numberWidth, int screenWidth) {
        return CoreHudLayout.slimReadout(CoreHudLayout.BAR_X, rowY(), numberWidth, screenWidth);
    }

    /** The core's energy row in either look: the first, or the one under the stamina bar while that shows. */
    private static int rowY() {
        PowerHud.AbilityHud hud = PowerHud.abilityHUDInstance;
        return hud != null ? hud.energyRowY() : CoreHudLayout.energyY(UiLook.classic(), false);
    }

    private static HudBox classicBox() {
        return new HudBox(CoreHudLayout.BAR_X + 8, rowY(),
                CoreHudLayout.CLASSIC_BAR_LENGTH, CoreHudLayout.CLASSIC_BAR_HEIGHT);
    }

    /** The number's room: the sample's width, none while the player turned the bar numbers off. */
    static int numberWidth(int sampleWidth) {
        return BarReadout.visibility() == BarReadout.Visibility.OFF ? 0 : sampleWidth;
    }

    static boolean shown() {
        Minecraft minecraft = Minecraft.getInstance();
        return !minecraft.options.hideGui && chosenData(minecraft) != null;
    }

    /** The small bar for while another held power is the chosen one; white in the classic look as the big one. */
    static HeldEnergy held() {
        return new HeldEnergy(SpeedwagonAddon.SPEEDWAGON, BarSprites.Kind.SPIN, BarSprites.ROUND_SPEEDWAGON,
                null, null, CLASSIC_COLOR,
                player -> PlayerPower.getPowerData(player, SpeedwagonAddon.SPEEDWAGON)
                        .map(SpeedwagonData::getEnergy).orElse(0.0F),
                player -> SpeedwagonData.MAX_ENERGY);
    }

    static void preview(GuiGraphics graphics) {
        draw(graphics, Minecraft.getInstance().font, 0.7F * SpeedwagonData.MAX_ENERGY, PREVIEW_MOTION);
    }

    @Override
    public void render(
            GuiGraphics graphics,
            DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui) {
            return;
        }
        SpeedwagonData data = chosenData(minecraft);
        if (data == null) {
            return;
        }

        Font font = minecraft.font;
        try (Placement p = HudLayout.place(graphics, ID,
                box(numberWidth(font.width(NUMBER_SAMPLE)), graphics.guiWidth()))) {
            if (!p.shown()) {
                return;
            }
            draw(graphics, font, data.getEnergy(), MOTION);
        }
    }

    private static void draw(
            GuiGraphics graphics,
            Font font,
            float energy,
            BarMotion motion) {
        float max = SpeedwagonData.MAX_ENERGY;
        float share = Mth.clamp(energy / max, 0.0F, 1.0F);
        if (UiLook.classic()) {
            drawClassic(graphics, share);
            return;
        }
        int screenWidth = graphics.guiWidth();
        AbilityBars.render(graphics.pose(), CoreHudLayout.BAR_X + CoreHudLayout.SHAFT_X, rowY(),
                BarSprites.wide(screenWidth), LOOK.fill(share));
        int alpha = BarReadout.alpha(BarReadout.visibility(), energy >= max, motion.stillTicks());
        BarReadout.Tone tone = BarReadout.tone(false, false, energy, max);
        HudBox number = numberBox(0, screenWidth);
        BarReadout.render(graphics, font, number.x(), number.y(), tone, energy, max, alpha);
    }

    private static void drawClassic(GuiGraphics graphics, float share) {
        HudBox bar = classicBox();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Bars.renderHorizontalBar(graphics.pose(), bar.x(), bar.y(), share, CLASSIC_COLOR, 1.0F);
        RenderSystem.disableBlend();
    }

    // the powers' big bars share one place: the chosen power's stands there
    private static SpeedwagonData chosenData(Minecraft minecraft) {
        SpeedwagonData data = data(minecraft);
        return data != null && PlayerPower.get(minecraft.player).getPowerType()
                == SpeedwagonAddon.SPEEDWAGON.get() ? data : null;
    }

    private static SpeedwagonData data(Minecraft minecraft) {
        if (minecraft.player == null) {
            return null;
        }
        return PlayerPower.getPowerData(
                minecraft.player, SpeedwagonAddon.SPEEDWAGON)
                .orElse(null);
    }

    /** Moves the number's motion on, once per unpaused client tick. */
    @EventBusSubscriber(
            modid = SpeedwagonAddon.MOD_ID,
            value = Dist.CLIENT,
            bus = EventBusSubscriber.Bus.GAME)
    public static final class Ticks {
        private Ticks() {}

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.isPaused()) {
                return;
            }
            SpeedwagonData data = data(minecraft);
            if (data == null) {
                MOTION.reset();
                return;
            }
            MOTION.tick(Mth.clamp(data.getEnergyRatio(), 0.0F, 1.0F), false);
        }
    }
}
