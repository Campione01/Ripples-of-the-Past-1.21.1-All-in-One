package rotp.addons.thefool.client;

import java.util.List;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.TheFoolConfig;
import rotp.addons.thefool.sand.ClientSandState;
import rotp.core.client.ClientGlobals;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_power.BarMotion;
import rotp.core.client.ui.hud_power.BarReadout;
import rotp.core.powersystem.standpower.StandPower;

public final class TheFoolClient {
    public static final String SAND_HUD = "rotp_the_fool:sand_hud";

    private TheFoolClient() {}

    @EventBusSubscriber(modid = TheFoolAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(TheFoolAddon.ENTITY.get(), TheFoolRenderer::new);
            event.registerEntityRenderer(TheFoolAddon.SAND_BULLET.get(), NoopRenderer::new);
            event.registerEntityRenderer(TheFoolAddon.SAND_SPIKE.get(), SandSpikeRenderer::new);
            event.registerEntityRenderer(TheFoolAddon.SAND_CLONE.get(), SandCloneRenderer::new);
        }

        @SubscribeEvent
        public static void registerGuiLayers(RegisterGuiLayersEvent event) {
            event.registerAbove(VanillaGuiLayers.HOTBAR, TheFoolAddon.id("sand_hud"), TheFoolClient::renderHud);
            HudLayout.register(HudSpec.builder(SAND_HUD, TheFoolAddon.MOD_ID)
                    .anchor(HudAnchor.BOTTOM_LEFT).stack(HudStack.BOTTOM_LEFT, HudTier.PERSISTENT)
                    .tags("stand:the_fool")
                    .box(frame -> sandBox(layout(frame.width(), frame.height())))
                    .reserved(frame -> besideOffhand(layout(frame.width(), frame.height())))
                    .visible(TheFoolClient::sandHudShown).relevant(TheFoolClient::foolOwner)
                    .preview((graphics, frame, box) -> drawHud(graphics, Minecraft.getInstance(),
                            layout(graphics.guiWidth(), graphics.guiHeight())))
                    .build());
        }
    }

    @EventBusSubscriber(modid = TheFoolAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            tickGlide();
            if (!Minecraft.getInstance().isPaused()) {
                tickSandNumber();
            }
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientSandState.reset();
        }
    }

    static boolean isFoolOwner(LocalPlayer player) {
        StandPower power = StandPower.get(player);
        return power != null && power.getPowerType() == TheFoolAddon.STAND.get();
    }

    private static final ResourceLocation BAR_BACK = ResourceLocation.withDefaultNamespace("boss_bar/yellow_background");
    private static final ResourceLocation BAR_FILL = ResourceLocation.withDefaultNamespace("boss_bar/yellow_progress");
    private static final int SPRITE_WIDTH = 182;
    private static final String SAND_NAME = "rotp_the_fool.hud.sand.name";
    private static final String SOURCES = "rotp_the_fool.hud.sources";
    private static final String GLIDING = "rotp_the_fool.hud.gliding";
    private static final int STATES_GAP = 6;
    private static final int SAND_GOLD = 0xE3C16F;
    private static final int SOURCES_GREY = 0xFFCCCCCC;
    private static final BarMotion SAND_MOTION = new BarMotion();

    /**
     * The donor's SandHud, under the chat at the bottom left (SandHudLayout): the active states, the sand line, the
     * sand bar on vanilla's boss-bar sprites and the sand within reach. Before the summon only the sand line and the bar.
     */
    private static void renderHud(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui
                || !SandHudLayout.shown(isFoolOwner(mc.player), mc.player.isCreative())) {
            return;
        }
        SandHudLayout layout = layout(graphics.guiWidth(), graphics.guiHeight());
        if (layout.width() < 24) {
            return;
        }
        try (Placement p = HudLayout.place(graphics, SAND_HUD, sandBox(layout))) {
            if (p.shown()) {
                drawHud(graphics, mc, layout);
            }
        }
    }

    /** All its lines: as wide as the room left of the off hand, or as the longest row above it. */
    public static HudBox sandBox(SandHudLayout layout) {
        Font font = Minecraft.getInstance().font;
        int above = statesWidth(font, true, true);
        if (layout.twoRows()) {
            above = Math.max(above, font.width(sourceRows(SandHudLayout.WIDEST_COUNT, SandHudLayout.WIDEST_COUNT).get(0)));
        }
        int width = Math.max(layout.width(), Math.min(above, layout.aboveWidth()));
        return HudBox.ofEdges(layout.x(), layout.top(), layout.x() + width, layout.bottom());
    }

    // what packing goes by: the rows above the off-hand slot reach over it, and their whole box would count as lying on it
    private static HudBox besideOffhand(SandHudLayout layout) {
        return HudBox.ofEdges(layout.x(), layout.top(), layout.x() + layout.width(), layout.bottom());
    }

    // the place goes by the longest line, not by the present one, so it does not jump as the counts change
    private static SandHudLayout layout(int guiWidth, int guiHeight) {
        return SandHudLayout.of(guiWidth, guiHeight, Minecraft.getInstance().font.width(
                Component.translatable(SOURCES, SandHudLayout.WIDEST_COUNT, SandHudLayout.WIDEST_COUNT)));
    }

    private static List<String> sourceRows(int held, int nearby) {
        return SandHudLayout.sourceRows(Language.getInstance().getOrDefault(SOURCES), held, nearby);
    }

    private static boolean sandHudShown() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && !mc.options.hideGui
                && SandHudLayout.shown(isFoolOwner(mc.player), mc.player.isCreative());
    }

    private static boolean foolOwner() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && isFoolOwner(mc.player);
    }

    private static void drawHud(GuiGraphics graphics, Minecraft mc, SandHudLayout layout) {
        if (mc.player == null) {
            return;
        }
        Font font = mc.font;
        int x = layout.x();
        int width = layout.width();
        if (width < 24) {
            return;
        }
        int max = Math.max(ClientSandState.reservoirMax, 1);
        int cur = Math.max(Math.min(ClientSandState.reservoir, max), 0);
        int barW = layout.barWidth();
        bar(graphics, BAR_BACK, x, layout.barTop(), barW);
        int filled = (int) ((long) barW * cur / max);
        if (filled > 0) {
            bar(graphics, BAR_FILL, x, layout.barTop(), filled);
        }
        int numberRoom = BarReadout.visibility() == BarReadout.Visibility.OFF ? 0 : BarReadout.width(font, max);
        drawRow(graphics, x, layout.sandY(), numberRoom, width,
                () -> drawSandLine(graphics, font, x, layout.sandY(), width, cur, max));
        StandPower power = StandPower.get(mc.player);
        if (!SandHudLayout.full(ClientGlobals.isStandRowShown(power != null && power.isSummoned()))) {
            return;
        }
        if (layout.twoRows()) {
            List<String> rows = sourceRows(ClientSandState.inventoryBlocks, ClientSandState.worldBlocks);
            List<String> widest = sourceRows(SandHudLayout.WIDEST_COUNT, SandHudLayout.WIDEST_COUNT);
            for (int i = 0; i < rows.size(); i++) {
                String row = rows.get(i);
                int y = i == 0 ? layout.sourcesY() : layout.nearbyY();
                drawRow(graphics, x, y, font.width(widest.get(i)), i == 0 ? layout.aboveWidth() : width,
                        () -> graphics.drawString(font, row, x, y, SOURCES_GREY));
            }
        }
        else {
            graphics.drawString(font, Component.translatable(SOURCES, ClientSandState.inventoryBlocks,
                    ClientSandState.worldBlocks), x, layout.sourcesY(), SOURCES_GREY);
        }
        drawRow(graphics, x, layout.statusY(), statesWidth(font, ClientSandState.armorActive, ClientSandState.gliding),
                layout.aboveWidth(), () -> drawStates(graphics, font, layout));
    }

    private static void drawStates(GuiGraphics graphics, Font font, SandHudLayout layout) {
        int statusX = layout.x();
        if (ClientSandState.armorActive) {
            Component armor = armorText(ClientSandState.armorTicks);
            graphics.drawString(font, armor, statusX, layout.statusY(), 0xFFFFFFFF);
            statusX += (layout.twoRows() ? widestArmor(font) : font.width(armor)) + STATES_GAP;
        }
        if (ClientSandState.gliding) {
            graphics.drawString(font, Component.translatable(GLIDING), statusX, layout.statusY(), 0xFFFFFFFF);
        }
    }

    private static Component armorText(int ticks) {
        return Component.translatable("rotp_the_fool.hud.armor", SandHudLayout.seconds(ticks));
    }

    // a server may set a longer armor than this side's config says
    private static int widestArmor(Font font) {
        return font.width(armorText(Math.max(TheFoolConfig.COMMON.armorMaxTicks.get(), ClientSandState.armorTicks)));
    }

    /** The states' row at its longest, whatever seconds are left. */
    private static int statesWidth(Font font, boolean armor, boolean gliding) {
        return (armor ? widestArmor(font) : 0) + (armor && gliding ? STATES_GAP : 0)
                + (gliding ? font.width(Component.translatable(GLIDING)) : 0);
    }

    // a row too wide for its room at its longest is drawn smaller, in the middle of its line's height
    private static void drawRow(GuiGraphics graphics, int x, int y, int widest, int room, Runnable row) {
        int guiScale = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
        float scale = SandHudLayout.rowScale(widest, room, guiScale);
        if (scale == 1.0F) {
            row.run();
            return;
        }
        float down = Math.round((SandHudLayout.LINE_HEIGHT - 1) * (1.0F - scale) / 2.0F * guiScale) / (float) guiScale;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y + down, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.pose().translate(-x, -y, 0.0F);
        row.run();
        graphics.pose().popPose();
    }

    // the bar's name, then the core's number for the sand (BarReadout) as the player's bar numbers setting has it; the
    // number alone while the line has no room for both
    private static void drawSandLine(GuiGraphics graphics, Font font, int x, int y, int width, int cur, int max) {
        BarReadout.Visibility numbers = BarReadout.visibility();
        Component name = Component.translatableWithFallback(SAND_NAME, "Sand");
        int numberRoom = numbers == BarReadout.Visibility.OFF ? 0 : BarReadout.width(font, max);
        int numberX = x;
        if (SandHudLayout.nameFits(width, font.width(name), numberRoom)) {
            graphics.drawString(font, name, x, y, 0xFF000000 | SAND_GOLD);
            numberX = SandHudLayout.numberX(x, font.width(name));
        }
        int alpha = BarReadout.alpha(numbers, cur >= max, SAND_MOTION.stillTicks());
        BarReadout.Tone tone = BarReadout.tone(cur, max, 0.0F, SAND_MOTION);
        BarReadout.render(graphics, font, numberX, y, tone, cur, max, SAND_GOLD, alpha);
    }

    // what the sand did over the last ticks: the number of a full, still reservoir fades out
    private static void tickSandNumber() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !isFoolOwner(player)) {
            SAND_MOTION.reset();
            return;
        }
        int max = Math.max(ClientSandState.reservoirMax, 1);
        SAND_MOTION.tick(Math.max(0.0F, Math.min(1.0F, (float) ClientSandState.reservoir / max)), false);
    }

    // a boss bar cut to the width, its right end kept
    private static void bar(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width) {
        graphics.blitSprite(sprite, SPRITE_WIDTH, SandHudLayout.BAR_HEIGHT, 0, 0, x, y, width - 1, SandHudLayout.BAR_HEIGHT);
        graphics.blitSprite(sprite, SPRITE_WIDTH, SandHudLayout.BAR_HEIGHT, SPRITE_WIDTH - 1, 0, x + width - 1, y, 1,
                SandHudLayout.BAR_HEIGHT);
    }

    /** The donor's ClientGlide: the local player's own motion while the server says it glides; no flight privilege is used. */
    private static void tickGlide() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !ClientSandState.gliding || player.onGround() || player.isInWater() || player.isPassenger()) {
            return;
        }
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        boolean improved = ClientSandState.glideImproved;
        double fall = cfg.glideFall(improved);
        double speed = improved ? cfg.glideSpeedImproved.get() : cfg.glideSpeed.get();
        Vec3 motion = player.getDeltaMovement();
        double y = Math.max(motion.y, -fall);
        Vec3 look = player.getLookAngle();
        double horiz = Math.sqrt(look.x * look.x + look.z * look.z);
        double forward = player.input != null && player.input.forwardImpulse < 0.0F ? 0.35 : 1.0;
        double tx = horiz > 1.0E-4 ? look.x / horiz * speed * forward : 0.0;
        double tz = horiz > 1.0E-4 ? look.z / horiz * speed * forward : 0.0;
        double nx = motion.x + (tx - motion.x) * 0.2;
        double nz = motion.z + (tz - motion.z) * 0.2;
        y += look.y > 0.0 ? look.y * 0.03 : 0.0;
        y = Math.max(y, -fall * (look.y < -0.5 ? 1.8 : 1.0));
        player.setDeltaMovement(nx, y, nz);
        player.fallDistance = 0.0F;
    }
}
