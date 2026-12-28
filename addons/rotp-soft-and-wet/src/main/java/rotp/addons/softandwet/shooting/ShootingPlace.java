package rotp.addons.softandwet.shooting;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;

/** Where the Stand stands while it shoots, out of the user's aim: Roundabout's place of its Soft & Wet. */
public final class ShootingPlace {
    public static final double RIGHT_BLOCKS = 1.12;
    public static final double FRONT_BLOCKS = 0.79;

    private ShootingPlace() {}

    /**
     * Makes it the Stand's place at rest as long as its user is in shooting mode. Called every tick on both sides: each
     * client that sees the Stand knows the mode, and a Stand or a user it sees anew needs no word of its own.
     */
    public static void holdWhileShooting(StandEntity stand) {
        LivingEntity user = stand.getUser();
        boolean shooting = user != null && Shooting.isOn(user);
        StandOffsetFromUser offset = stand.offsetFromUser;
        Vec3 place = new Vec3(-RIGHT_BLOCKS, stand.Y_OFFSET, FRONT_BLOCKS);
        if (shooting == offset.idleOffset.equals(place)) {
            return;
        }
        boolean resting = offset.isIdle() && offset.standAbility == null;
        // the core keeps its default place to itself; a new Stand has it
        offset.idleOffset = shooting ? place
                : new StandEntity(SoftAndWetAddon.SOFT_AND_WET_ENTITY.get(), stand.level()).offsetFromUser.idleOffset;
        if (resting) {
            offset.resetToIdle();
        }
    }
}
