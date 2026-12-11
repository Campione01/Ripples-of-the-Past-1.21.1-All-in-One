package rotp.addons.madeinheaven.state;

import javax.annotation.Nullable;

import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * The acceleration across a whole-world rewind (owner, Bites the Dust G3 group 2 item 5): the session is kept in memory
 * only, so the core cannot rewind it; this participant takes it back to what it was at the mark, so that the world's day
 * time, which the core puts back, is no longer set forward again as rule G3 does for a rewind of the day time alone. An
 * acceleration begun or stopped after the mark is a node of the fate ledger, which starts or stops it again by itself
 * at its moment after the rewind, with no conditions.
 */
public final class AccelerationHistory implements HistoryParticipant {
    public static final ResourceLocation ID = MadeInHeavenAddon.id("time_acceleration");
    /** The fate node of an acceleration begun or stopped: payload "Event", "Mode" and "MergedClimb". */
    public static final ResourceLocation NODE = MadeInHeavenAddon.id("acceleration");
    private static final ResourceLocation CAUSE = MadeInHeavenAddon.id("time_system");

    private AccelerationHistory() {}

    /** At mod construction. */
    public static void register() {
        HistoryParticipants.register(new AccelerationHistory());
        FateLedger.registerNodeKind(NODE, AccelerationHistory::bringAbout);
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public CompoundTag captureAtMark(MinecraftServer server, HistorySession session) {
        return MadeInHeavenAddon.accelerationState(server.overworld()).saveForHistory();
    }

    @Nullable
    @Override
    public Runnable restore(MinecraftServer server, HistorySession session, @Nullable CompoundTag marked,
            RewindRequest request) {
        CompoundTag now = MadeInHeavenAddon.accelerationState(server.overworld()).saveForHistory();
        CompoundTag back = marked != null ? marked : new CompoundTag();
        if (now.equals(back)) {
            return null;
        }
        TimeAccelerationService.restoreSession(server, back);
        return () -> TimeAccelerationService.restoreSession(server, now);
    }

    /** A climb begun or stopped by its owner, for the recordings that follow him. */
    static void record(ServerPlayer owner, String event, TimeAccelerationState state) {
        MinecraftServer server = owner.getServer();
        if (server == null) {
            return;
        }
        CompoundTag payload = new CompoundTag();
        payload.putString("Event", event);
        payload.putInt("Mode", state.mode().ordinal());
        if (state.isMergedClimb()) {
            payload.putBoolean("MergedClimb", true);
        }
        FateLedger.node(server, NODE, owner.getUUID(), payload, FateCause.ofAbility(CAUSE));
    }

    private static void bringAbout(LivingEntity subject, FateNode node) {
        if (!(subject instanceof ServerPlayer owner)) {
            return;
        }
        CompoundTag payload = node.payload();
        if ("start".equals(payload.getString("Event"))) {
            TimeAccelerationMode[] modes = TimeAccelerationMode.values();
            TimeAccelerationService.startByFate(owner, modes[Math.floorMod(payload.getInt("Mode"), modes.length)],
                    payload.getBoolean("MergedClimb"));
        }
        else if ("clear".equals(payload.getString("Event"))) {
            TimeAccelerationService.clearIfOwner(owner, TimeAccelerationService.ClearReason.MANUAL);
        }
    }
}
