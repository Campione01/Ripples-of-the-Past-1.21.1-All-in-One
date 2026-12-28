package rotp.addons.twoh.client.overwrite.fx;

import rotp.core.customobjects.entity_projectile.KnifeEntity;

import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Entity;

/** What he holds still in the air himself, by sort, as far as this client sees it. */
public enum HeldShots {
    NONE, ARROWS, KNIVES,
    /** Anything else, or more than one sort. */
    OTHERS;

    HeldShots with(Entity shot) {
        HeldShots sort = shot.getType().is(EntityTypeTags.ARROWS) ? ARROWS : shot instanceof KnifeEntity ? KNIVES : OTHERS;
        return this == NONE || this == sort ? sort : OTHERS;
    }
}
