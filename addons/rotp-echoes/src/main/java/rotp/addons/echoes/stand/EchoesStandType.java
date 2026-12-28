package rotp.addons.echoes.stand;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import rotp.addons.echoes.state.EchoesActData;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class EchoesStandType extends EntityStandType {
    EchoesStandType(StandStats stats, MovesetBuilder moveset, EntityType<? extends StandEntity> entity,
            ResourceLocation id) {
        super(stats, moveset, entity, id);
    }

    @Override
    public EchoesActData newDataInstance() {
        return new EchoesActData(this);
    }
}
