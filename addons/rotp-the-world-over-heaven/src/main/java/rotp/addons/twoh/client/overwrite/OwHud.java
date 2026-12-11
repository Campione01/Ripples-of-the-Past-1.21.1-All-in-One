package rotp.addons.twoh.client.overwrite;

import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.hud.Armament;
import rotp.addons.twoh.client.overwrite.OwModel.Charge;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.StateOnMe;
import rotp.addons.twoh.client.overwrite.OwState.ResultFlash;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;

import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.phys.Vec3;

/**
 * Reality Overwrite's HUD in the vanilla way (owner, 2026-11-26; frontend brief 7, as the coordinator adopted it):
 * <ul>
 * <li>the charge: vanilla's crosshair attack indicator in the Stand's colour (red when the souls do not cover it, the
 * full sprite when it is ready), and its name, target and price on the action bar;</li>
 * <li>a success: the full sprite flashes once in the operation group's colour; every other end is an action-bar line
 * ({@link OwFeedback});</li>
 * <li>the overtime lines: vanilla boss bars ({@link OwBossBars});</li>
 * <li>the states written on this player and the time effects he is immune to: icons in vanilla's effect frames after
 * vanilla's own, with an action-bar line when one appears;</li>
 * <li>Heaven Armament (ADDENDUM-50): the first of ours on the beneficial row, its seconds left where vanilla draws a
 * stack's count, the infinity sign in the ambient frame while he is in his own Heaven;</li>
 * <li>the targeted warning: an action-bar line with vanilla's subtitle arrows toward the caster.</li>
 * </ul>
 * No boxes, no rings, no gradients: vanilla's sprites, font and shadow.
 */
public final class OwHud {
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
    private static final int REVIVE = 0xF0C860;

    private OwHud() {}

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, name);
    }

    public static ResourceLocation layerId() {
        return sprite("overwrite_hud");
    }

    /** The layer: drawn under any screen, hidden with the GUI. */
    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.level == null) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        long now = minecraft.level.getGameTime();
        if (TwohStands.isTwoh(minecraft.player) && !OwState.twohDisabled()) {
            OwBossBars.render(g, deltaTracker);
            if (minecraft.options.getCameraType().isFirstPerson()) {
                Charge charge = OwState.charge();
                if (charge != null) {
                    charge(g, charge, now, partial);
                }
                else {
                    for (ResultFlash flash : OwState.results()) {
                        result(g, flash, now, partial);
                    }
                }
            }
        }
        effects(g, minecraft);
    }

    /** Each client tick: the lines the action bar carries (the charge, the targeted warning, a new state on me). */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        long now = minecraft.level.getGameTime();
        Charge charge = OwState.charge();
        if (charge != null && TwohStands.isTwoh(minecraft.player) && !OwState.twohDisabled()) {
            Component line = chargeLine(charge, now);
            if (OwHudState.shouldSend(line.getString(), now)) {
                say(line, false);
            }
        }
        Vec3 from = OwState.targetedFrom();
        if (from != null) {
            Component line = targetedLine(minecraft, from);
            if (OwHudState.shouldSend(line.getString(), now)) {
                say(line, true);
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

    /** A line on vanilla's action bar, white, or red for a warning. */
    public static void say(Component line, boolean warning) {
        Minecraft minecraft = Minecraft.getInstance();
        Component shown = warning ? line.copy().withStyle(ChatFormatting.RED) : line;
        minecraft.gui.setOverlayMessage(shown, false);
    }

    // ---------------------------------------------------------------------------------------------- charge
    static int theme() {
        StandSkin skin = StandSkinsLoader.getCurSkin();
        return skin != null ? skin.getColor() & 0xFFFFFF : THEME;
    }

    /** Gui.renderCrosshair's attack indicator: 16 x 4 under the crosshair, or the full sprite; here in a colour. */
    private static void charge(GuiGraphics g, Charge charge, long now, float partial) {
        float progress = charge.progress(now, partial);
        int colour = charge.affordable() ? theme() : SHORT;
        int x = g.guiWidth() / 2 - 8;
        int y = g.guiHeight() / 2 - 7 + 16;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        tint(g, colour, 1F);
        if (progress >= 1F && charge.affordable()) {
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

    /** The action-bar line during a charge: what, at whom, how much; the shortfall in red; "ready" when it is. */
    static Component chargeLine(Charge charge, long now) {
        String total = OwText.souls(charge.total());
        MutableComponent line;
        if (charge.blackHole()) {
            line = Component.translatable("hud.rotp_twoh.charge.black_hole", total);
        }
        else if (charge.batch()) {
            line = Component.translatable("hud.rotp_twoh.charge.batch", charge.count(), total);
        }
        else if (charge.targetName() != null) {
            line = Component.translatable("hud.rotp_twoh.charge.quick", charge.targetName(), total);
        }
        else {
            line = Component.literal(total);
        }
        if (!charge.affordable()) {
            long missing = Math.max(0, charge.total() - TwohClientState.souls());
            line.append(" · ").append(Component.translatable("hud.rotp_twoh.overwrite.short", OwText.souls(missing)));
            return line.withStyle(ChatFormatting.RED);
        }
        if (charge.progress(now, 0F) >= 1F) {
            line.append(" · ").append(Component.translatable("hud.rotp_twoh.charge.ready"));
        }
        return line;
    }

    // ---------------------------------------------------------------------------------------------- results
    /** A success flashes the full indicator once in its group's colour (a revive in gold), fading out. */
    private static void result(GuiGraphics g, ResultFlash flash, long now, float partial) {
        if (!flash.result().succeeded()) {
            return;
        }
        float age = (now - flash.at()) + partial;
        float fade = 1F - Math.min(1F, age / OwState.RESULT_TICKS);
        if (fade <= 0F) {
            return;
        }
        int colour = OwFeedback.isRevive(flash.result()) ? REVIVE : flash.result().group().colour & 0xFFFFFF;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        tint(g, colour, fade);
        g.blitSprite(INDICATOR_FULL, g.guiWidth() / 2 - 8, g.guiHeight() / 2 - 7 + 16, 16, 16);
        g.setColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }

    private static void tint(GuiGraphics g, int rgb, float alpha) {
        g.setColor(((rgb >> 16) & 0xFF) / 255F, ((rgb >> 8) & 0xFF) / 255F, (rgb & 0xFF) / 255F, alpha);
    }

    // ---------------------------------------------------------------------------------------------- warnings
    /** "Someone is charging an overwrite at you", with « or » toward the caster as vanilla's subtitles point. */
    static Component targetedLine(Minecraft minecraft, Vec3 from) {
        Vec3 eye = minecraft.player.getEyePosition();
        float toCaster = (float) Math.toDegrees(Math.atan2(-(from.x - eye.x), from.z - eye.z));
        int side = HudPlacement.side(Mth.wrapDegrees(toCaster - minecraft.player.getYRot()));
        Component text = Component.translatable("hud.rotp_twoh.targeted");
        return switch (side) {
            case HudPlacement.LEFT -> Component.literal("« ").append(text);
            case HudPlacement.RIGHT -> Component.empty().append(text).append(" »");
            default -> text;
        };
    }

    // ---------------------------------------------------------------------------------------------- effect icons
    /**
     * After vanilla's own effect icons (Gui.renderEffects): on the beneficial row Heaven Armament first, then the time
     * effects this player is immune to; the states written on him on the harmful row (a realm-bound one in the ambient
     * frame, since it ends when he leaves the realm). Hidden, as vanilla's are, while the inventory lists effects.
     */
    private static void effects(GuiGraphics g, Minecraft minecraft) {
        List<StateOnMe> states = OwState.statesOnMe();
        List<OwHudState.Immunity> immune = OwHudState.immunities();
        long now = minecraft.level.getGameTime();
        Armament.Entry armament = Armament.of(minecraft.player.getId(), now);
        if (states.isEmpty() && immune.isEmpty() && armament == null) {
            return;
        }
        if (minecraft.screen instanceof EffectRenderingInventoryScreen<?> screen && screen.canSeeEffects()) {
            return;
        }
        int good = 0;
        int bad = 0;
        for (MobEffectInstance effect : minecraft.player.getActiveEffects()) {
            if (effect.showIcon()) {
                if (effect.getEffect().value().isBeneficial()) {
                    good++;
                }
                else {
                    bad++;
                }
            }
        }
        boolean demo = minecraft.isDemo();
        int width = g.guiWidth();
        RenderSystem.enableBlend();
        int room = HudPlacement.effectRoom(width, good);
        int slot = 0;
        if (armament != null && room > 0) {
            int x = HudPlacement.effectX(width, good, slot++);
            int y = HudPlacement.effectY(false, demo);
            g.blitSprite(armament.permanent() ? EFFECT_FRAME_AMBIENT : EFFECT_FRAME, x, y, 24, 24);
            g.blitSprite(ARMAMENT, x + 3, y + 3, 18, 18);
            // where vanilla draws a stack's count: white with its shadow, its right edge two pixels in from the frame
            String count = Armament.label(armament, now);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(minecraft.font, count, x + 22 - minecraft.font.width(count), y + 14, 0xFFFFFFFF, true);
            g.pose().popPose();
        }
        for (int i = 0; i < immune.size() && slot < room; i++) {
            int x = HudPlacement.effectX(width, good, slot++);
            int y = HudPlacement.effectY(false, demo);
            g.blitSprite(EFFECT_FRAME, x, y, 24, 24);
            g.blitSprite(sprite("overwrite/effect/" + immune.get(i).kind()), x + 3, y + 3, 18, 18);
        }
        room = HudPlacement.effectRoom(width, bad);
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
}
