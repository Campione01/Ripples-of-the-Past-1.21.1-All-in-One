package rotp.core.api.fate;

import net.minecraft.world.entity.LivingEntity;

/**
 * The picture of a cause, shown when a node it brought about comes due: Bites the Dust's fireball for its blast.
 * It must change nothing but what is seen and heard: the result itself is the ledger's.
 */
@FunctionalInterface
public interface CauseVisual {
	void show(LivingEntity subject, FateNode node);
}
