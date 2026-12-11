package rotp.addons.scarymonsters.command;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.vision.MotionVisionRules;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOutlines;

/**
 * Scary Monsters on the core's shared creature layer (CREATURE-AI): a dinosaur with an owner is his creature, so the
 * core keeps it off him, his Stand, his creatures and the players he may not harm, never lets it hit them, and lets
 * him order it; the creator's view outlines it for him in the theme's cyan, through walls. The full form's ridden
 * dinosaur is its rider's body, nobody's creature.
 */
public final class DinosaurBonds {
    public static final ResourceLocation BOND = ScaryMonstersAddon.id("dinosaur");

    private DinosaurBonds() {}

    /** In the mod constructor, on both sides. */
    public static void register() {
        CreatureBonds.registerProvider(BOND, DinosaurBonds::bondOf);
        CreatureOutlines.registerTheme(BOND, MotionVisionRules.OUTLINE_RGB);
    }

    @Nullable
    static Bond bondOf(Mob creature) {
        return creature instanceof ScaryDinosaurEntity dinosaur && dinosaur.getOwnerUuid() != null
                && !dinosaur.isPlayerControlled() ? new Bond(dinosaur.getOwnerUuid(), BOND) : null;
    }
}
