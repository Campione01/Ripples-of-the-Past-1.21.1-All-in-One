package rotp.addons.twoh.overwrite.race;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Zombie;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.race.mixin.ZombieSunInvoker;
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

    /** By what the game itself lets burn, and every mod's creature made of one of these. */
    public static boolean burnsInDaylight(LivingEntity entity) {
        return !entity.fireImmune() && (entity instanceof AbstractSkeleton || entity instanceof Phantom
                || entity instanceof Zombie && ((ZombieSunInvoker) entity).rotpTwoh$isSunSensitive());
    }
}
