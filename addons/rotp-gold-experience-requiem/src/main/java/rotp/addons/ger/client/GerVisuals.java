package rotp.addons.ger.client;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

final class GerVisuals {
    private GerVisuals() {}

    /** The Stand that user has out on this client, null for none. */
    @Nullable
    static StandEntity standOf(
            @Nullable Level level,
            @Nullable UUID ownerUuid) {
        Player owner = level != null && ownerUuid != null
                ? level.getPlayerByUUID(ownerUuid)
                : null;
        StandPower power = owner != null
                ? StandPower.get(owner)
                : null;
        StandEntity controller = power != null
                && power.hasPower()
                && power.isSummoned()
                && power.getSummonedStandEntity()
                        instanceof StandEntity stand
                ? stand
                : null;
        return controller != null
                && controller.isAlive()
                && !controller.isRemoved()
                ? controller
                : null;
    }

    @Nullable
    static StandVisualContext forOwnerUuid(
            Level level,
            UUID ownerUuid,
            float partialTick) {
        StandEntity controller = standOf(level, ownerUuid);
        if (controller == null) {
            return null;
        }
        float lifecycleAlpha = controller.clientStuff != null
                ? controller.clientStuff.getAlpha(
                        controller, partialTick)
                : 1.0F;
        return StandVisualContext.world(
                controller, lifecycleAlpha);
    }
}
