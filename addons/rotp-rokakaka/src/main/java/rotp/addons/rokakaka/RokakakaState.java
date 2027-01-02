package rotp.addons.rokakaka;

import java.util.Arrays;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.history.BodyTraces;

public final class RokakakaState implements BodyTraces {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, RokakakaAddon.MOD_ID);
    static final Supplier<AttachmentType<RokakakaState>> STATE = TYPES.register("rokakaka_state",
            () -> AttachmentType.builder(RokakakaState::new)
                    .serialize(CompoundTag.CODEC.xmap(tag -> {
                        var state = new RokakakaState();
                        state.load(tag);
                        return state;
                    }, RokakakaState::save)).build());
    static final Supplier<AttachmentType<WallEyesFusionState>> FUSION = TYPES.register("wall_eyes_fusion",
            () -> AttachmentType.builder(WallEyesFusionState::new)
                    .serialize(CompoundTag.CODEC.xmap(tag -> {
                        var state = new WallEyesFusionState();
                        state.load(tag);
                        return state;
                    }, WallEyesFusionState::save)).copyOnDeath().build());

    final byte[] zoneSeverities = new byte[7];
    byte neuroPetrification;
    byte tempLimbZone = -1;
    int tempLimbRemainingOnlineTicks;
    byte rockDiseaseStage;
    int rockDiseaseOnlineTicks;
    long exchangeCooldownDeadlineGameTime;
    long lastUseGameTime = -1;
    long pairingDeadlineGameTime = -1;
    @Nullable UUID pairingRefundTo;
    // The paid fruit, encoded when paid so that a refund returns the same name and data.
    @Nullable CompoundTag pairingPaid;
    int onlineTicks;
    int heartTicks;
    transient int restoreTicks;
    @Nullable transient Vec3 lastHeartPosition;
    transient boolean fusionDeathMarked;
    transient boolean heartMoving;
    transient boolean rapidBite;
    // Loaded, and its body not made to match: nobody tells when King Crimson puts a body back with a state of then.
    transient boolean unapplied;
    transient ExchangeFeedback.Contact contact = ExchangeFeedback.Contact.NONE;

    public int diseaseStage() { return rockDiseaseStage; }
    public int brain() { return neuroPetrification; }
    public boolean heartMoving() { return effective(6) == 1 && heartMoving; }
    public int pairingTicks(LivingEntity owner) {
        return (int) Math.max(0, pairingDeadlineGameTime - owner.level().getGameTime());
    }

    static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(RokakakaStateSyncPayload::register);
        bus.addListener(ExchangeFeedback::register);
        NeoForge.EVENT_BUS.addListener(RokakakaState::login);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RokakakaState::clonePlayer);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> snapshot(event.getEntity()));
        NeoForge.EVENT_BUS.addListener(RokakakaState::respawn);
        NeoForge.EVENT_BUS.addListener(RokakakaState::tracking);
    }

    /** A mob's melee cooldown with the attack-speed penalties of its stone arms and of rock disease applied. */
    public static int mobAttackInterval(LivingEntity mob, int ticks) {
        var state = peek(mob);
        if (state == null) return ticks;
        double speed = (1.0 - 0.20 * Math.max(state.effective(0), state.effective(1)))
                * (state.rockDiseaseStage >= 3 ? 0.80 : 1.0);
        return speed >= 1.0 ? ticks : (int) Math.ceil(ticks / speed);
    }

    public static RokakakaState get(LivingEntity entity) {
        return entity.getData(STATE);
    }

    @Nullable
    static RokakakaState peek(LivingEntity entity) {
        return entity.getExistingDataOrNull(STATE);
    }

    public int effective(int zone) {
        int temporary = zone == tempLimbZone ? 1 : 0;
        if (zone == 4 && neuroPetrification >= 3) temporary = neuroPetrification == 5 ? 2 : 1;
        return Math.max(zoneSeverities[zone], temporary);
    }

    void clearStone() {
        Arrays.fill(zoneSeverities, (byte) 0);
        neuroPetrification = 0;
        tempLimbZone = -1;
        tempLimbRemainingOnlineTicks = 0;
        heartTicks = restoreTicks = 0;
        lastHeartPosition = null;
        heartMoving = false;
    }

    void disease(int stage) {
        rockDiseaseStage = (byte) stage;
        rockDiseaseOnlineTicks = 0;
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putByteArray("Zones", zoneSeverities.clone());
        tag.putByte("Brain", neuroPetrification);
        tag.putByte("Limb", tempLimbZone);
        tag.putInt("LimbTicks", tempLimbRemainingOnlineTicks);
        tag.putByte("Disease", rockDiseaseStage);
        tag.putInt("DiseaseTicks", rockDiseaseOnlineTicks);
        tag.putLong("Cooldown", exchangeCooldownDeadlineGameTime);
        tag.putLong("LastUse", lastUseGameTime);
        tag.putLong("PairUntil", pairingDeadlineGameTime);
        if (pairingRefundTo != null) tag.putUUID("RefundTo", pairingRefundTo);
        if (pairingPaid != null) tag.put("Paid", pairingPaid.copy());
        tag.putInt("Online", onlineTicks);
        tag.putInt("Heart", heartTicks);
        return tag;
    }

    void load(CompoundTag tag) {
        clearStone();
        byte[] zones = tag.getByteArray("Zones");
        System.arraycopy(zones, 0, zoneSeverities, 0, Math.min(7, zones.length));
        neuroPetrification = tag.getByte("Brain");
        tempLimbZone = tag.contains("Limb") ? tag.getByte("Limb") : -1;
        tempLimbRemainingOnlineTicks = tag.getInt("LimbTicks");
        rockDiseaseStage = tag.getByte("Disease");
        rockDiseaseOnlineTicks = tag.getInt("DiseaseTicks");
        exchangeCooldownDeadlineGameTime = tag.getLong("Cooldown");
        lastUseGameTime = tag.contains("LastUse") ? tag.getLong("LastUse") : -1;
        pairingDeadlineGameTime = tag.contains("PairUntil") ? tag.getLong("PairUntil") : -1;
        pairingRefundTo = tag.hasUUID("RefundTo") ? tag.getUUID("RefundTo") : null;
        pairingPaid = tag.contains("Paid", Tag.TAG_COMPOUND) ? tag.getCompound("Paid").copy() : null;
        onlineTicks = tag.getInt("Online");
        heartTicks = tag.getInt("Heart");
        fusionDeathMarked = false;
        unapplied = true;
    }

    @Override
    public void onBodyPutBack(LivingEntity body) {
        load(new CompoundTag());
        snapshot(body);
    }

    static void sync(LivingEntity entity) {
        sync(entity, true);
    }

    static void snapshot(LivingEntity entity) {
        sync(entity, false);
    }

    private static void sync(LivingEntity entity, boolean changes) {
        if (entity.level().isClientSide()) return;
        Penalties.apply(entity);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, RokakakaStateSyncPayload.of(entity, changes));
    }

    static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof LivingEntity subject
                && (peek(subject) != null || subject.hasData(FUSION))) {
            PacketDistributor.sendToPlayer(watcher, RokakakaStateSyncPayload.of(subject));
        }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            WallEyesFusionState.reconcile(player);
            snapshot(player);
        }
    }

    static void clonePlayer(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // NeoForge has already copied both serialized attachments on End return and only fusion on death.
            WallEyesFusionState.reconcile(player);
            snapshot(player);
        }
    }

    static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            WallEyesFusionState.reconcile(player);
            if (!event.isEndConquered()) {
                if (WallEyesFusionState.get(player).fused) player.setHealth(player.getMaxHealth());
                if (!player.serverLevel().getServer().isHardcore()) {
                    var data = RokakakaWorldData.get(player.serverLevel().getServer());
                    if (data.sacrifices.remove(player.getUUID()) != null) data.setDirty();
                }
            }
            snapshot(player);
        }
    }
}
