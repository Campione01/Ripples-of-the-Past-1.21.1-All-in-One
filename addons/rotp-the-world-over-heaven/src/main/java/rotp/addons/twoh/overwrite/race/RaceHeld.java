package rotp.addons.twoh.overwrite.race;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

/**
 * The powers somebody has beside his Stand, by id.
 *
 * @param types in the order he got them, without one that is there for a while only
 * @param main  the one he got or chose last, null without any
 */
public record RaceHeld(List<ResourceLocation> types, @Nullable ResourceLocation main) {
    public RaceHeld {
        types = List.copyOf(types);
    }

    static RaceHeld of(LivingEntity target) {
        var power = PlayerPower.get(target);
        if (power == null || !power.hasPower()) return new RaceHeld(List.of(), null);
        return new RaceHeld(power.heldTypes().stream().filter(type -> type != power.getTemporaryType())
                .map(PlayerPowerType::getId).toList(), power.getPowerType().getId());
    }

    boolean has(@Nullable ResourceLocation power) {
        return power != null && types.contains(power);
    }
}
