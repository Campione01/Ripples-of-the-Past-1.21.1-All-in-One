package rotp.core.impl.stands.goldexperience;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformVariants.Selection;
import rotp.core.util.mod.LogOnce;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;

/**
 * A creature to look at in a form Choose Lifeform offers: its appearance and age set as Create sets them, never added to a
 * world.
 */
public final class GoldExperienceLifeformPreview {
    private GoldExperienceLifeformPreview() {}

    /** Null when the kind is unknown, is no mob, cannot be made here, or has no such form. */
    @Nullable
    public static Mob create(String kindId, Level level, @Nullable String appearanceId, boolean baby) {
        Entity entity = GoldExperienceLifeforms.subtypeFromId(kindId).map(kind -> {
            try {
                return (Entity) kind.create(level);
            }
            catch (RuntimeException cannotBeMade) {
                LogOnce.warn(JojoMod.getLogger(), kindId, "{} cannot be created for the preview", kindId, cannotBeMade);
                return null;
            }
        }).orElse(null);
        if (!(entity instanceof Mob mob)) {
            return null;
        }
        return GoldExperienceLifeformVariants.apply(mob, new Selection(appearanceId, baby)) ? mob : null;
    }
}
