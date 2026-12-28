package rotp.addons.anubis.api;

import java.util.List;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * What one stroke did.
 *
 * @param cut who was really hurt by it, in the order they were met
 * @param passed whoever it went through without harm
 * @param stoppedByWall whether a wall ended it before its full reach
 */
public record StrikeResult(List<LivingEntity> cut, List<Entity> passed, boolean stoppedByWall) {
    public static final StrikeResult NOTHING = new StrikeResult(List.of(), List.of(), false);
}
