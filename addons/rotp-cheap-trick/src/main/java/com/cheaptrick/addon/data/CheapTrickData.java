package com.cheaptrick.addon.data;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class CheapTrickData extends SavedData {
    public static final String NAME = "cheaptrickaddon_carrier";
    private static final Factory<CheapTrickData> FACTORY = new Factory<>(CheapTrickData::new, CheapTrickData::load);
    private final Set<UUID> revokedMirrors = new HashSet<>();
    private UUID carrier;
    private String carrierName = "";
    private Optional<ResourceLocation> look = Optional.empty();
    private long transfers;
    private long graceUntil;
    private long lastResolution = Long.MIN_VALUE;
    private boolean resolving;

    public static CheapTrickData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    @Nullable
    public UUID getCarrier() {
        return carrier;
    }

    public String getCarrierName() {
        return carrierName;
    }

    /** The look the carrier picked for Cheap Trick, a skin id; empty for the default. */
    public Optional<ResourceLocation> getLook() {
        return look;
    }

    /** Whether it changed anything. */
    public boolean setLook(Optional<ResourceLocation> picked) {
        if (look.equals(picked)) {
            return false;
        }
        look = picked;
        setDirty();
        return true;
    }

    public long getTransfers() {
        return transfers;
    }

    public boolean hasCarrier() {
        return carrier != null;
    }

    public boolean isCarrier(UUID id) {
        return id.equals(carrier);
    }

    /** The carrier's protection deadline. The host's own copy is not saved, so a reloaded host takes it from here. */
    public long getGraceUntil() {
        return graceUntil;
    }

    public void setGraceUntil(long until) {
        if (graceUntil != until) {
            graceUntil = until;
            setDirty();
        }
    }

    public void setCarrier(@Nullable UUID id, String name, boolean countTransfer) {
        if (id == null || !id.equals(carrier)) {
            look = Optional.empty();
        }
        carrier = id;
        carrierName = id == null ? "" : name;
        graceUntil = 0L;
        revokedMirrors.remove(id);
        if (countTransfer) {
            transfers++;
        }
        setDirty();
    }

    public void revokeMirror(UUID player) {
        if (revokedMirrors.add(player)) {
            setDirty();
        }
    }

    public boolean isMirrorRevoked(UUID player) {
        return revokedMirrors.contains(player);
    }

    public void acknowledgeRevocation(UUID player) {
        if (revokedMirrors.remove(player)) {
            setDirty();
        }
    }

    public boolean beginResolution(long now) {
        if (resolving || lastResolution == now) {
            return false;
        }
        lastResolution = now;
        resolving = true;
        return true;
    }

    public void finishResolution() {
        resolving = false;
    }

    public static CheapTrickData load(CompoundTag tag, HolderLookup.Provider registries) {
        CheapTrickData data = new CheapTrickData();
        data.carrier = tag.hasUUID("Carrier") ? tag.getUUID("Carrier") : null;
        data.carrierName = data.carrier == null ? "" : tag.getString("CarrierName");
        data.look = data.carrier == null || !tag.contains("Look", Tag.TAG_STRING) ? Optional.empty()
                : Optional.ofNullable(ResourceLocation.tryParse(tag.getString("Look")));
        data.transfers = tag.getLong("Transfers");
        data.graceUntil = data.carrier == null ? 0L : tag.getLong("GraceUntil");
        for (Tag entry : tag.getList("RevokedMirrors", Tag.TAG_INT_ARRAY)) {
            if (entry instanceof IntArrayTag array && array.size() == 4) {
                data.revokedMirrors.add(NbtUtils.loadUUID(array));
            }
        }
        data.revokedMirrors.remove(data.carrier);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (carrier != null) {
            tag.putUUID("Carrier", carrier);
            look.ifPresent(id -> tag.putString("Look", id.toString()));
        }
        tag.putString("CarrierName", carrierName);
        tag.putLong("Transfers", transfers);
        if (carrier != null && graceUntil != 0L) {
            tag.putLong("GraceUntil", graceUntil);
        }
        if (!revokedMirrors.isEmpty()) {
            ListTag entries = new ListTag();
            revokedMirrors.stream().sorted().map(NbtUtils::createUUID).forEach(entries::add);
            tag.put("RevokedMirrors", entries);
        }
        return tag;
    }
}
