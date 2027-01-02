package rotp.addons.anubis.move;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.ledger.Sighting;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.core.api.history.WorldCopies;

/**
 * What a player carries, saved together with them. Mandom takes a player back from data they were saved with, and everything that
 * lies on them comes back with it: so this is how its samples come to know what they carried then. It must not be among what
 * rewinds have to keep. Server thread only.
 */
final class SavedAlong {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, AnubisAddon.MOD_ID);
    static final DeferredHolder<AttachmentType<?>, AttachmentType<SavedAlong>> TYPE = TYPES.register("saved_along",
            () -> AttachmentType.builder((IAttachmentHolder holder) -> new SavedAlong(holder)).serialize(new Serializer()).build());
    /** Whoever is farther from the sword cannot have moved the spirit six seconds later. */
    private static final double WITHIN_REACH_BLOCKS = 32;

    @Nullable
    private final ServerPlayer player;
    /** What was saved for them last. */
    @Nullable
    private CompoundTag saved;
    /** Set when they were taken back to it: what they carried then, what they carried just before, and when that was. */
    @Nullable
    private CompoundTag then;
    @Nullable
    private CompoundTag before;
    private int takenBackAtServerTick;

    private SavedAlong(IAttachmentHolder holder) {
        player = holder instanceof ServerPlayer present ? present : null;
    }

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
        // only a picture of what lies in the bag: whoever takes things out of saved data would take them here and leave the real ones
        WorldCopies.nameShownItems(TYPE.getId().toString());
    }

    /** From now on it is saved with this player. To be said again and again, for a rewind can take it from them. */
    static void with(Player player) {
        if (player instanceof ServerPlayer) {
            player.getData(TYPE.get());
        }
    }

    /**
     * What the player carried at the moment they were taken back to in this server tick. Null when they were not, or when their
     * body went back and what they carry did not.
     */
    @Nullable
    static Carried wentBackTo(ServerPlayer player) {
        SavedAlong along = player.getExistingDataOrNull(TYPE.get());
        if (along == null || along.then == null || along.takenBackAtServerTick != player.server.getTickCount()) {
            return null;
        }
        Carried then = Carried.load(along.then);
        Carried now = Carried.by(player, then.mark());
        return along.before != null && now.inventory().equals(Carried.load(along.before).inventory()) ? null : then;
    }

    private static boolean isWithinReach(ServerPlayer player) {
        Sighting seen = SpiritLedger.get(player.server).sighting();
        return seen != null && seen.place().dimension().equals(player.level().dimension())
                && seen.place().pos().closerToCenterThan(player.position(), WITHIN_REACH_BLOCKS);
    }

    private static final class Serializer implements IAttachmentSerializer<CompoundTag, SavedAlong> {
        @Override
        public SavedAlong read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider registries) {
            SavedAlong along = new SavedAlong(holder);
            if (along.player != null) {
                SavedAlong replaced = holder.getExistingDataOrNull(TYPE.get());
                along.then = tag;
                along.before = replaced == null ? null : replaced.saved;
                along.takenBackAtServerTick = along.player.server.getTickCount();
            }
            return along;
        }

        @Override
        @Nullable
        public CompoundTag write(SavedAlong along, HolderLookup.Provider registries) {
            ServerPlayer player = along.player;
            boolean matters = player != null && (Carried.slotOfHome(player) != Carried.NO_SLOT
                    || isWithinReach(player));
            along.saved = matters ? Carried.by(player, MoveSetup.TRAIL.mark()).save() : null;
            return along.saved;
        }
    }
}
