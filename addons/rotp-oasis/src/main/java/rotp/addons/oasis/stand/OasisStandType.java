package rotp.addons.oasis.stand;

import com.google.gson.JsonElement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** A suit: its entity is never seen, cannot be steered and does not leap; the wearer does all that himself. */
public final class OasisStandType extends EntityStandType {
    public OasisStandType(StandStats stats, MovesetBuilder moveset, EntityType<? extends StandEntity> controller, ResourceLocation id) {
        super(stats, moveset, controller, id);
        beWorn();
    }

    @Override
    public void applyConfig(JsonElement json) {
        super.applyConfig(json);
        entityType.reset();
        beWorn();
    }

    @Override
    public void restoreDefaults() {
        super.restoreDefaults();
        beWorn();
    }

    @Override
    public boolean canLeap() {
        return false;
    }

    private void beWorn() {
        standControlType(StandControlType.PHENOMENON);
        manualControl(false);
        distanceStrengthDecay(false);
        standLeapEnabled = false;
    }
}
