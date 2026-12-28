package rotp.addons.bnrwk;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.overwrite.OverwriteLifecycle;

/** Travels with one pin. Frozen is still exclusively the carrier's native Use hold. */
public record PinPause(UUID record, long until, int left) {
    private static final String KEY = "PinOverwrite";
    static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(
            NeoForgeRegistries.ATTACHMENT_TYPES, BnrwkAddon.MOD_ID);
    // A transient locator, rebuilt by the native pin ticks. No entity or inventory is retained.
    private static final Supplier<AttachmentType<Map<UUID, Location>>> LOCATIONS = TYPES.register("pin_locations",
            () -> AttachmentType.<Map<UUID, Location>>builder(() -> new HashMap<>()).build());

    record Location(UUID holder, String slot, long until) {}

    public void save(CompoundTag pin) {
        CompoundTag data = new CompoundTag();
        data.putUUID("Record", record);
        data.putLong("Until", until);
        data.putInt("Left", left);
        pin.put(KEY, data);
    }

    @Nullable
    public static PinPause read(CompoundTag pin) {
        if (!pin.contains(KEY)) return null;
        CompoundTag data = pin.getCompound(KEY);
        return data.hasUUID("Record") ? new PinPause(data.getUUID("Record"), data.getLong("Until"), data.getInt("Left")) : null;
    }

    public void track(Entity carrier, String slot) {
        if (!(carrier.level() instanceof ServerLevel level)) return;
        Map<UUID, Location> locations = level.getServer().overworld().getData(LOCATIONS);
        var previous = locations.get(record);
        if (previous == null || !previous.holder().equals(carrier.getUUID()) || !previous.slot().equals(slot)) {
            locations.put(record, new Location(carrier.getUUID(), slot, until));
        }
    }

    @Nullable
    static Location locate(MinecraftServer server, UUID record) {
        return server.overworld().hasData(LOCATIONS) ? server.overworld().getData(LOCATIONS).get(record) : null;
    }

    static void forget(MinecraftServer server, UUID record) {
        if (server.overworld().hasData(LOCATIONS)) server.overworld().getData(LOCATIONS).remove(record);
    }

    static void prune(MinecraftServer server) {
        var world = server.overworld();
        if (world.hasData(LOCATIONS)) {
            world.getData(LOCATIONS).values().removeIf(loc -> loc.until() <= world.getGameTime());
        }
    }

    public void finish(MinecraftServer server) {
        if (OverwriteLifecycle.complete(server, PinOverwrite.HANDLER, record)) {
            forget(server, record);
        } else if (until > server.overworld().getGameTime()) {
            server.overworld().getData(LOCATIONS).put(record, new Location(record, "spent", until));
        }
    }

    void resume(CompoundTag pin, long now) {
        pin.remove(KEY);
        if (!pin.contains(BombUtil.HELD_FUSE_TAG)) pin.putLong("Detonate", Math.min(now, until) + left);
    }

    static void consumed(MinecraftServer server, CompoundTag pin) {
        PinPause pause = read(pin);
        if (pause != null) pause.finish(server);
    }
}
