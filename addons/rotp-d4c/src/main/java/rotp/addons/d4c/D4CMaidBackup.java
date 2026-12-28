package rotp.addons.d4c;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidAndItemTransformEvent;
import net.neoforged.neoforge.common.NeoForge;

/** TLM raises ToItem before it commits the reconstructed data to a photo or revival film. */
final class D4CMaidBackup {
    private D4CMaidBackup() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(D4CMaidBackup::onToItem);
    }

    private static void onToItem(MaidAndItemTransformEvent.ToItem event) {
        var maid = event.getMaid();
        // Restoring a backup constructs a detached maid. A normal camera capture still owns the
        // live maid at this point and transfers her inventory with her instead of copying it.
        if (!maid.level().isClientSide() && (!maid.isAddedToLevel() || maid.isDeadOrDying())) {
            D4CCompanions.stripBackup(event.getData());
        }
    }
}
