package com.cheaptrick.addon.stand;

import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.logic.CheapTrickManager;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

public final class CheapTrickStandType extends NoSummonStandType {
    public CheapTrickStandType(ResourceLocation id) {
        super(new CurseStats(), new MovesetBuilder(), id);
        nonEntityStandControlPolicy(StandControlType.AUTOMATIC, false, false);
    }

    @Override
    public boolean keepOnDeath(StandPower power) {
        return CheapTrickManager.isCarrier(power.getUser()) || super.keepOnDeath(power);
    }

    @Override
    public StandTypePersistentData newDataInstance() {
        return new StandTypePersistentData(this) {
            @Override
            public void onPowerGiven(Power<?> power, @Nullable PowerType oldType, @Nullable PowerData oldData) {
                super.onPowerGiven(power, oldType, oldData);
                if (power.getUser() instanceof ServerPlayer player) {
                    CheapTrickManager.onMirrorGranted(player);
                }
            }
        };
    }

    private static final class CurseStats extends StandStats {
        private CurseStats() {
            super(0, 0, 1, 1, 0, 0);
        }

        @Override
        public double getRandomWeight() {
            if (!CheapTrickConfig.enabled()) {
                return 0;
            }
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null && server.isSameThread() && server.overworld() != null
                    && CheapTrickData.get(server).hasCarrier()) {
                return 0;
            }
            return CheapTrickConfig.arrowWeight();
        }

        @Override
        public double randomWeight() {
            return getRandomWeight();
        }

        @Override
        public double getValue(StatWithValue field) {
            return field == StatWithValue.RANDOM_WEIGHT ? getRandomWeight() : super.getValue(field);
        }
    }
}
