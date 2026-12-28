package rotp.addons.tomboftheboom.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.ui.marker.MarkerRenderer;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStandAbilities;

/**
 * Your blood on creatures within 20 blocks: one to three drops for the stacks on a magnet, one faint drop for a stain
 * left after its magnet was released (the client is not told that stain's stacks).
 */
final class TombBloodMarker extends MarkerRenderer {
    private static final double RANGE = 20.0D;
    private static final int IRON_GRAY = 0xFF8C9298;
    private static final int FAINT = 0x99FFFFFF;
    private static final ResourceLocation DROPS = JojoMod.resLoc("textures/icons/blood_drops.png");
    // the three drops of blood_drops.png (16 x 16): top, left, right
    private static final GuiIcon TOP = new GuiIcon(DROPS, 7, 1, 5, 7, 16, 16);
    private static final GuiIcon LEFT = new GuiIcon(DROPS, 1, 6, 5, 7, 16, 16);
    private static final GuiIcon RIGHT = new GuiIcon(DROPS, 10, 8, 5, 7, 16, 16);

    private final List<MarkerInstance> stains = new ArrayList<>();
    private final Map<UUID, Integer> tiers = new HashMap<>();

    TombBloodMarker(Minecraft mc) {
        super(IRON_GRAY, (ResourceLocation) null, mc);
        renderThroughBlocks = false;
    }

    @Override
    protected boolean shouldRender() {
        return mc.player != null && mc.level != null && TombOfTheBoomAddon.hasStand(mc.player);
    }

    @Override
    protected void updatePositions(List<MarkerInstance> list, float partialTick) {
        tiers.clear();
        CompoundTag view = Magnetism.snapshot(mc.player);
        for (int i = 0; view.hasUUID("mark" + i); i++) {
            tiers.put(view.getUUID("mark" + i), view.getInt("tier" + i));
        }
        fillWithStandEffectTargets(stains, partialTick, ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get(), RANGE, mc, false);
        try {
            for (MarkerInstance stain : stains) {
                Entity target = getMarkerStandEffect(stain).map(effect -> effect.getTarget()).orElse(null);
                if (target == null) continue;
                Integer tier = tiers.get(target.getUUID());
                list.add(new Drops(entityMarkerPos(target, partialTick), tier == null ? 0 : tier));
            }
        } finally {
            // The scratch list must not keep the last world's entities alive after leaving it.
            stains.clear();
        }
    }

    @Override
    protected void renderIcon(PoseStack poseStack, MarkerInstance marker, float partialTick, StandSkin standSkin) {
        int tier = marker instanceof Drops drops ? drops.tier : 0;
        if (tier <= 0) {
            TOP.render(poseStack, 7, 4, FAINT);
            return;
        }
        if (tier != 2) TOP.render(poseStack, 7, tier == 1 ? 4 : 1);
        if (tier >= 2) {
            LEFT.render(poseStack, 1, 6);
            RIGHT.render(poseStack, 10, 8);
        }
    }

    private static final class Drops extends MarkerInstance {
        final int tier;

        Drops(Vec3 pos, int tier) {
            super(pos);
            this.tier = tier;
        }
    }
}
