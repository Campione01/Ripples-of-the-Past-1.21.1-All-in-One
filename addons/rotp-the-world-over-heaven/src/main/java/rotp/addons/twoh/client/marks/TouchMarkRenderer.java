package rotp.addons.twoh.client.marks;

import java.util.List;
import java.util.Set;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.inplace.InPlaceHud;
import rotp.addons.twoh.client.overwrite.inplace.QuickStrip;
import rotp.addons.twoh.client.overwrite.inplace.TargetLines;
import rotp.addons.twoh.client.overwrite.page.TruthPageScreen;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForms;
import rotp.addons.twoh.client.overwrite.quick.QuickRing;
import rotp.core.api.client.WorldOnScreen;
import rotp.core.api.client.WorldOnScreen.Area;
import rotp.core.api.client.WorldOnScreen.Spot;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.ui.marker.ActionBarClearance;
import rotp.core.client.ui.marker.MarkerRenderer;
import rotp.core.client.ui.utils.GuiIcon;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The touch marks a TWOH user leaves on living things (frontend brief 8), shown only to that user: the core's marker
 * pin in the Stand skin's colour with our mark inside, at half the core's size, over each marked entity. It is there for
 * a moment when the mark is set, and after that only while they choose what to write or whom to write on, which is when
 * they need to know who is marked; a target with its words beside it needs no sign. One look for every mark (there are no
 * levels); a quill notch when an assignment waits on it; a gold frame and the core's outline on the Truth Page's
 * selected target. Depth-tested, so a mark never shows through walls (the 1.16.5 one did), and hardly to be seen under a
 * part of the HUD. A mark with an end blinks in its last three seconds.
 */
public final class TouchMarkRenderer extends MarkerRenderer {
    private static final GuiIcon MARK = icon("overwrite_mark");
    private static final GuiIcon MARK_WAITING = icon("overwrite_mark_waiting");
    private static final GuiIcon MARK_SELECTED = icon("overwrite_mark_selected");
    private static final int BLINK_TICKS = 60;
    /** For how long a mark that has just been set shows by itself. */
    private static final int SET_SHOWN_MS = 2000;
    private static final float SIZE = 0.5F;
    /** Over the point where the core sets a marker's tip: a chicken's head reaches out of its box. */
    private static final double HIGHER_BLOCKS = 0.25;
    /** How high the core draws a marker over its tip, for each of its {@link #markerScale}, in blocks. */
    private static final double HEIGHT = 32 * 0.8;
    /** Half of the pin's width, by its height. */
    private static final double HALF_WIDTH = 0.375;

    public TouchMarkRenderer(Minecraft mc) {
        super(MARK, null, mc);
        this.useStandSkinColor = true;
        this.renderThroughBlocks = false;
    }

    private static GuiIcon icon(String name) {
        return new GuiIcon(ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID,
                "textures/misc/" + name + ".png"), 16, 16);
    }

    @Override
    protected boolean shouldRender() {
        return mc.player != null && mc.level != null && TwohClientState.hasMarks() && TwohStands.isTwoh(mc.player)
                && !OwState.twohDisabled();
    }

    @Override
    protected void updatePositions(List<MarkerInstance> list, float partialTick) {
        int selected = OwState.selectedMarkEntity();
        boolean book = mc.screen instanceof TruthPageScreen;
        boolean choosing = QuickRing.isOpen() || QuickStrip.isOpen();
        for (int id : TwohClientState.markedIds()) {
            long left = TwohClientState.markTicksLeft(id);
            if (left < 0) {
                continue;
            }
            // the book has taken the place of any words
            if (!book && (TargetLines.isAbout(id) || !choosing && TwohClientState.markAgeMs(id) >= SET_SHOWN_MS)) {
                continue;
            }
            Entity entity = mc.level.getEntity(id);
            if (entity == null || !entity.isAlive() || TwohStands.isSelfOrOwnStand(entity)) {
                continue;
            }
            // two hard steps a second, for the last three seconds
            if (left < BLINK_TICKS && left / 5 % 2 == 1) {
                continue;
            }
            // a walking portal is larger than the being it is
            var portal = PortalForms.of(entity);
            Vec3 tip = portal == null ? entityMarkerPos(entity, partialTick).add(0, HIGHER_BLOCKS, 0)
                    : portal.over(mc.level, entity.getPosition(partialTick), HIGHER_BLOCKS);
            if (tip != null) {
                list.add(new Mark(tip, id == selected, id));
            }
        }
    }

    @Override
    protected void renderAt(PoseStack poseStack, MarkerInstance marker, Camera camera, Vec3 diff, float partialTick,
            StandSkin standSkin, int color) {
        float strength = RenderSystem.getShaderColor()[3];
        // the HUD comes after it and is mostly glass, through which it would be as bright as what stands on that
        boolean pale = strength > ActionBarClearance.UNDER_MESSAGE && isUnderTheHud(((Mark) marker).tip(),
                new Vec3(camera.getUpVector()).scale(HEIGHT * markerScale(diff.length()) * SIZE));
        boolean blend = pale && GL11.glIsEnabled(GL11.GL_BLEND);
        if (pale) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1, 1, 1, ActionBarClearance.UNDER_MESSAGE);
        }
        poseStack.pushPose();
        // about its tip, which stays where it is
        poseStack.translate(diff.x, diff.y, diff.z);
        poseStack.scale(SIZE, SIZE, 1);
        poseStack.translate(-diff.x, -diff.y, -diff.z);
        super.renderAt(poseStack, marker, camera, diff, partialTick, standSkin, color);
        poseStack.popPose();
        if (pale) {
            RenderSystem.setShaderColor(1, 1, 1, strength);
            if (!blend) {
                RenderSystem.disableBlend();
            }
        }
    }

    /** @param up from its tip to its upper edge, in the world */
    private static boolean isUnderTheHud(Vec3 tip, Vec3 up) {
        Spot foot = WorldOnScreen.of(tip);
        Spot head = WorldOnScreen.of(tip.add(up));
        if (foot == null || head == null) {
            return false;
        }
        double half = HALF_WIDTH * (foot.y() - head.y());
        Area sign = new Area(foot.x() - half, head.y(), foot.x() + half, foot.y(), false);
        return QuickRing.covers(sign) || InPlaceHud.drawn(Set.of()).stream().anyMatch(part -> part.x() < sign.right()
                && part.right() > sign.left() && part.y() < sign.bottom() && part.bottom() > sign.top());
    }

    @Override
    protected void renderIcon(PoseStack poseStack, MarkerInstance marker, float partialTick, StandSkin standSkin) {
        int id = marker instanceof Mark mark ? mark.entityId : -1;
        GuiIcon icon = id == OwState.selectedMarkEntity() && id != -1 ? MARK_SELECTED
                : TwohClientState.markWaiting(id) ? MARK_WAITING : MARK;
        icon.render(poseStack, 0, 0);
    }

    private static final class Mark extends MarkerInstance {
        final int entityId;

        Mark(Vec3 pos, boolean outlined, int entityId) {
            super(pos, outlined);
            this.entityId = entityId;
        }

        Vec3 tip() {
            return pos;
        }
    }
}
