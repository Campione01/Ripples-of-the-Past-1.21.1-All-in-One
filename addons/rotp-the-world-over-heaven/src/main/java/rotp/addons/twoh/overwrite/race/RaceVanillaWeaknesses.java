package rotp.addons.twoh.overwrite.race;

import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Zombie;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.entity.EntityWeaknesses;

public final class RaceVanillaWeaknesses {
    public static final ResourceLocation DAYLIGHT_FIRE = TheWorldOverHeavenAddon.id("vanilla_daylight_fire");
    public static final ResourceLocation FULL = TheWorldOverHeavenAddon.id("full");

    private RaceVanillaWeaknesses() {}

    public static void register() {
        EntityWeaknesses.register(new EntityWeaknesses.Definition(DAYLIGHT_FIRE,
                Component.translatable("weakness.rotp_twoh.vanilla_daylight_fire"), RaceVanillaWeaknesses::burnsInDaylight,
                List.of(new EntityWeaknesses.Grade(FULL, Component.translatable("weakness.rotp_twoh.grade.full")))));
    }

    private static boolean burnsInDaylight(LivingEntity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals("minecraft")
                && !entity.fireImmune() && (entity instanceof AbstractSkeleton || entity instanceof Phantom
                        || entity instanceof Zombie && !(entity instanceof Husk));
    }
}
