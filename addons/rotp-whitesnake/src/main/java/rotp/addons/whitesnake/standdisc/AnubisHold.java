package rotp.addons.whitesnake.standdisc;

import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** The will in Anubis' sword, which may have the host whose Stand Whitesnake takes. Asked when its add-on is there. Server. */
public final class AnubisHold {
    private static final double FORWARD_BLOCKS_PER_TICK = 0.2D;
    private static final double UP_BLOCKS_PER_TICK = 0.25D;

    private AnubisHold() {}

    /** Whether the sword has this one, and not they the sword: one that obeys them is a power of their own. */
    public static boolean isOn(LivingEntity host) {
        if (!ModList.get().isLoaded("rotp_anubis")) {
            return false;
        }
        Wielder wielder = Wielders.of(host);
        return wielder != null && wielder.holder() == host && !AnubisServices.attunement().obeys(wielder);
    }

    /** The sword flies out of their hand to the ground before them, and its will lets go of them. */
    public static void knockOutOf(LivingEntity host) {
        Grips.disarm(host, Vec3.directionFromRotation(0.0F, host.getYRot()).scale(FORWARD_BLOCKS_PER_TICK)
                .add(0.0D, UP_BLOCKS_PER_TICK, 0.0D));
    }
}
