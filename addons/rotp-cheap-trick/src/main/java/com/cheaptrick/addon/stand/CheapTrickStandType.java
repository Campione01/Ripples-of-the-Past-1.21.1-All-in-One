package com.cheaptrick.addon.stand;

import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.NoSummonStandType;

public final class CheapTrickStandType extends NoSummonStandType {
    public CheapTrickStandType(ResourceLocation id) {
        super(new CurseStats(), new MovesetBuilder(), id);
        nonEntityStandControlPolicy(StandControlType.AUTOMATIC, false, false);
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
