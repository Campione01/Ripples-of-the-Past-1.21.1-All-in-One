package rotp.addons.twoh.overwrite;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.Receipt;

/**
 * A provider whose writes can go on with a creature when the game makes another one of it, as a drowned of a zombie. Without
 * this a write ends with the body it was made on.
 */
public interface FollowingProvider extends OverwriteProvider {
    /**
     * Brings this write over to the new creature, whose record keeps its id. Server thread, after the attachments that outlast a
     * death were copied. The old body may have left its level already, and the new one may not be in it yet.
     *
     * @return the receipt from now on, in the same version and about the new body, or null when the write means nothing for
     *         that creature: its record is over then, and nothing else is called for it
     */
    @Nullable
    Receipt follow(UUID recordId, Receipt receipt, LivingEntity former, LivingEntity body);
}
