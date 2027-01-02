package rotp.addons.stand_bearing_creatures.util;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandWorldRecords;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;

@EventBusSubscriber(modid = MobsWithPowersAddon.MOD_ID)
public final class MobStandHistory extends SavedData {
    static final String FILE = "rotp_mwp_killed_stands";
    static final String COUNTED_KEY = "CountedAsAppeared";
    private static final String KILLED_KEY ="rotp_mwp/Settings.killedStands";
    private static final String MULTIPLIER_KEY = "rotp_mwp/Settings.killedStandWeightMultiplier";
    private static final Factory<MobStandHistory> FACTORY = new Factory<>(MobStandHistory::new, MobStandHistory::load);
    // A stale settings page must not remove a later kill of the same Stand.
    private final Map<ResourceLocation, UUID> killed = new HashMap<>();
    // false only for a file from before the world kept a list of the Stands that have appeared
    private boolean countedAsAppeared = true;

    public static void register() {
        StandWorldRecords.register(KILLED_KEY, "rotp_mwp.configuration.killedStands",
                server -> get(server).records(), (server, record) -> get(server).remove(record));
    }

    static MobStandHistory get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
    }

    /**
     * An older world's kills count as appearances, once: whoever takes such a Stand off the list has it come again. Before
     * the world's first creature is loaded or born.
     */
    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            MobStandHistory history = get(level.getServer());
            if (!history.countedAsAppeared) {
                history.killed.keySet().forEach(stand -> AppearedStands.add(level.getServer(), stand));
                history.countedAsAppeared = true;
                history.setDirty();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)
                || EntitySimulations.isSimulated(mob) || !MobPowerUtil.hasStand(mob) && !StandSlots.holdsExtraStand(mob)
                || !playerKill(level, event.getSource())) {
            return;
        }
        MobStandHistory history = get(level.getServer());
        for (StandPower power : StandSlots.powers(mob)) {
            power.getStandInstance().ifPresent(stand -> history.record(stand.getStandId()));
        }
    }

    /** Whether a player is behind this blow: themselves, their Stand or a creature of theirs. */
    static boolean playerKill(ServerLevel level, DamageSource source) {
        LivingEntity attacker = CreatureBonds.attackOrigin(source);
        if (attacker == null) {
            StandDamageContext.Owner stand = StandDamageContext.attackerOf(source);
            attacker = stand != null ? stand.power().getUser() : null;
        }
        if (attacker == null || EntitySimulations.isSimulated(attacker)) {
            return false;
        }
        if (attacker instanceof Player) {
            return true;
        }
        UUID owner = CreatureBonds.ownerOf(attacker);
        return owner != null && CreatureBonds.ownerEntity(level, owner) instanceof Player;
    }

    private void record(ResourceLocation id) {
        if (!killed.containsKey(id)) {
            killed.put(id, UUID.randomUUID());
            setDirty();
        }
    }

    private List<String> records() {
        return killed.entrySet().stream().map(entry -> entry.getKey() + "#" + entry.getValue()).sorted().toList();
    }

    private void remove(String record) {
        int separator = record.lastIndexOf('#');
        if (separator <= 0) return;
        ResourceLocation id = ResourceLocation.tryParse(record.substring(0, separator));
        UUID token = killed.get(id);
        if (token != null && record.equals(id + "#" + token)) {
            killed.remove(id);
            setDirty();
        }
    }

    static double multiplier(ResourceLocation id) {
        return multiplier(ServerLifecycleHooks.getCurrentServer(), id);
    }

    public static double multiplier(@Nullable MinecraftServer server, ResourceLocation id) {
        if (server == null || !server.isSameThread()) {
            return StandWorldRecords.clientMultiplier(id, KILLED_KEY, MULTIPLIER_KEY);
        }
        if (StandUniquenessApi.isOnExcludedDisc(server, id)) {
            return 0.0D;
        }
        return get(server).killed.containsKey(id) ? MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.getAsDouble() : 1.0D;
    }

    static MobStandHistory load(CompoundTag tag, HolderLookup.Provider registries) {
        MobStandHistory history = new MobStandHistory();
        CompoundTag entries = tag.getCompound("Killed");
        for (String key : entries.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null && entries.hasUUID(key)) {
                history.killed.put(id, entries.getUUID(key));
            }
        }
        history.countedAsAppeared = tag.getBoolean(COUNTED_KEY);
        return history;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag entries = new CompoundTag();
        killed.forEach((id, token) -> entries.putUUID(id.toString(), token));
        tag.put("Killed", entries);
        tag.putBoolean(COUNTED_KEY, countedAsAppeared);
        return tag;
    }
}
