package rotp.addons.tusk.util;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.PartEntity;
import rotp.core.api.entity.TargetContacts;

public final class TuskMultipartTargets {
    private TuskMultipartTargets() {}

    /** Body searches keep the original volume even when a limb extends into it. */
    public static List<LivingEntity> livingIn(Level level, AABB box, Predicate<LivingEntity> eligible) {
        return TargetContacts.ownerIntersects(level, box, box.getCenter(),
                body -> body instanceof LivingEntity living && eligible.test(living))
                .stream().map(hit -> (LivingEntity) hit.owner()).toList();
    }

    public static LivingEntity living(Entity hit) {
        return TargetContacts.owner(hit) instanceof LivingEntity living ? living : null;
    }

    /** Scripted punches have an authored target. Physical hits use their own contact instead. */
    public static Entity dragonHeadOrFirstBodyPart(LivingEntity victim) {
        return victim instanceof EnderDragon dragon ? dragon.head : firstBodyPart(victim);
    }

    /**
     * A multipart body that cannot be picked takes a hit only through a part, as a player's own hit would land: The
     * Twilight Forest's Hydra refuses every hurt of its body entity that does not bypass invulnerability. The dragon's
     * own hurt already lands on its body part.
     */
    public static Entity firstBodyPart(LivingEntity victim) {
        if (victim instanceof EnderDragon || victim.isPickable() || !victim.isMultipartEntity()) {
            return victim;
        }
        PartEntity<?>[] parts = victim.getParts();
        if (parts != null) {
            for (PartEntity<?> part : parts) {
                if (part != null && part.getParent() == victim && !part.isRemoved()) {
                    return part;
                }
            }
        }
        return victim;
    }
}
