package rotp.addons.rokakaka;

import java.util.function.IntUnaryOperator;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;

/**
 * The 640x400 HUD of GAMEPLAY-SUGGESTIONS 2 drawn the vanilla way (owner 2026-11-26 and 2026-12-13): the stone edge of
 * a petrified face, the exchange moments (crack frame, contact, Wall Eyes countdown) and the standing mini figure and
 * disease badge. No strip or box behind any words: an icon beside vanilla text with its own shadow, and vanilla's
 * boss-bar sprites tinted for the countdown. Hard pixels at one texel per GUI pixel; nothing glows and nothing covers
 * the crosshair. Every fixed element is a core HUD layout element (RokakakaHudSpecs): it draws at its default box
 * inside its placement, which moves it where packing or the player put it.
 */
final class RokakakaHud {
    private RokakakaHud() {}

    // Wall Eyes ochre words, vanilla white, and a dimmed fruit while nothing is held
    private static final int OCHRE = 0xFFF2CC7E;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int FAINT = 0xFFA8A8A8;
    private static final int FRUIT_DIM = 0xFF8A8A8A;
    // the countdown strip: vanilla's white boss bar tinted, an earth track under an ochre fill
    private static final int BAR_FILL = 0xFFE0B46E;
    private static final int BAR_TRACK = 0xFFB89A78;
    // rock disease ink (CANON-VISUALS 8 taupe, the badge border)
    private static final int ROCK_INK = 0xFF2E2C28;
    private static final int ROCK_SHADE = 0xFF4D4A43;
    private static final int ROCK_LIGHT = 0xFF948E82;

    private static final ResourceLocation[] MASK = {gui("crack_frame"), gui("stone_mask_1"), gui("stone_mask_2")};
    private static final ResourceLocation ZONE_BODY = gui("zone_body");
    private static final ResourceLocation BADGE = gui("disease_badge");
    private static final ResourceLocation NEW_FRUIT = RokakakaAddon.id("textures/item/new_rokakaka_fruit.png");
    private static final ResourceLocation BAR_BACK = ResourceLocation.withDefaultNamespace("boss_bar/white_background");
    private static final ResourceLocation BAR_FRONT = ResourceLocation.withDefaultNamespace("boss_bar/white_progress");
    private static final int CELL = 80;
    private static final int ATLAS = 240;

    // zone_body.png: the figure healthy at x 0, stage 1 at x 21, stage 2 at x 42; inclusive zone boxes, zone order
    static final int[][] BODY = {{15, 10, 17, 19}, {2, 10, 4, 19}, {11, 21, 13, 26}, {6, 21, 8, 26},
            {6, 1, 13, 8}, {6, 10, 13, 19}, {10, 12, 11, 13}};
    // the layout editor's sample figure: a stone right arm, a cracked left leg and heart, brain 2 of 5
    private static final int[] SAMPLE_STAGES = {0, 2, 1, 0, 0, 0, 1};
    private static final int SAMPLE_BRAIN = 2;

    private static ResourceLocation gui(String name) {
        return RokakakaAddon.id("textures/gui/" + name + ".png");
    }

    static ResourceLocation icon(String name) {
        return RokakakaAddon.id("textures/gui/icons/" + name + ".png");
    }

    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, RokakakaAddon.id("stone_view"), RokakakaHud::view);
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, RokakakaAddon.id("exchange_hud"), RokakakaHud::info);
        HudLayout.register(RokakakaHudSpecs.spec(RokakakaHudSpecs.BADGE, RokakakaHud::badgeShown, () -> null,
                () -> null, (graphics, frame, box) -> badge(graphics, box, 2)));
        HudLayout.register(RokakakaHudSpecs.spec(RokakakaHudSpecs.FIGURE, RokakakaHud::figureShown,
                RokakakaHud::figureText, () -> brainLine(5), (graphics, frame, box) -> miniBody(graphics,
                        Minecraft.getInstance().font, box, zone -> SAMPLE_STAGES[zone], brainLine(SAMPLE_BRAIN))));
        HudLayout.register(RokakakaHudSpecs.spec(RokakakaHudSpecs.PAIRING, RokakakaHud::pairingShown,
                () -> pairingLabel(pairingTicks()), () -> pairingLabel(40), (graphics, frame, box) -> pairingBar(
                        graphics, Minecraft.getInstance().font, box, pairingLabel(40), 40)));
        HudLayout.register(RokakakaHudSpecs.spec(RokakakaHudSpecs.CONTACT, RokakakaHud::contactShown,
                RokakakaHud::contactText, () -> null, (graphics, frame, box) -> contactBar(graphics,
                        Minecraft.getInstance().font, box, false, noContact())));
    }

    /** Modded layers do not inherit the vanilla F1 condition, and a world being left has no player to read. */
    private static Player player(Minecraft mc) {
        if (mc.options.hideGui || mc.gameMode == null || mc.level == null) return null;
        return mc.player;
    }

    // ------------------------------------------------------------------ stone view

    private static void view(GuiGraphics graphics, DeltaTracker delta) {
        var mc = Minecraft.getInstance();
        var player = player(mc);
        if (player == null) return;
        var state = RokakakaState.peek(player);
        float partial = delta.getGameTimeDeltaPartialTick(false);
        boolean eyes = mc.options.getCameraType().isFirstPerson();
        int head = state == null ? 0 : state.effective(4);
        if (eyes && head > 0) nineSlice(graphics, MASK[Math.min(2, head)], 1.0F);
        long fade = RokakakaMoments.now - RokakakaMoments.maskFadeAt;
        if (eyes && fade >= 0 && fade < 10 && RokakakaMoments.maskFadeStage > head) {
            nineSlice(graphics, MASK[Math.min(2, RokakakaMoments.maskFadeStage)], 1.0F - (fade + partial) / 10.0F);
        }
        // the exchange's crack frame: 0.35 s, at most 0.35 opaque (GAMEPLAY-SUGGESTIONS 2.1)
        long crack = RokakakaMoments.now - RokakakaMoments.crackAt;
        if (crack >= 0 && crack < 7) nineSlice(graphics, MASK[0], 0.35F * (1.0F - (crack + partial) / 7.0F));
        if (state != null && state.diseaseStage() >= 4) edgeFlakes(graphics, RokakakaMoments.now + partial);
    }

    /** The 240 px nine-slice atlas at one texel per GUI pixel: 80 px corners and edge cells that tile. */
    private static void nineSlice(GuiGraphics graphics, ResourceLocation texture, float alpha) {
        if (alpha <= 0) return;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        RenderSystem.enableBlend();
        graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
        for (int x = CELL; x < w - CELL; x += CELL) {
            int span = Math.min(CELL, w - CELL - x);
            graphics.blit(texture, x, 0, CELL, 0, span, CELL, ATLAS, ATLAS);
            graphics.blit(texture, x, h - CELL, CELL, 2 * CELL, span, CELL, ATLAS, ATLAS);
        }
        for (int y = CELL; y < h - CELL; y += CELL) {
            int span = Math.min(CELL, h - CELL - y);
            graphics.blit(texture, 0, y, 0, CELL, CELL, span, ATLAS, ATLAS);
            graphics.blit(texture, w - CELL, y, 2 * CELL, CELL, CELL, span, ATLAS, ATLAS);
        }
        graphics.blit(texture, 0, 0, 0, 0, CELL, CELL, ATLAS, ATLAS);
        graphics.blit(texture, w - CELL, 0, 2 * CELL, 0, CELL, CELL, ATLAS, ATLAS);
        graphics.blit(texture, 0, h - CELL, 0, 2 * CELL, CELL, CELL, ATLAS, ATLAS);
        graphics.blit(texture, w - CELL, h - CELL, 2 * CELL, 2 * CELL, CELL, CELL, ATLAS, ATLAS);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    /** Terminal rock disease: a few grey chips drift down the outer 18 px of each side (GAMEPLAY-SUGGESTIONS 2.4). */
    private static void edgeFlakes(GuiGraphics graphics, float time) {
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        for (int i = 0; i < 12; i++) {
            int seed = i * 0x9E3779B1;
            int lane = Math.floorMod(seed >>> 7, 16);
            int x = (i % 2 == 0) ? 1 + lane : w - 3 - lane;
            float speed = 0.35F + Math.floorMod(seed >>> 13, 5) * 0.08F;
            int y = (int) Math.floorMod((long) (time * speed) + Math.floorMod(seed >>> 3, h), h);
            int color = (i % 3 == 0) ? ROCK_LIGHT : ROCK_SHADE;
            graphics.fill(x, y, x + 2, y + 2, color);
            graphics.fill(x + 1, y + 1, x + 2, y + 2, ROCK_INK);
        }
    }

    // ------------------------------------------------------------------ what shows (the layout asks the same tests)

    /** The player the moments and standing elements are about: none while the HUD is hidden, a spectator has none. */
    @Nullable
    private static Player hudPlayer() {
        var player = player(Minecraft.getInstance());
        return player == null || player.isSpectator() ? null : player;
    }

    @Nullable
    private static RokakakaState hudState() {
        var player = hudPlayer();
        return player == null ? null : RokakakaState.peek(player);
    }

    private static int pairingTicks() {
        var player = hudPlayer();
        var state = player == null ? null : RokakakaState.peek(player);
        return state == null ? 0 : state.pairingTicks(player);
    }

    static boolean pairingShown() {
        return pairingTicks() > 0;
    }

    static boolean contactShown() {
        var player = hudPlayer();
        return player != null && !pairingShown() && RokakakaMoments.contactLock != ExchangeFeedback.Lock.NONE
                && Presentation.contactFresh(RokakakaMoments.contactSource == player.getId(),
                        RokakakaMoments.now - RokakakaMoments.contactAt)
                && player.isUsingItem();
    }

    static boolean figureShown() {
        var state = hudState();
        return state != null && Presentation.anyStone(state);
    }

    static boolean badgeShown() {
        var state = hudState();
        return state != null && state.diseaseStage() > 0;
    }

    // ------------------------------------------------------------------ texts (a sample while hidden, for the editor)

    private static Component brainLine(int brain) {
        return Component.translatableWithFallback("hud.rotp_rokakaka.brain", "Brain %s/5", brain);
    }

    @Nullable
    private static Component figureText() {
        if (!figureShown()) return brainLine(SAMPLE_BRAIN);
        var state = hudState();
        return state != null && state.brain() > 0 ? brainLine(state.brain()) : null;
    }

    private static Component pairingLabel(int ticks) {
        return Component.translatableWithFallback("hud.rotp_rokakaka.pairing", "Wall Eyes resonance %s s",
                Presentation.pairingSeconds(ticks > 0 ? ticks : 40));
    }

    private static Component noContact() {
        return Component.translatableWithFallback("hud.rotp_rokakaka.contact.none", "No contact");
    }

    private static Component contactText() {
        return RokakakaMoments.contactName.isEmpty() ? noContact() : Component.literal(RokakakaMoments.contactName);
    }

    // ------------------------------------------------------------------ moments and status

    private static void info(GuiGraphics graphics, DeltaTracker delta) {
        var player = hudPlayer();
        if (player == null) return;
        var font = Minecraft.getInstance().font;
        HudFrame frame = HudLayout.frame();
        int pairing = pairingTicks();
        if (pairing > 0) {
            var label = pairingLabel(pairing);
            var box = RokakakaHudSpecs.pairing(frame, label);
            try (Placement place = HudLayout.place(graphics, RokakakaHudSpecs.PAIRING, box)) {
                if (place.shown()) pairingBar(graphics, font, box, label, pairing);
            }
        } else if (contactShown()) {
            var name = contactText();
            var box = RokakakaHudSpecs.contact(frame, name);
            try (Placement place = HudLayout.place(graphics, RokakakaHudSpecs.CONTACT, box)) {
                if (place.shown()) {
                    contactBar(graphics, font, box, Presentation.contactLocked(RokakakaMoments.contactLock), name);
                }
            }
        }
        var state = RokakakaState.peek(player);
        if (state == null) return;
        if (Presentation.anyStone(state)) {
            var brain = state.brain() > 0 ? brainLine(state.brain()) : null;
            var box = RokakakaHudSpecs.figure(frame, brain);
            try (Placement place = HudLayout.place(graphics, RokakakaHudSpecs.FIGURE, box)) {
                if (place.shown()) miniBody(graphics, font, box, state::effective, brain);
            }
        }
        if (state.diseaseStage() > 0) {
            var box = RokakakaHudSpecs.badge(frame);
            try (Placement place = HudLayout.place(graphics, RokakakaHudSpecs.BADGE, box)) {
                if (place.shown()) badge(graphics, box, state.diseaseStage());
            }
        }
    }

    /** Vanilla text with its shadow, clipped with "..." where a placed box is narrower than the words. */
    private static void text(GuiGraphics graphics, Font font, Component text, int x, int y, int color, int width) {
        var line = font.width(text) <= width ? text.getVisualOrderText()
                : Component.literal(font.plainSubstrByWidth(text.getString(), Math.max(8, width - font.width("...")))
                        .stripTrailing() + "...").getVisualOrderText();
        graphics.drawString(font, line, x, y, color, true);
    }

    private static void tint(GuiGraphics graphics, int argb) {
        graphics.setColor((argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, 1.0F);
    }

    private static void iconAt(GuiGraphics graphics, ResourceLocation icon, int x, int y) {
        RenderSystem.enableBlend();
        graphics.blit(icon, x, y, 0, 0, RokakakaHudSpecs.ICON, RokakakaHudSpecs.ICON, 16, 16);
        RenderSystem.disableBlend();
    }

    /** Vanilla's white boss bar cut to a width with its right cap kept, tinted: an earth track, an ochre fill. */
    private static void bar(GuiGraphics graphics, int x, int y, int width, int filled) {
        RenderSystem.enableBlend();
        tint(graphics, BAR_TRACK);
        graphics.blitSprite(BAR_BACK, 182, 5, 0, 0, x, y, width - 1, 5);
        graphics.blitSprite(BAR_BACK, 182, 5, 181, 0, x + width - 1, y, 1, 5);
        if (filled > 0) {
            tint(graphics, BAR_FILL);
            graphics.blitSprite(BAR_FRONT, 182, 5, 0, 0, x, y, filled, 5);
        }
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    /** New fruit: its icon and the partner's name in white while one is held, both greyed while blocked. */
    private static void contactBar(GuiGraphics graphics, Font font, HudBox box, boolean locked, Component name) {
        if (!locked) tint(graphics, FRUIT_DIM);
        iconAt(graphics, NEW_FRUIT, box.x(), box.y());
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        text(graphics, font, name, box.x() + RokakakaHudSpecs.ICON + 3, box.y() + 4, locked ? WHITE : FAINT,
                box.w() - RokakakaHudSpecs.ICON - 3);
    }

    /** Wall Eyes: the countdown in ochre, and under it a 91 px boss-bar strip that empties over the 40 ticks. */
    private static void pairingBar(GuiGraphics graphics, Font font, HudBox box, Component label, int ticks) {
        int top = box.y();
        text(graphics, font, label, box.x() + Math.max(0, (box.w() - font.width(label)) / 2), top, OCHRE, box.w());
        int width = RokakakaHudSpecs.BAR_WIDTH;
        bar(graphics, box.x() + (box.w() - width) / 2, top + 11, width, (int) (width * Math.min(1.0F, ticks / 40.0F)));
    }

    /** The figure right of the hotbar while any zone or the brain is stone, with the brain count beside it. */
    private static void miniBody(GuiGraphics graphics, Font font, HudBox box, IntUnaryOperator stageOf,
                                 @Nullable Component brain) {
        int x = box.x();
        int y = box.y();
        RenderSystem.enableBlend();
        figure(graphics, stageOf, x, y);
        if (brain != null) {
            graphics.blit(icon("neuro_petrification"), x + 22, y + 2, 0, 0, 16, 16, 16, 16);
            graphics.drawString(font, brain, x + 40, y + 6, WHITE, true);
        }
        RenderSystem.disableBlend();
    }

    static void figure(GuiGraphics graphics, RokakakaState state, int x, int y) {
        figure(graphics, state::effective, x, y);
    }

    /** The healthy figure, then each zone's box (outline included) from its stage's column; the heart last. */
    private static void figure(GuiGraphics graphics, IntUnaryOperator stageOf, int x, int y) {
        graphics.blit(ZONE_BODY, x, y, 0, 0, 20, 28, 64, 32);
        for (int zone = 0; zone < 6; zone++) {
            int stage = Math.min(2, stageOf.applyAsInt(zone));
            if (stage == 0) continue;
            int[] box = BODY[zone];
            graphics.blit(ZONE_BODY, x + box[0] - 1, y + box[1] - 1, 21 * stage + box[0] - 1, box[1] - 1,
                    box[2] - box[0] + 3, box[3] - box[1] + 3, 64, 32);
        }
        int[] heart = BODY[6];
        graphics.blit(ZONE_BODY, x + heart[0], y + heart[1], 21 * Math.min(2, stageOf.applyAsInt(6)) + heart[0],
                heart[1], heart[2] - heart[0] + 1, heart[3] - heart[1] + 1, 64, 32);
    }

    /** The 24 x 24 rock disease badge with its I-IV ticks; packing keeps it under vanilla's effect icons. */
    private static void badge(GuiGraphics graphics, HudBox box, int stage) {
        RenderSystem.enableBlend();
        graphics.blit(BADGE, box.x(), box.y(), 24 * (Math.min(4, stage) - 1), 0, 24, 24, 96, 24);
        RenderSystem.disableBlend();
    }
}
