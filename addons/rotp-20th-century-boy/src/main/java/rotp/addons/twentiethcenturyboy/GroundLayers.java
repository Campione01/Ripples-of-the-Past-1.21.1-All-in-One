package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.temporal.TemporalSuspensionInvalidationEvent;
import rotp.core.powersystem.standpower.StandPower;

/** Durable, ordered writes on the subject. Only the visible layer is sent to observers. */
@EventBusSubscriber(modid = TwentiethCenturyBoyAddon.MOD_ID)
final class GroundLayers {
    private static final ResourceLocation FIXED = id("ground_writes");
    private static final ResourceLocation WALK = id("mobile_guard_speed");

    private GroundLayers() {}

    static long now(LivingEntity user) {
        return user.level() instanceof ServerLevel level ? level.getServer().overworld().getGameTime()
                : user.level().getGameTime();
    }

    private static ListTag entries(CompoundTag data) {
        return data.getList("layers", Tag.TAG_COMPOUND);
    }

    static String generation(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        StandPower power = StandPower.get(user);
        String stand = power != null && power.hasPower() ? power.getPowerType().getId().toString() : "";
        String nativePhase = state == null || !state.worn ? "off" : state.summonId + "/" + state.anchored;
        return stand + "/" + nativePhase + "/" + (user.hasData(WRITES) ? user.getData(WRITES).getLong("revision") : 0);
    }

    static CompoundTag find(LivingEntity user, UUID id) {
        if (user.hasData(WRITES)) {
            var list = entries(user.getData(WRITES));
            for (int i = 0; i < list.size(); i++) {
                CompoundTag tag = list.getCompound(i);
                if (id.equals(tag.getUUID("id"))) {
                    return tag;
                }
            }
        }
        return null;
    }

    static boolean has(LivingEntity user, UUID record) {
        return find(user, record) != null;
    }

    static boolean otherWrite(LivingEntity user) {
        return user.hasData(WRITES) && !entries(user.getData(WRITES)).isEmpty();
    }

    static CompoundTag layer(LivingEntity user, ResourceLocation handler, ApplyContext context,
            String mode, double speed, long until, long groupEnd) {
        var tag = new CompoundTag();
        tag.putUUID("subject", user.getUUID());
        tag.putUUID("id", context.recordId());
        tag.putString("handler", handler.toString());
        tag.putString("mode", mode);
        tag.putLong("start", context.gameTime());
        tag.putLong("end", until);
        tag.putLong("groupEnd", groupEnd);
        tag.putDouble("speed", speed);
        if (mode.equals("strip")) {
            tag.putLong("oldFramesUntil", context.gameTime() + user.invulnerableTime);
        }
        DefenseState state = DefenseState.find(user);
        if (mode.equals("release") && state != null && state.worn) {
            tag.putBoolean("resume", true);
            tag.putBoolean("anchor", state.anchored);
            tag.putLong("started", state.started);
            tag.putLong("protectedAt", state.protectedAt);
        }
        return tag;
    }

    static void add(LivingEntity user, CompoundTag layer) {
        CompoundTag data = user.getData(WRITES);
        ListTag list = entries(data);
        list.add(layer.copy());
        data.put("layers", list);
        data.putLong("revision", data.getLong("revision") + 1);
        if (layer.getBoolean("resume")) {
            data.put("resume", layer.copy());
            StandPower power = StandPower.get(user);
            if (power != null && power.getPowerType() == STAND.get() && power.isSummoned()) {
                STAND.get().forceUnsummon(user, power);
            }
        }
        if (layer.getString("mode").equals("strip") && !data.contains("framesUntil")) {
            data.putLong("framesUntil", layer.getLong("oldFramesUntil"));
        }
        refresh(user, layer.getLong("start"));
        if (worn(user)) {
            restrain(user);
        }
    }

    private static void restrain(LivingEntity user) {
        user.stopUsingItem();
        user.stopRiding();
        if (user instanceof ServerPlayer player && player.isFallFlying()) {
            player.stopFallFlying();
        }
        user.setSprinting(false);
        if (movementLocked(user)) {
            user.setDeltaMovement(0, Math.min(user.getDeltaMovement().y, 0), 0);
            user.hurtMarked = true;
        }
    }

    static void remove(LivingEntity user, UUID record, long at) {
        CompoundTag data = user.getData(WRITES);
        ListTag list = entries(data);
        list.removeIf(tag -> record.equals(((CompoundTag) tag).getUUID("id")));
        data.putLong("revision", data.getLong("revision") + 1);
        refresh(user, at);
    }

    static void tick(LivingEntity user) {
        if (!showsTopWrite(user)) {
            // the body was put back: its writes are those of then, what they did to it is as of now
            user.getData(WRITES);
            refresh(user, now(user));
        }
        if (!user.hasData(WRITES)) {
            return;
        }
        ListTag list = entries(user.getData(WRITES));
        if (list.isEmpty()) {
            return;
        }
        long at = now(user);
        for (int i = 0; i < list.size(); i++) {
            if (list.getCompound(i).getLong("end") <= at || DefenseState.find(user) == null) {
                refresh(user, at);
                break;
            }
        }
        if (stripped(user)) {
            user.invulnerableTime = 0;
        }
    }

    private static boolean showsTopWrite(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        if (state == null) {
            return !otherWrite(user);
        }
        CompoundTag top = otherWrite(user) ? entries(user.getData(WRITES)).getCompound(
                entries(user.getData(WRITES)).size() - 1) : new CompoundTag();
        return state.mode.equals(top.getString("mode")) && state.writeStart == top.getLong("start")
                && state.writeEnd == top.getLong("end") && state.speed == top.getDouble("speed");
    }

    static void refresh(LivingEntity user, long at) {
        if (!(user.level() instanceof ServerLevel level) || !user.hasData(WRITES)) {
            return;
        }
        CompoundTag data = user.getData(WRITES);
        ListTag list = entries(data);
        boolean wasWorn = worn(user);
        var expired = new ArrayList<CompoundTag>();
        for (int i = list.size() - 1; i >= 0; i--) {
            var layer = list.getCompound(i);
            if (at >= layer.getLong("end")) {
                expired.add(layer);
                list.remove(i);
                data.putLong("revision", data.getLong("revision") + 1);
            }
        }
        DefenseState state = user.getData(STATE);
        CompoundTag visible = list.isEmpty() ? new CompoundTag() : list.getCompound(list.size() - 1);
        state.mode = visible.getString("mode");
        state.writeStart = visible.getLong("start");
        state.writeEnd = visible.getLong("end");
        state.speed = visible.getDouble("speed");
        // Keep this owner separate from the original anchor across overlapping writes.
        if (fixedByWrite(user)) {
            PowerEffectImmunity.protect(FIXED, user);
        } else {
            PowerEffectImmunity.unprotect(FIXED, user);
        }
        var speed = user.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            if (state.speed > 0 && state.speed < 1) {
                speed.addOrUpdateTransientModifier(new AttributeModifier(WALK, state.speed - 1,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            } else {
                speed.removeModifier(WALK);
            }
        }
        if (state.mode.equals("strip")) {
            user.invulnerableTime = 0;
        }
        if (data.contains("framesUntil") && !hasMode(list, "strip")) {
            if (user.invulnerableTime == 0) {
                user.invulnerableTime = (int) Math.max(0, data.getLong("framesUntil") - at);
            }
            data.remove("framesUntil");
        }
        if (data.contains("resume") && !hasMode(list, "release") && !fixedByWrite(user)) {
            CompoundTag previous = data.getCompound("resume");
            data.remove("resume");
            StandPower power = StandPower.get(user);
            if (user.isAlive() && power != null && power.getPowerType() == STAND.get() && !power.isSummoned()) {
                state.releaseEnd = 0;
                if (STAND.get().summon(user, power)) {
                    state = user.getData(STATE);
                    state.started = previous.getLong("started");
                    state.protectedAt = previous.getLong("protectedAt");
                    state.anchored = previous.getBoolean("anchor");
                    if (state.anchored) {
                        PowerEffectImmunity.protect(AnchorLock.ID, user);
                    }
                }
            }
        }
        state.send(user);
        // A suit layer uncovered by an expiry or an undo takes hold the way a new write does.
        if (!wasWorn && worn(user)) {
            restrain(user);
        }
        for (var finished : expired) {
            if (at >= finished.getLong("groupEnd")) {
                OverwriteLifecycle.complete(level.getServer(), ResourceLocation.parse(finished.getString("handler")),
                        finished.getUUID("id"));
            }
        }
    }

    private static boolean hasMode(ListTag list, String mode) {
        return list.stream().anyMatch(value -> mode.equals(((CompoundTag) value).getString("mode")));
    }

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity user && !user.level().isClientSide() && otherWrite(user)) {
            refresh(user, now(user));
        }
    }

    @SubscribeEvent
    public static void respawned(PlayerEvent.Clone event) {
        // The writes follow the player through death. The suit worn when one began belonged to the life that ended.
        if (event.isWasDeath() && event.getOriginal().hasData(WRITES)) {
            CompoundTag writes = event.getOriginal().getData(WRITES).copy();
            writes.remove("resume");
            event.getEntity().setData(WRITES, writes);
        }
    }

    /**
     * A player whom the world's history has put back joined with the writes of now; by this event his modifiers are off and he
     * has the writes of then, which may be none.
     */
    @SubscribeEvent
    public static void restored(PlayerEvent.PlayerRespawnEvent event) {
        Player user = event.getEntity();
        DefenseState state = DefenseState.find(user);
        if (!user.level().isClientSide() && (otherWrite(user) || state != null && !state.mode.isEmpty())) {
            // no writes of then: an empty list ends what the state still says
            user.getData(WRITES);
            refresh(user, now(user));
        }
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity user && !(user instanceof Player)
                && user.level() instanceof ServerLevel level && user.getRemovalReason() != null
                && user.getRemovalReason().shouldDestroy() && otherWrite(user)) {
            var list = entries(user.getData(WRITES));
            for (int i = 0; i < list.size(); i++) {
                var layer = list.getCompound(i);
                Fallen.add(level.getServer(), layer.getUUID("id"), user.getUUID(), layer.getLong("end"), now(user));
            }
        }
    }

    /** Group members that died under a write. An undo must not wait for a body that never loads again. */
    static final class Fallen extends SavedData {
        private static final String NAME = TwentiethCenturyBoyAddon.MOD_ID + "_fallen_members";
        private static final Factory<Fallen> FACTORY = new Factory<>(Fallen::new, Fallen::load);
        private final Map<UUID, Map<UUID, Long>> records = new HashMap<>();

        static boolean has(MinecraftServer server, UUID record, UUID subject) {
            Fallen data = server.overworld().getDataStorage().get(FACTORY, NAME);
            return data != null && data.records.getOrDefault(record, Map.of()).containsKey(subject);
        }

        private static void add(MinecraftServer server, UUID record, UUID subject, long end, long now) {
            Fallen data = server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
            data.records.values().forEach(members -> members.values().removeIf(until -> until <= now));
            data.records.values().removeIf(Map::isEmpty);
            if (end > now) {
                data.records.computeIfAbsent(record, key -> new HashMap<>()).put(subject, end);
            }
            data.setDirty();
        }

        private static Fallen load(CompoundTag tag, HolderLookup.Provider registries) {
            Fallen data = new Fallen();
            ListTag list = tag.getList("members", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag member = list.getCompound(i);
                if (member.hasUUID("record") && member.hasUUID("subject")) {
                    data.records.computeIfAbsent(member.getUUID("record"), key -> new HashMap<>())
                            .put(member.getUUID("subject"), member.getLong("end"));
                }
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            records.forEach((record, members) -> members.forEach((subject, end) -> {
                CompoundTag member = new CompoundTag();
                member.putUUID("record", record);
                member.putUUID("subject", subject);
                member.putLong("end", end);
                list.add(member);
            }));
            tag.put("members", list);
            return tag;
        }
    }

    @SubscribeEvent
    public static void replaced(TemporalSuspensionInvalidationEvent event) {
        if (event.reason() == TemporalSuspensionInvalidationEvent.Reason.STAND_CHANGE && event.player().hasData(WRITES)) {
            event.player().getData(WRITES).remove("resume");
        }
    }
}
