package rotp.addons.stand_bearing_creatures.api;

import net.minecraft.world.entity.LivingEntity;

/**
 * A Stand's own behaviour on a creature, registered for its Stand id with {@link MobStandTactics}. Asked once per think
 * of the mob Stand AI (every 20 ticks), in combat and out of it.
 */
@FunctionalInterface
public interface MobStandTactic {
    /**
     * Returns true to claim this think: the AI then skips its own press pick. A tactic stays busy by claiming several
     * thinks in a row. Out of combat there is no pick to skip and the answer is ignored.
     */
    boolean think(MobStandTacticContext context);

    /**
     * Whether this creature's body can use the Stand at all. A random roll (spawn, Arrow, random command, Stand ability)
     * draws only among the Stands that suit the creature; true unless the adapter says otherwise.
     */
    default boolean suits(LivingEntity creature) {
        return true;
    }
}
