package rotp.addons.scarymonsters.command;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.DinosaurRiding;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreaturePanels;

/**
 * The dinosaur's own panel on the core's follower panels (design 0.6.8): Scary Monsters commands followers (its user's
 * Followers page), its owner's right-click with an empty hand (crouched, on one that takes riders) opens a dinosaur's
 * page, and its pack has the slots its
 * kind gives its size class. A container source keeps its contents in itself
 * (the core's pack would hold a copy of them), and the full form's body is its rider's.
 */
public final class DinosaurPanels {
    public static final ResourceLocation ID = ScaryMonstersAddon.id("dinosaur");
    /** A19: a dinosaur that takes riders opens its panel crouched, as a horse its inventory; the plain click mounts it. */
    public static final ResourceLocation MOUNT_ID = ScaryMonstersAddon.id("dinosaur_mount");

    private DinosaurPanels() {}

    /** In the mod constructor, on both sides. */
    public static void register() {
        CreaturePanels.registerCommandingStand(ScaryMonstersAddon.SCARY_MONSTERS.getId());
        CreatureBackpacks.register(ID, mob -> mob instanceof ScaryDinosaurEntity dinosaur ? slots(dinosaur) : 0);
        // the first opener that takes a dinosaur decides
        CreaturePanels.registerOpener(MOUNT_ID, mob -> mob instanceof ScaryDinosaurEntity dinosaur
                && !dinosaur.isPlayerControlled() && DinosaurRiding.rideable(dinosaur), true);
        CreaturePanels.registerOpener(ID,
                mob -> mob instanceof ScaryDinosaurEntity dinosaur && !dinosaur.isPlayerControlled(), false);
    }

    /** Its kind's slots for its size class (the core rounds them to whole rows of 9). */
    public static int slots(ScaryDinosaurEntity dinosaur) {
        if (dinosaur.isPlayerControlled() || dinosaur.sourceClasses().contains(SourceClass.CONTAINER)) return 0;
        return dinosaur.getKind().profile().backpackSlots(dinosaur.getDinosaurType());
    }
}
