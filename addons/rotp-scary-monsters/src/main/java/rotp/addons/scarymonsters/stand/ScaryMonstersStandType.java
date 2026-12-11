package rotp.addons.scarymonsters.stand;

import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;
import com.google.gson.JsonElement;

import javax.annotation.Nullable;

import rotp.addons.scarymonsters.ScaryInfections;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

public final class ScaryMonstersStandType extends EntityStandType {
    public ScaryMonstersStandType(
            StandStats stats,
            MovesetBuilder moveset,
            EntityType<? extends StandEntity> entityType,
            ResourceLocation id) {
        super(stats, moveset, entityType, id);
        enforcePolicy();
    }

    @Override
    public void applyConfig(JsonElement json) {
        super.applyConfig(json);
        enforcePolicy();
    }

    @Override
    public void restoreDefaults() {
        super.restoreDefaults();
        enforcePolicy();
    }

    @Override
    public StandTypePersistentData newDataInstance() {
        return new StandTypePersistentData(this) {
            @Override
            public void onPowerCleared(Power<?> userPower, @Nullable PowerType newType) {
                super.onPowerCleared(userPower, newType);
                if (userPower.getUser() instanceof ServerPlayer owner) ScaryInfections.cancelOwner(owner);
            }
        };
    }

    private void enforcePolicy() {
        standControlType(StandControlType.HYBRID_FORM);
        manualControl(false);
        distanceStrengthDecay(false);
    }
}
