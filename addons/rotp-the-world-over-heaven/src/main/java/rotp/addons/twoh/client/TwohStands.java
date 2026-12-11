package rotp.addons.twoh.client;

import java.util.Optional;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Which Stand an entity has, as this client knows it. */
public final class TwohStands {
    public static final ResourceLocation THE_WORLD = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "the_world");
    public static final ResourceLocation TWOH =
            ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "the_world_over_heaven");

    private TwohStands() {}

    public static Optional<ResourceLocation> standId(LivingEntity entity) {
        if (entity == null) {
            return Optional.empty();
        }
        return StandPower.getOptional(entity).flatMap(StandPower::getStandInstance).filter(StandInstance::standExists)
                .map(StandInstance::getStandId);
    }

    public static boolean isTheWorld(LivingEntity entity) {
        return standId(entity).map(THE_WORLD::equals).orElse(false);
    }

    public static boolean isTwoh(LivingEntity entity) {
        return standId(entity).map(TWOH::equals).orElse(false);
    }

    /**
     * This client's player or his own Stand: never on the Marks list and never marked overhead; writing on himself
     * goes through the Self tab (owner, 2026-11-26).
     */
    public static boolean isSelfOrOwnStand(Entity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        return entity != null && minecraft.player != null && (entity == minecraft.player
                || entity instanceof StandEntity stand && stand.getUser() == minecraft.player);
    }

    /** By entity id, for the marks the server lists; an id this client does not track is not his. */
    public static boolean isSelfOrOwnStand(int entityId) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && isSelfOrOwnStand(minecraft.level.getEntity(entityId));
    }
}
