package rotp.addons.badcompany;

import java.util.List;
import java.util.UUID;

import rotp.addons.badcompany.entity.BadCompanyMineEntity;
import rotp.addons.badcompany.entity.BadCompanyUnitEntity;
import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Bad Company's rows of the Disabler table (R773): BC1 the units of another owner in range are discarded, which
 * tells their Stand that the member is gone; BC2 the mines of another owner in range are discarded without
 * detonating. The bullets and missiles are the core's (BC3).
 */
@EventBusSubscriber(modid = BadCompanyAddon.MOD_ID)
public final class BadCompanyNullification {
    private BadCompanyNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        UUID caster = event.getCaster().getUUID();
        List<BadCompanyUnitEntity> units = level.getEntitiesOfClass(BadCompanyUnitEntity.class, event.getRegion(),
                unit -> unit.isAlive() && !unit.isOwnedBy(caster));
        for (BadCompanyUnitEntity unit : units) {
            unit.discard();
        }
        List<BadCompanyMineEntity> mines = level.getEntitiesOfClass(BadCompanyMineEntity.class, event.getRegion(),
                mine -> mine.isAlive() && !mine.isOwnedBy(caster));
        for (BadCompanyMineEntity mine : mines) {
            mine.discard();
        }
    }
}
