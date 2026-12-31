package rotp.core.impl.stands.goldexperience.client;

import java.util.List;
import java.util.Optional;

import rotp.core.api.stand.StandUserSize;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.creature.ClientCreatureSquad;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.ui.marker.MarkerRenderer;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceRevertLifeformAbility;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.UserStandEffects;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

public class GoldExperienceLifeformMarker extends MarkerRenderer {
    public static final double LIFEFORM_MARKER_RANGE = 128.0;

    public GoldExperienceLifeformMarker(Minecraft mc) {
        super(JojoMod.resLoc("textures/icons/soul_cloud.png"), mc);
        renderThroughBlocks = false;
        useStandSkinColor = true;
    }

    @Override
    protected boolean shouldRender() {
        return !GoldExperienceLifeformRevertMarker.shouldShowRevertMarkers();
    }

    @Override
    protected void updatePositions(List<MarkerInstance> list, float partialTick) {
        updateGELifeformMarkers(list, partialTick, mc, false);
    }

    @Override
    protected void renderIcon(PoseStack poseStack, MarkerInstance marker, float partialTick, StandSkin standSkin) {
    }

    @Override
    protected void renderIconOnBorder(PoseStack poseStack, MarkerInstance marker, float partialTick) {
        getCreatedLifeformTarget(marker).ifPresent(target -> {
            if (target instanceof GETransformationEntity transformation) {
                Entity transformationTarget = transformation.getTransformationTarget();
                if (transformationTarget != null) {
                    renderTransformationProgress(poseStack, transformation, ClientUtil.partialTick(transformation));
                    EntityTypeIcon.renderIcon(transformationTarget.getType(), poseStack, 0, 0);
                }
            }
            else {
                EntityTypeIcon.renderIcon(target.getType(), poseStack, 0, 0);
            }
        });
    }

    private static void renderTransformationProgress(PoseStack poseStack, GETransformationEntity transformation, float partialTick) {
        int duration = transformation.getDuration();
        if (duration <= 0) {
            return;
        }
        float ratio = Math.min(transformation.getTfProgressTime(partialTick) / duration, 1.0F);
        BlitFloat.blitRadial(poseStack, Minecraft.getInstance(), MarkerRenderer.MARKER_BORDER.file,
                -8, -4, 32, 32, 0, -(float) Math.PI / 2, ratio, 0x99FFFFFF);
    }

    static void updateGELifeformMarkers(List<MarkerInstance> list, float partialTick, Minecraft mc, boolean highlightLookedAt) {
        StandPower stand = ClientPowerCache.getPower(PowerClass.STAND);
        if (stand != null && mc.player != null) {
            // outlined: the one a press of Revert turns back at once (aimed at none, the press opens the menu), and the
            // members of his squad (the Order ability)
            GECreatedLifeformEffect aimed = highlightLookedAt
                    ? GoldExperienceRevertLifeformAbility.findAimedLifeform(stand, mc.player).orElse(null) : null;
            UserStandEffects.getEffectsInRange(stand, ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get(),
                    LIFEFORM_MARKER_RANGE * StandUserSize.stand(mc.player).rangeScale(), mc.player).forEach(effect -> list.add(new MarkerInstance(
                            entityMarkerPos(effect.getTarget(), partialTick),
                            effect == aimed || effect.countsTowardLimit(mc.player.level().getGameTime())
                                    && ClientCreatureSquad.contains(effect.getTarget()), Optional.of(effect))));
        }

        for (MarkerInstance marker : list) {
            getCreatedLifeformTarget(marker).ifPresent(target -> {
                if (target instanceof GETransformationEntity transformation) {
                    Entity transformationTarget = transformation.getTransformationTarget();
                    if (transformationTarget != null) {
                        setMarkerPos(marker, drawnPosition(transformation)
                                .add(0, transformationTarget.getBbHeight() * 1.1, 0));
                    }
                }
            });
        }
    }

    static Optional<Entity> getCreatedLifeformTarget(MarkerInstance marker) {
        return getMarkerStandEffect(marker)
                .filter(GECreatedLifeformEffect.class::isInstance)
                .map(GECreatedLifeformEffect.class::cast)
                .map(GECreatedLifeformEffect::getTarget);
    }
}
