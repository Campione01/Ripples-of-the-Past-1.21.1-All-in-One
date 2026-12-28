package rotp.addons.wired.client;

import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import rotp.addons.wired.WiredAddon;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.client.screen.PaperKit;

/** The winch setting on paper: the outer jaw and the open mouth side by side, each drawn on the player's own head. */
public final class WiredMouthScreen extends Screen {
    static final String KEY = "rotp_wired.configuration.wiredMouth";
    static final String PAGE = "rotp_wired.configuration.winchLook";
    static final String JAW = "rotp_wired.screen.mouth.jaw";
    static final String OPEN = "rotp_wired.screen.mouth.open";
    private static final float HEAD_SCALE = 88F;

    @Nullable private final Screen parent;
    private final HoverTip hover = HoverTip.onPaper();
    private WiredMouthLayout layout;
    @Nullable private ModelPart head;
    @Nullable private ModelPart hat;

    public WiredMouthScreen(@Nullable Screen parent) {
        super(Component.translatable("rotp_wired.configuration.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        layout = WiredMouthLayout.of(width, height);
        ModelPart player = minecraft.getEntityModels().bakeLayer(ModelLayers.PLAYER);
        head = player.getChild("head");
        hat = player.getChild("hat");
        WiredMouthLayout.Rect done = layout.done();
        addRenderableWidget(new PaperKit.Action(done.x(), done.y(), done.w(), done.h(), CommonComponents.GUI_DONE,
                this::onClose));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        WiredMouthLayout.Rect window = layout.window();
        RenderSystem.enableBlend();
        graphics.blitSprite(PaperKit.WINDOW, window.x(), window.y(), window.w(), window.h());
        RenderSystem.disableBlend();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        WiredMouthLayout.Rect window = layout.window();
        int titleX = window.x() + 10;
        GuiIcon icon = standIcon();
        if (icon != null) {
            RenderSystem.enableBlend();
            icon.render(graphics.pose(), window.x() + 8, window.y() + 6, 14, 14, 0xFFFFFFFF);
            RenderSystem.disableBlend();
            titleX += 17;
        }
        PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, title.getString(),
                window.x() + window.w() - 10 - titleX)), titleX, window.y() + 10, PaperKit.INK);
        graphics.fill(window.x() + 8, window.y() + WiredMouthLayout.HEADER - 2, window.x() + window.w() - 8,
                window.y() + WiredMouthLayout.HEADER - 1, PaperKit.LINE_SOFT);

        boolean mouth = WiredAddon.MOUTH.get();
        card(graphics, layout.jaw(), false, !mouth, mouseX, mouseY);
        card(graphics, layout.mouth(), true, mouth, mouseX, mouseY);

        WiredMouthLayout.Rect note = layout.note();
        List<FormattedCharSequence> lines = Language.getInstance().has(KEY + ".tooltip")
                ? CjkText.split(font, Component.translatable(KEY + ".tooltip"), note.w()) : List.of();
        for (int i = 0; i < lines.size() && i < WiredMouthLayout.NOTE_LINES; i++) {
            PaperKit.text(graphics, font, lines.get(i), note.x(), note.y() + i * 10, PaperKit.INK_SOFT);
        }
        hover.render(graphics, font, mouseX, mouseY);
    }

    private void card(GuiGraphics graphics, WiredMouthLayout.Rect card, boolean open, boolean chosen, int mouseX,
            int mouseY) {
        boolean hot = card.contains(mouseX, mouseY);
        PaperKit.pressable(graphics, card.x(), card.y(), card.w(), card.h(),
                chosen ? PaperKit.Press.SUNKEN : PaperKit.Press.RAISED, hot && !chosen);
        if (chosen) {
            graphics.renderOutline(card.x(), card.y(), card.w(), card.h(), PaperKit.INK);
        }
        graphics.enableScissor(card.x() + 1, card.y() + 1, card.x() + card.w() - 1,
                card.y() + card.h() - WiredMouthLayout.LABEL_HEIGHT);
        preview(graphics, open, card.x() + card.w() / 2F, card.y() + card.h() - WiredMouthLayout.LABEL_HEIGHT - 26F);
        graphics.disableScissor();
        WiredMouthLayout.Rect label = WiredMouthLayout.label(card);
        String key = open ? OPEN : JAW;
        String name = Component.translatable(key).getString();
        String text = PaperKit.oneLine(font, name, label.w());
        int textX = label.x() + (label.w() - font.width(text)) / 2;
        PaperKit.text(graphics, font, Component.literal(text), textX, label.y() + 3, chosen ? PaperKit.INK : PaperKit.INK_SOFT);
        if (chosen) {
            graphics.fill(textX, label.y() + 12, textX + font.width(text), label.y() + 13, PaperKit.INK);
        }
        if (!text.equals(name)) {
            hover.offer(key, card.x(), card.y(), card.w(), card.h(), mouseX, mouseY, () -> List.of(Component.literal(name)));
        }
    }

    // the head turned three quarters towards the reader, swaying a little, with the winch as the player wears it
    private void preview(GuiGraphics graphics, boolean open, float x, float y) {
        WiredRig.Parts parts = WiredRig.parts;
        if (parts == null || head == null || hat == null) {
            return;
        }
        ResourceLocation skin = minecraft.getSkinManager().getInsecureSkin(minecraft.getGameProfile()).texture();
        float sway = Mth.sin((Util.getMillis() % 8000L) / 8000F * Mth.TWO_PI) * 12F;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 150F);
        pose.scale(HEAD_SCALE, HEAD_SCALE, -HEAD_SCALE);
        pose.mulPose(Axis.XP.rotationDegrees(-14F));
        pose.mulPose(Axis.YP.rotationDegrees(32F + sway));
        Lighting.setupForEntityInInventory();
        MultiBufferSource.BufferSource buffers = graphics.bufferSource();
        int light = LightTexture.FULL_BRIGHT;
        head.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(skin)), light, OverlayTexture.NO_OVERLAY);
        hat.render(pose, buffers.getBuffer(RenderType.entityTranslucent(skin)), light, OverlayTexture.NO_OVERLAY);
        ModelPart anchor = open ? parts.mouth() : parts.winch();
        ModelPart drum = anchor.getChild("drum");
        float drumTurn = drum.xRot;
        drum.xRot = 0F;
        ModelPart jaw = open ? anchor.getChild("jaw_lower") : null;
        float jawTurn = jaw != null ? jaw.xRot : 0F;
        boolean left = jaw != null && jaw.getChild("hook_left").visible;
        boolean right = jaw != null && jaw.getChild("hook_right").visible;
        try {
            if (jaw != null) {
                jaw.xRot = 13F * Mth.DEG_TO_RAD;
                jaw.getChild("hook_left").visible = true;
                jaw.getChild("hook_right").visible = true;
                ModelPart chin = jaw.getChild("jaw_skin");
                pose.pushPose();
                jaw.translateAndRotate(pose);
                chin.visible = true;
                chin.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(skin)), light, OverlayTexture.NO_OVERLAY);
                chin.visible = false;
                pose.popPose();
            }
            anchor.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(WiredRig.MOUTH)), light,
                    OverlayTexture.NO_OVERLAY);
            graphics.flush();
        }
        finally {
            drum.xRot = drumTurn;
            if (jaw != null) {
                jaw.xRot = jawTurn;
                jaw.getChild("hook_left").visible = left;
                jaw.getChild("hook_right").visible = right;
            }
            Lighting.setupFor3DItems();
            pose.popPose();
        }
    }

    @Nullable
    private static GuiIcon standIcon() {
        StandSkinsLoader skins = StandSkinsLoader.getInstance();
        StandSkin skin = skins != null ? skins.getDefaultSkin(WiredAddon.WIRED.getId()) : null;
        return skin != null ? skin.getStandIcon() : null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        if (button == 0 && (layout.jaw().contains(mouseX, mouseY) || layout.mouth().contains(mouseX, mouseY))) {
            choose(layout.mouth().contains(mouseX, mouseY));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hover.cancel();
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void choose(boolean open) {
        if (WiredAddon.MOUTH.get() != open) {
            // WiredInput tells the server on its next tick
            WiredAddon.MOUTH.set(open);
            WiredAddon.MOUTH.save();
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1F));
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
