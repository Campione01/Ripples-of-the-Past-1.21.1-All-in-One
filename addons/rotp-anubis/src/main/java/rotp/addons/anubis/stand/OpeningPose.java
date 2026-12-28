package rotp.addons.anubis.stand;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Silver Chariot crosses its two blades and swings them apart while its user says the line. The server says when that begins and
 * ends; each client that sees the Stand plays the clip if it has one.
 */
public final class OpeningPose {
    /** As long as the line, on whose words the clip is made. */
    public static final int LASTS_TICKS = 95;

    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, AnubisAddon.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Unit>> STRUCK = TYPES.register("opening_pose",
            () -> AttachmentType.builder(() -> Unit.INSTANCE).sync(StreamCodec.unit(Unit.INSTANCE)).build());

    private OpeningPose() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** Whether it stands so now. A client hears of it a moment before it sees the sword in its hand, and begins with that. Both sides. */
    public static boolean isStruckBy(StandEntity stand) {
        return stand.hasData(STRUCK) && canBeStruckBy(stand);
    }

    /** The clip is made for the sword in the right hand and the rapier in the left. */
    static boolean canBeStruckBy(StandEntity stand) {
        return stand.getSilverChariotRapierHand() == InteractionHand.OFF_HAND;
    }

    /** Server side. */
    static void begin(StandEntity stand) {
        stand.setData(STRUCK, Unit.INSTANCE);
    }

    /** Server side. Nothing when it is over already. */
    static void end(StandEntity stand) {
        stand.removeData(STRUCK);
    }
}
