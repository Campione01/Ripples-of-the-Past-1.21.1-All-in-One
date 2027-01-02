package com.cheaptrick.addon.data;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** The one truth about Cheap Trick: it is on somebody's back, loose somewhere, or nowhere. The body in the world only follows it. */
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
    @Nullable
    private Loose loose;
    @Nullable
    private Place home;
    private UUID body = UUID.randomUUID();
    private long heldUntil;
    /** Under which the carrier was another creature, before it turned or after that. Not saved: no rewind survives the server. */
    private final Set<UUID> otherIds = new HashSet<>();
    @Nullable
    private Seat vacated;

    /** Cheap Trick on somebody's back, by all the ids that they have had. */
    public record Seat(Set<UUID> ids, Optional<ResourceLocation> look, long graceUntil, @Nullable Place home) {}

    /** The underside of its body, in blocks. */
    public record Place(ResourceKey<Level> level, Vec3 at) {
        public static Place of(Entity entity) {
            return new Place(entity.level().dimension(), entity.position());
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Level", level.location().toString());
            tag.putDouble("X", at.x);
            tag.putDouble("Y", at.y);
            tag.putDouble("Z", at.z);
            return tag;
        }

        @Nullable
        private static Place load(CompoundTag owner, String key) {
            CompoundTag tag = owner.getCompound(key);
            ResourceLocation level = ResourceLocation.tryParse(tag.getString("Level"));
            return level == null || !tag.contains("X", Tag.TAG_DOUBLE) ? null
                    : new Place(ResourceKey.create(Registries.DIMENSION, level),
                            new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z")));
        }
    }

    /**
     * Its flight at its prey.
     *
     * @param looked whether they saw the back it was on; else it found them itself
     * @param from how many blocks away they were when it began
     */
    public record Chase(boolean looked, double from) {}

    /**
     * Off every back.
     *
     * @param health of its own, in half hearts
     * @param prey the only one it is ever after: whoever saw the back it left, or the host it was torn from
     * @param chase null: it hangs where it is
     * @param goal where it flies before it is after its prey; null: nowhere
     * @param calmUntil the game time (overworld) until which it does not look for its prey
     */
    public record Loose(Place place, float health, UUID prey, @Nullable Chase chase, @Nullable Place goal, long calmUntil) {
        public Loose withHealth(float now) {
            return new Loose(place, now, prey, chase, goal, calmUntil);
        }

        public Loose withPrey(UUID now) {
            return new Loose(place, health, now, chase, goal, calmUntil);
        }

        public Loose at(Vec3 now) {
            return new Loose(new Place(place.level(), now), health, prey, chase, goal, calmUntil);
        }

        public Loose after(Chase next) {
            return new Loose(place, health, prey, next, null, calmUntil);
        }

        /** Here and after nobody, and looking for its prey only from then on. */
        public Loose hanging(long calmUntil) {
            return new Loose(place, health, prey, null, null, calmUntil);
        }

        /** Whether it neither flies nor is after anybody. */
        public boolean hangs() {
            return chase == null && goal == null;
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.put("Place", place.save());
            tag.putFloat("Health", health);
            tag.putUUID("Prey", prey);
            tag.putLong("CalmUntil", calmUntil);
            if (chase != null) {
                tag.putBoolean("Looked", chase.looked());
                tag.putDouble("ChasedFrom", chase.from());
            }
            if (goal != null) {
                tag.put("Goal", goal.save());
            }
            return tag;
        }

        @Nullable
        private static Loose load(CompoundTag tag) {
            Place place = Place.load(tag, "Place");
            float health = tag.getFloat("Health");
            return place == null || !(health > 0) || !tag.hasUUID("Prey") ? null : new Loose(place, health, tag.getUUID("Prey"),
                    tag.contains("ChasedFrom") ? new Chase(tag.getBoolean("Looked"), tag.getDouble("ChasedFrom")) : null,
                    Place.load(tag, "Goal"), tag.getLong("CalmUntil"));
        }
    }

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

    /** Whether there is a Cheap Trick in this world at all, on a back or loose. */
    public boolean exists() {
        return carrier != null || loose != null;
    }

    /** Who has it: the carrier, its own body while it is loose; null while it is nowhere. */
    @Nullable
    public UUID holder() {
        return carrier != null ? carrier : loose != null ? body : null;
    }

    /** Where it is while it is on nobody's back. */
    @Nullable
    public Loose loose() {
        return loose;
    }

    /** The id of its body, the same for as long as there is this Cheap Trick. */
    public UUID body() {
        return body;
    }

    /** Where it was when a look last took it off a back, or where it was given; null in saves of earlier versions. */
    @Nullable
    public Place home() {
        return home;
    }

    /** Until then (game time of the overworld) it can do nothing, on a back or loose: Requiem holds it. */
    public long heldUntil() {
        return heldUntil;
    }

    public void hold(long until) {
        heldUntil = until;
        setDirty();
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

    /** On this back from now on; null: nowhere at all. */
    public void setCarrier(@Nullable UUID id, String name, boolean countTransfer) {
        if (id == null || !id.equals(carrier)) {
            look = Optional.empty();
            otherIds.clear();
            heldUntil = 0L;
        }
        if (!exists()) {
            body = UUID.randomUUID();
            home = null;
        }
        carrier = id;
        carrierName = id == null ? "" : name;
        loose = null;
        graceUntil = 0L;
        revokedMirrors.remove(id);
        if (countTransfer) {
            transfers++;
        }
        setDirty();
    }

    public void setHome(Place place) {
        home = place;
        setDirty();
    }

    /** Off every back from now on, or elsewhere, or hurt; the look of the last carrier stays until somebody else has it. */
    public void setLoose(Loose state) {
        if (carrier != null) {
            heldUntil = 0L;
        }
        carrier = null;
        carrierName = "";
        graceUntil = 0L;
        otherIds.clear();
        loose = state;
        setDirty();
    }

    /** The carrier, who must be there, is another creature from now on: Cheap Trick stays with it as it was. */
    public void goOnAs(UUID id, String name) {
        sit(seat(), id, name);
    }

    /** How Cheap Trick sits on the carrier, who must be there. */
    public Seat seat() {
        Set<UUID> ids = new HashSet<>(otherIds);
        ids.add(carrier);
        return new Seat(Set.copyOf(ids), look, graceUntil, home);
    }

    /** Back to how it sat, on somebody who has one of those ids now. */
    public void sit(Seat seat, UUID id, String name) {
        otherIds.clear();
        otherIds.addAll(seat.ids());
        otherIds.remove(id);
        carrier = id;
        carrierName = name;
        loose = null;
        look = seat.look();
        graceUntil = seat.graceUntil();
        home = seat.home();
        setDirty();
    }

    /** The carrier was taken out of the world, and Cheap Trick is free. */
    public void vacated(Seat seat) {
        vacated = seat;
    }

    /** What {@link #vacated} was told last, once. */
    @Nullable
    public Seat takeVacated() {
        Seat seat = vacated;
        vacated = null;
        return seat;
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
        data.loose = data.carrier == null ? Loose.load(tag.getCompound("Loose")) : null;
        data.look = !data.exists() || !tag.contains("Look", Tag.TAG_STRING) ? Optional.empty()
                : Optional.ofNullable(ResourceLocation.tryParse(tag.getString("Look")));
        data.home = data.exists() ? Place.load(tag, "Home") : null;
        if (tag.hasUUID("Body")) {
            data.body = tag.getUUID("Body");
        }
        data.transfers = tag.getLong("Transfers");
        data.graceUntil = data.carrier == null ? 0L : tag.getLong("GraceUntil");
        data.heldUntil = data.exists() ? tag.getLong("HeldUntil") : 0L;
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
        if (exists()) {
            look.ifPresent(id -> tag.putString("Look", id.toString()));
            tag.putUUID("Body", body);
            if (home != null) {
                tag.put("Home", home.save());
            }
        }
        if (carrier != null) {
            tag.putUUID("Carrier", carrier);
        }
        if (loose != null) {
            tag.put("Loose", loose.save());
        }
        tag.putString("CarrierName", carrierName);
        tag.putLong("Transfers", transfers);
        if (carrier != null && graceUntil != 0L) {
            tag.putLong("GraceUntil", graceUntil);
        }
        if (exists() && heldUntil != 0L) {
            tag.putLong("HeldUntil", heldUntil);
        }
        if (!revokedMirrors.isEmpty()) {
            ListTag entries = new ListTag();
            revokedMirrors.stream().sorted().map(NbtUtils::createUUID).forEach(entries::add);
            tag.put("RevokedMirrors", entries);
        }
        return tag;
    }
}
