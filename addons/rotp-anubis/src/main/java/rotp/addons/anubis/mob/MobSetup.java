package rotp.addons.anubis.mob;

import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.api.history.HistoryPreservation;

/** Lane creatures: the one that brings it out of the desert, whom else it takes, and how they fight with it. */
public final class MobSetup {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, AnubisAddon.MOD_ID);

    /** On the creature out of the desert until somebody has met it. Saved: one that comes back with its chunk has long lost the spirit. */
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Unit>> UNMET = TYPES.register("unmet",
            () -> AttachmentType.builder(() -> Unit.INSTANCE).serialize(Unit.CODEC).build());
    /** Known on both sides. Only on a creature the sword has, and only while there is something to show. */
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Stance>> STANCE = TYPES.register("stance",
            () -> AttachmentType.builder(() -> Stance.OPEN).sync(Stance.STREAM_CODEC).build());
    /** When the sword last left the creature alive, in ticks of the level's game time. */
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> LET_GO = TYPES.register("let_go",
            () -> AttachmentType.builder((Supplier<Long>) () -> 0L).build());
    /** On a sword that stands in the ground: whom it calls. */
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Call>> CALL = TYPES.register("call",
            () -> AttachmentType.builder(Call::new).build());

    private MobSetup() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        modBus.addListener(MobSetup::commonSetup);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        // The sword stays with the creature when time is turned back, so whether anybody has met it has to stay as well.
        HistoryPreservation.keepEntityAttachments(UNMET.getId().toString());
    }

    /** What the body of a creature with the sword shows besides its moves; null for nothing. Both sides. */
    @Nullable
    public static Stance stanceOf(LivingEntity being) {
        return being.getExistingDataOrNull(STANCE.get());
    }

    /** Whether a creature with the sword has struck just now and its blade hangs low, so that it could meet nothing. Both sides. */
    public static boolean standsOpen(LivingEntity being) {
        return stanceOf(being) == Stance.OPEN;
    }
}
