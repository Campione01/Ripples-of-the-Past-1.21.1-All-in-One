package rotp.addons.twoh.client.overwrite;

import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.hud.Armament;
import rotp.addons.twoh.client.overwrite.OwModel.Charge;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.StateOnMe;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.mixin.entity_like_player.puppetcontrol.client.GuiAccessor;

import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;

/**
 * Reality Overwrite's HUD in the vanilla way (owner, 2026-11-26; frontend brief 7, as the coordinator adopted it):
 * <ul>
 * <li>a write, from the page or a quick-write's strike, is real at once (owner, 2026-12-11): a success shows in the
 * world; every other end, a shortfall of souls included, is an action-bar line ({@link OwFeedback});</li>
 * <li>what charges (Over Heaven while its key is held, a world write while he speaks): vanilla's crosshair attack
 * indicator filling in the Stand's colour (red when the souls do not cover it), and for Over Heaven on the action bar how
 * many and how much;</li>
 * <li>the states written on this player: icons in vanilla's effect frames after vanilla's own, with an action-bar line
 * when one appears;</li>
 * <li>Heaven Armament (ADDENDUM-50): the first of ours on the beneficial row, in the ambient frame while he is in his
 * own Heaven.</li>
 * </ul>
 * No boxes, no rings, no gradients: vanilla's sprites, font and shadow. Each part is an element of the core's HUD
 * layout, which the player may move.
 */
public final class OwHud {
    public static final String CHARGE = "rotp_twoh:overwrite_charge";
    public static final String EFFECT_ICONS = "rotp_twoh:effect_icons";
    private static final ResourceLocation INDICATOR_BACKGROUND =
            ResourceLocation.withDefaultNamespace("hud/crosshair_attack_indicator_background");
    private static final ResourceLocation INDICATOR_PROGRESS =
            ResourceLocation.withDefaultNamespace("hud/crosshair_attack_indicator_progress");
    private static final ResourceLocation INDICATOR_FULL =
            ResourceLocation.withDefaultNamespace("hud/crosshair_attack_indicator_full");
    private static final ResourceLocation EFFECT_FRAME = ResourceLocation.withDefaultNamespace("hud/effect_background");
    private static final ResourceLocation EFFECT_FRAME_AMBIENT =
            ResourceLocation.withDefaultNamespace("hud/effect_background_ambient");
    private static final ResourceLocation STATE_ON_ME = sprite("overwrite/effect/state_on_me");
    private static final ResourceLocation ARMAMENT = sprite("hud/heaven_armament");
    /** The default skin's colour (build_front.py SKINS), when no skin is known. */
    private static final int THEME = 0xF3DB35;
    private static final int SHORT = 0xFF5555;
    /** The running charge's line as it was last shown. */
    @Nullable
    private static Component chargeLine;

    private OwHud() {}

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, name);
    }

    public static ResourceLocation layerId() {
        return sprite("overwrite_hud");
    }

    /** The layer's parts in the core's HUD layout: once, when the layer is registered. */
    public static void registerLayout() {
        // in no stack: it is vanilla's attack indicator in the Stand's colour, at the indicator's own place
        HudLayout.register(HudSpec.builder(CHARGE, TheWorldOverHeavenAddon.MOD_ID)
                .anchor(HudAnchor.below(HudRef.CROSSHAIR))
                .box(frame -> chargeBox(frame.width(), frame.height()))
                .visible(OwHud::chargeShown).relevant(OwHud::isTwohUser).tags("stand:twoh")
                .preview((g, frame, box) -> previewCharge(g, box)).build());
        // in no stack: the core's box of vanilla's effect icons spans both rows, and would push a continuation of the
        // beneficial row under a longer harmful row
        HudLayout.register(HudSpec.builder(EFFECT_ICONS, TheWorldOverHeavenAddon.MOD_ID)
                .anchor(HudAnchor.TOP_RIGHT)
                .box(frame -> effectsBox(Minecraft.getInstance(), frame.width()))
                .visible(OwHud::effectsShown).relevant(OwHud::isTwohUser).tags("stand:twoh")
                .preview((g, frame, box) -> previewEffects(g, box)).build());
    }

    /** Whether this client's player holds The World Over Heaven. */
    public static boolean isTwohUser() {
        return TwohStands.isTwoh(Minecraft.getInstance().player);
    }

    /** The layer: drawn under any screen, hidden with the GUI. */
    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.level == null) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        long now = minecraft.level.getGameTime();
        if (TwohStands.isTwoh(minecraft.player) && !OwState.twohDisabled()
                && minecraft.options.getCameraType().isFirstPerson()) {
            Charge charge = OwState.charge();
            if (charge != null) {
                charge(g, charge, now, partial);
            }
        }
        effects(g, minecraft);
    }

    /** Each client tick: the lines the action bar carries (a charge, a state newly written on me). */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        long now = minecraft.level.getGameTime();
        Charge charge = OwState.charge();
        if (charge != null && TwohStands.isTwoh(minecraft.player) && !OwState.twohDisabled()) {
            Component line = OwHudState.chargeLine(charge);
            if (line != null && OwHudState.shouldSend(line.getString(), now)) {
                chargeLine = say(line, false);
            }
        }
        StateOnMe s = OwHudState.byOthers(OwHudState.newStatesOnMe(OwState.statesOnMe()),
                minecraft.player.getGameProfile().getName());
        if (s != null) {
            say(Component.translatable(OwState.twohDisabled() ? "hud.rotp_twoh.state_on_me.written_disabled"
                    : s.realmBound() ? "hud.rotp_twoh.state_on_me.written_realm" : "hud.rotp_twoh.state_on_me.written",
                    s.author(), s.label()), false);
        }
    }

    /** The charge is over, and its line with it. */
    static void chargeOver() {
        unsay(chargeLine);
        chargeLine = null;
        OwHudState.forgetLine();
    }

    /** A line on vanilla's action bar, white, or red for a warning. Returns it as shown, for {@link #unsay}. */
    public static Component say(Component line, boolean warning) {
        Component shown = warning ? line.copy().withStyle(ChatFormatting.RED) : line;
        Minecraft.getInstance().gui.setOverlayMessage(shown, false);
        return shown;
    }

    /** Takes a line of ours off the action bar, unless another one stands there by now. */
    public static void unsay(@Nullable Component said) {
        if (said != null && Minecraft.getInstance().gui instanceof GuiAccessor bar && bar.getOverlayMessageString() == said) {
            Minecraft.getInstance().gui.setOverlayMessage(Component.empty(), false);
        }
    }

    // ---------------------------------------------------------------------------------------------- charge
    static int theme() {
        StandSkin skin = StandSkinsLoader.getCurSkin();
        return skin != null ? skin.getColor() & 0xFFFFFF : THEME;
    }

    /** Where Gui.renderCrosshair draws its attack indicator, at its largest. */
    static HudBox chargeBox(int width, int height) {
        return new HudBox(width / 2 - 8, height / 2 - 7 + 16, 16, 16);
    }

    /** What render tests before it draws a charge. */
    static boolean chargeShown() {
        Minecraft minecraft = Minecraft.getInstance();
        return !minecraft.options.hideGui && minecraft.level != null && isTwohUser() && !OwState.twohDisabled()
                && minecraft.options.getCameraType().isFirstPerson() && OwState.charge() != null;
    }

    /** Gui.renderCrosshair's attack indicator: 16 x 4 under the crosshair, or the full sprite; here in a colour. */
    private static void charge(GuiGraphics g, Charge charge, long now, float partial) {
        HudBox box = chargeBox(g.guiWidth(), g.guiHeight());
        try (Placement p = HudLayout.place(g, CHARGE, box)) {
            if (!p.shown()) {
                return;
            }
            indicator(g, box.x(), box.y(), charge.progress(now, partial), charge.affordable() ? theme() : SHORT,
                    charge.affordable());
        }
    }

    private static void indicator(GuiGraphics g, int x, int y, float progress, int colour, boolean affordable) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        tint(g, colour, 1F);
        if (progress >= 1F && affordable) {
            g.blitSprite(INDICATOR_FULL, x, y, 16, 16);
        }
        else {
            g.blitSprite(INDICATOR_BACKGROUND, x, y, 16, 4);
            int width = Math.min(16, (int) (progress * 17.0F));
            if (width > 0) {
                g.blitSprite(INDICATOR_PROGRESS, 16, 4, 0, 0, x, y, width, 4);
            }
        }
        g.setColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }

    /** A charge two thirds of the way, for the HUD layout editor. */
    private static void previewCharge(GuiGraphics g, HudBox box) {
        indicator(g, box.x(), box.y(), 0.66F, theme(), true);
    }

    private static void tint(GuiGraphics g, int rgb, float alpha) {
        g.setColor(((rgb >> 16) & 0xFF) / 255F, ((rgb >> 8) & 0xFF) / 255F, (rgb & 0xFF) / 255F, alpha);
    }

    // ---------------------------------------------------------------------------------------------- effect icons
    /**
     * After vanilla's own effect icons (Gui.renderEffects): Heaven Armament on the beneficial row; the states written on
     * him on the harmful row (a realm-bound one in the ambient frame, since it ends when he leaves the realm). Hidden,
     * as vanilla's are, while the inventory lists effects.
     */
    private static void effects(GuiGraphics g, Minecraft minecraft) {
        if (!effectsShown()) {
            return;
        }
        List<StateOnMe> states = OwState.statesOnMe();
        long now = minecraft.level.getGameTime();
        Armament.Entry armament = Armament.of(minecraft.player.getId(), now);
        int[] vanilla = vanillaIcons(minecraft);
        int good = vanilla[0];
        int bad = vanilla[1];
        boolean demo = minecraft.isDemo();
        int width = g.guiWidth();
        HudBox box = effectsBox(width, demo, good, bad, armament != null ? 1 : 0, states.size());
        try (Placement p = HudLayout.place(g, EFFECT_ICONS, box)) {
            if (p.shown()) {
                drawEffects(g, width, demo, good, bad, armament, states);
            }
        }
    }

    /** The loops of Gui.renderEffects after vanilla's icons, as they always were. */
    private static void drawEffects(GuiGraphics g, int width, boolean demo, int good, int bad,
            Armament.Entry armament, List<StateOnMe> states) {
        RenderSystem.enableBlend();
        if (armament != null && HudPlacement.effectRoom(width, good) > 0) {
            int x = HudPlacement.effectX(width, good, 0);
            int y = HudPlacement.effectY(false, demo);
            g.blitSprite(armament.permanent() ? EFFECT_FRAME_AMBIENT : EFFECT_FRAME, x, y, 24, 24);
            g.blitSprite(ARMAMENT, x + 3, y + 3, 18, 18);
        }
        int room = HudPlacement.effectRoom(width, bad);
        for (int i = 0; i < states.size() && i < room; i++) {
            StateOnMe s = states.get(i);
            int x = HudPlacement.effectX(width, bad, i);
            int y = HudPlacement.effectY(true, demo);
            g.blitSprite(s.realmBound() ? EFFECT_FRAME_AMBIENT : EFFECT_FRAME, x, y, 24, 24);
            OpDef op = OwState.defs().op(s.opIndex()).orElse(null);
            if (op != null) {
                // our operation icons are drawn at 16, their own size, in the middle of the 18 vanilla gives an effect
                g.blitSprite(op.icon(), x + 4, y + 4, 16, 16);
            }
            else {
                g.blitSprite(STATE_ON_ME, x + 3, y + 3, 18, 18);
            }
        }
        RenderSystem.disableBlend();
    }

    /** What effects tests before it draws: ours to show, the GUI shown, and no inventory listing the effects. */
    static boolean effectsShown() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.level == null) {
            return false;
        }
        if (OwState.statesOnMe().isEmpty()
                && Armament.of(minecraft.player.getId(), minecraft.level.getGameTime()) == null) {
            return false;
        }
        return !(minecraft.screen instanceof EffectRenderingInventoryScreen<?> screen && screen.canSeeEffects());
    }

    /** Vanilla's effect icons as Gui.renderEffects counts them: {beneficial, others}. */
    private static int[] vanillaIcons(Minecraft minecraft) {
        int[] rows = new int[2];
        for (MobEffectInstance effect : minecraft.player.getActiveEffects()) {
            if (effect.showIcon() && IClientMobEffectExtensions.of(effect).isVisibleInGui(effect)) {
                rows[effect.getEffect().value().isBeneficial() ? 0 : 1]++;
            }
        }
        return rows;
    }

    /** The frames ours fill this frame; one frame after vanilla's beneficial icons when none, for the editor. */
    static HudBox effectsBox(Minecraft minecraft, int width) {
        if (minecraft.player == null || minecraft.level == null) {
            return HudBox.EMPTY;
        }
        int[] vanilla = vanillaIcons(minecraft);
        boolean demo = minecraft.isDemo();
        if (!effectsShown()) {
            return effectsBox(width, demo, vanilla[0], vanilla[1], 1, 0);
        }
        long now = minecraft.level.getGameTime();
        int beneficial = Armament.of(minecraft.player.getId(), now) != null ? 1 : 0;
        return effectsBox(width, demo, vanilla[0], vanilla[1], beneficial, OwState.statesOnMe().size());
    }

    /**
     * The frames of {@code beneficial} icons after vanilla's {@code good} and {@code harmful} after its {@code bad}, as
     * far as each row has room: one box over all of them, empty when there are none.
     */
    static HudBox effectsBox(int width, boolean demo, int good, int bad, int beneficial, int harmful) {
        HudBox box = HudBox.EMPTY;
        int top = Math.min(beneficial, HudPlacement.effectRoom(width, good));
        if (top > 0) {
            box = HudBox.ofEdges(HudPlacement.effectX(width, good, top - 1), HudPlacement.effectY(false, demo),
                    HudPlacement.effectX(width, good, 0) + 24, HudPlacement.effectY(false, demo) + 24);
        }
        int under = Math.min(harmful, HudPlacement.effectRoom(width, bad));
        if (under > 0) {
            box = box.union(HudBox.ofEdges(HudPlacement.effectX(width, bad, under - 1), HudPlacement.effectY(true, demo),
                    HudPlacement.effectX(width, bad, 0) + 24, HudPlacement.effectY(true, demo) + 24));
        }
        return box;
    }

    /** A state written on the player in its frame, for the HUD layout editor. */
    private static void previewEffects(GuiGraphics g, HudBox box) {
        RenderSystem.enableBlend();
        g.blitSprite(EFFECT_FRAME, box.x(), box.y(), 24, 24);
        g.blitSprite(STATE_ON_ME, box.x() + 3, box.y() + 3, 18, 18);
        RenderSystem.disableBlend();
    }
}
