package rotp.addons.ultimate_lifeform;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;

public final class UltimateLifeformWeaknesses {
    public static final ResourceLocation HIGH_ALTITUDE_FREEZE = UltimateLifeformAddon.id("high_altitude_freeze");
    public static final ResourceLocation ENVIRONMENTAL_POWER_LOSS = UltimateLifeformAddon.id("environmental_power_loss");
    public static final ResourceLocation STONE_FORM_PICKAXE = UltimateLifeformAddon.id("stone_form_pickaxe");
    public static final ResourceLocation FULL = UltimateLifeformAddon.id("full");

    private UltimateLifeformWeaknesses() {}

    static void register() {
        register(HIGH_ALTITUDE_FREEZE, entity -> entity instanceof Player && hasUltimateLifeform(entity));
        register(ENVIRONMENTAL_POWER_LOSS, UltimateLifeformWeaknesses::hasUltimateLifeform);
        register(STONE_FORM_PICKAXE, entity -> hasUltimateLifeform(entity)
                || PlayerPower.getPowerData(entity, ModPlayerPowers.PILLAR_MAN).isPresent());
    }

    private static void register(ResourceLocation id, Predicate<LivingEntity> applies) {
        EntityWeaknesses.register(new EntityWeaknesses.Definition(
                id, Component.translatable("weakness.rotp_ul." + id.getPath()), applies,
                List.of(new EntityWeaknesses.Grade(FULL, Component.translatable("weakness.rotp_ul.grade.full")))));
    }

    private static boolean hasUltimateLifeform(LivingEntity entity) {
        return PlayerPower.getPowerData(entity, UltimateLifeformAddon.ULTIMATE_LIFEFORM).isPresent();
    }

    public static boolean isSuppressed(LivingEntity entity, ResourceLocation id) {
        return FULL.equals(EntityWeaknesses.activeGrade(entity, id));
    }
}
