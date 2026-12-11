package rotp.addons.twoh.client.marks;

import java.util.List;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.ui.marker.MarkerRenderer;
import rotp.core.client.ui.utils.GuiIcon;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The touch marks a TWOH user leaves on living things (frontend brief 8), shown only to that user: the core's marker
 * pin in the Stand skin's colour with our mark inside, over each marked entity. One look for every mark (there are no
 * levels); a quill notch when an assignment waits on it; a gold frame and the core's outline on the Truth Page's
 * selected target. Depth-tested, so a mark never shows through walls (the 1.16.5 one did). A mark with an end blinks
 * in its last three seconds.
 */
public final class TouchMarkRenderer extends MarkerRenderer {
    private static final GuiIcon MARK = icon("overwrite_mark");
    private static final GuiIcon MARK_WAITING = icon("overwrite_mark_waiting");
    private static final GuiIcon MARK_SELECTED = icon("overwrite_mark_selected");
    private static final int BLINK_TICKS = 60;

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
        for (int id : TwohClientState.markedIds()) {
            long left = TwohClientState.markTicksLeft(id);
            if (left < 0) {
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
            list.add(new Mark(entityMarkerPos(entity, partialTick), id == selected, id));
        }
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
    }
}
