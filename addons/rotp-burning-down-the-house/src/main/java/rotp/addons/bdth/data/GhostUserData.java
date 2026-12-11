package rotp.addons.bdth.data;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import rotp.addons.bdth.BdthAddon;

/** A player's own ghost state: the invitations given, the ghost pocket and the current external crack. */
public final class GhostUserData {
    public static final int VERSION = 1;

    private final Set<UUID> invited = new LinkedHashSet<>();
    private final GhostPocket pocket = new GhostPocket();
    @Nullable private GhostCrackLocation crack;
    private boolean syncNeeded = true;

    public GhostUserData() {
        pocket.addListener(container -> syncNeeded = true);
    }

    public static GhostUserData get(Player player) {
        return player.getData(BdthAddon.USER_DATA);
    }

    public Set<UUID> getInvited() {
        return Collections.unmodifiableSet(invited);
    }

    public boolean isInvited(UUID entityId) {
        return invited.contains(entityId);
    }

    public boolean toggleInvited(UUID entityId) {
        syncNeeded = true;
        if (!invited.remove(entityId)) {
            invited.add(entityId);
            return true;
        }
        return false;
    }

    public GhostPocket getPocket() {
        return pocket;
    }

    public int getPocketStacks(boolean clientSide) {
        return clientSide ? GhostClientState.pocketStacks() : pocket.countStacks();
    }

    @Nullable
    public GhostCrackLocation getCrack() {
        return crack;
    }

    public void setCrack(@Nullable GhostCrackLocation crack) {
        this.crack = crack;
        syncNeeded = true;
    }

    public boolean consumeSyncNeeded() {
        boolean needed = syncNeeded;
        syncNeeded = false;
        return needed;
    }

    public void markForSync() {
        syncNeeded = true;
    }

    public CompoundTag save(HolderLookup.Provider provider) {
        CompoundTag nbt = new CompoundTag();
        nbt.putInt("Version", VERSION);
        nbt.put("Invited", writeInvited());
        nbt.put("Pocket", pocket.save(provider));
        if (crack != null) {
            nbt.put("Crack", crack.toNbt());
        }
        return nbt;
    }

    public void load(CompoundTag nbt, HolderLookup.Provider provider) {
        invited.clear();
        for (Tag tag : nbt.getList("Invited", Tag.TAG_INT_ARRAY)) {
            if (tag instanceof net.minecraft.nbt.IntArrayTag array && array.size() == 4) {
                invited.add(NbtUtils.loadUUID(tag));
            }
        }
        pocket.load(GhostPocket.listFrom(nbt, "Pocket"), provider);
        crack = nbt.contains("Crack", Tag.TAG_COMPOUND) ? GhostCrackLocation.fromNbt(nbt.getCompound("Crack")) : null;
        syncNeeded = true;
    }

    private ListTag writeInvited() {
        ListTag list = new ListTag();
        for (UUID id : invited) {
            list.add(NbtUtils.createUUID(id));
        }
        return list;
    }

    public static final IAttachmentSerializer<CompoundTag, GhostUserData> SERIALIZER = new IAttachmentSerializer<>() {
        @Override
        public GhostUserData read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider provider) {
            GhostUserData data = new GhostUserData();
            data.load(tag, provider);
            return data;
        }

        @Override
        public CompoundTag write(GhostUserData attachment, HolderLookup.Provider provider) {
            return attachment.save(provider);
        }
    };
}
