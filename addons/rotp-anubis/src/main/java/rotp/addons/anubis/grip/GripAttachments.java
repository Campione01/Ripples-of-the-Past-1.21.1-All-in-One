package rotp.addons.anubis.grip;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.api.history.HistoryPreservation;

/** What lies on a holder. The hold and its view have no default: they are there exactly while the spirit has a hold on them. */
public final class GripAttachments {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, AnubisAddon.MOD_ID);

    static final DeferredHolder<AttachmentType<?>, AttachmentType<Grip>> GRIP = TYPES.register("grip",
            () -> AttachmentType.<Grip>builder(GripAttachments::noDefault).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<GripView>> VIEW = TYPES.register("grip_view",
            () -> AttachmentType.<GripView>builder(GripAttachments::noDefault).sync(GripView.STREAM_CODEC).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<HandWatch>> HANDS = TYPES.register("hands",
            () -> AttachmentType.builder(HandWatch::new).build());
    /** Also on whoever has caught a holder's blade. */
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Unit>> HELD_FAST = TYPES.register("held_fast",
            () -> AttachmentType.builder(() -> Unit.INSTANCE).sync(StreamCodec.unit(Unit.INSTANCE)).build());

    private GripAttachments() {}

    private static <T> T noDefault() {
        throw new IllegalStateException("A grip begins only when a sword is drawn");
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** The sword stays with whoever has it now when time is turned back, and so does its hold on them. */
    public static void keepThroughRewinds() {
        HistoryPreservation.keepPlayerAttachments(GRIP.getId().toString(), VIEW.getId().toString(), HANDS.getId().toString());
    }
}
