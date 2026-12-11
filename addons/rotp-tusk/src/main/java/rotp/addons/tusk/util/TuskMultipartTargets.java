package rotp.addons.tusk.util;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.neoforged.neoforge.entity.PartEntity;
import rotp.core.util.functions.DamageUtil;

public final class TuskMultipartTargets {
    private TuskMultipartTargets() {}

    public static LivingEntity living(Entity hit) {
        if (hit instanceof LivingEntity living) {
            return living;
        }
        return hit instanceof PartEntity<?> part && part.getParent() instanceof LivingEntity living ? living : null;
    }

    /** Where a Stand's punch on {@code victim} lands: the dragon's head, otherwise as {@link #bodyPart}. */
    public static Entity hitEntity(LivingEntity victim) {
        return victim instanceof EnderDragon dragon ? dragon.head : bodyPart(victim);
    }

    /**
     * A multipart body that cannot be picked takes a hit only through a part, as a player's own hit would land: The
     * Twilight Forest's Hydra refuses every hurt of its body entity that does not bypass invulnerability. The dragon's
     * own hurt already lands on its body part.
     */
    public static Entity bodyPart(LivingEntity victim) {
        if (victim instanceof EnderDragon || victim.isPickable() || !victim.isMultipartEntity()) {
            return victim;
        }
        PartEntity<?>[] parts = victim.getParts();
        if (parts != null) {
            for (PartEntity<?> part : parts) {
                if (part != null && !part.isRemoved()) {
                    return part;
                }
            }
        }
        return victim;
    }

    /** DamageUtil.hurtThroughInvulTicks on {@link #bodyPart}; through a part the body's own hurt cooldown is skipped too. */
    public static boolean hurtThroughInvulTicks(LivingEntity victim, DamageSource source, float amount) {
        Entity struck = bodyPart(victim);
        if (struck == victim) {
            return DamageUtil.hurtThroughInvulTicks(victim, source, amount);
        }
        int invulnerableTime = victim.invulnerableTime;
        float lastHurt = victim.lastHurt;
        victim.invulnerableTime = 0;
        try {
            return DamageUtil.hurtThroughInvulTicks(struck, source, amount);
        } finally {
            victim.invulnerableTime = invulnerableTime;
            victim.lastHurt = lastHurt;
        }
    }
}
