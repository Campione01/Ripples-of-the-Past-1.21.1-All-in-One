package com.cheaptrick.addon.data;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class CheapTrickData extends SavedData {
    public static final String NAME = "cheaptrickaddon_carrier";
    private static final Factory<CheapTrickData> FACTORY = new Factory<>(CheapTrickData::new, CheapTrickData::load);
    private final Set<UUID> revokedMirrors = new HashSet<>();
    private final Map<UUID, Long> graceUntil = new HashMap<>();
    private UUID carrier;
    private String carrierName = "";
    private long transfers;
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

    public long getTransfers() {
        return transfers;
    }

    public boolean hasCarrier() {
        return carrier != null;
    }

    public boolean isCarrier(UUID id) {
        return id.equals(carrier);
    }

    public void setCarrier(@Nullable UUID id, String name, boolean countTransfer) {
        carrier = id;
        carrierName = id == null ? "" : name;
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

    public boolean isInGrace(UUID player, long now) {
        return now < graceUntil.getOrDefault(player, Long.MIN_VALUE);
    }

    public void setGrace(UUID player, long until, long now) {
        graceUntil.values().removeIf(expiry -> expiry <= now);
        if (until > now) {
            graceUntil.put(player, until);
        } else {
            graceUntil.remove(player);
        }
    }

    public boolean isResolving() {
        return resolving;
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
        data.transfers = tag.getLong("Transfers");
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
        }
        tag.putString("CarrierName", carrierName);
        tag.putLong("Transfers", transfers);
        if (!revokedMirrors.isEmpty()) {
            ListTag entries = new ListTag();
            revokedMirrors.stream().sorted().map(NbtUtils::createUUID).forEach(entries::add);
            tag.put("RevokedMirrors", entries);
        }
        return tag;
    }
}
