package rotp.addons.madeinheaven.state;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.npc.Villager;

/**
 * A player reborn as a new person is a stranger to the world (owner, round 5): his tamed animals and horses go
 * wild, villagers forget their gossip about him, an allay forgets him. Loaded creatures change at once; each is
 * stamped with the generation of forgetting it has seen, and one loaded later from disk changes then. Only vanilla's
 * references by UUID are reached; other mods keep theirs.
 */
public final class ForgottenPersons {
    static final String STAMP = MadeInHeavenAddon.MOD_ID + ":forget_generation";

    private ForgottenPersons() {}

    static void forget(MinecraftServer server, UniverseSavedData data, UUID player) {
        int generation = data.forget(player);
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (remembers(entity)) {
                    CompoundTag persistent = entity.getPersistentData();
                    if (!data.exemptFromCut(entity)) {
                        forgetIn(entity, data, persistent.getInt(STAMP));
                    }
                    persistent.putInt(STAMP, generation);
                }
            }
        }
    }

    /** An entity joining a level: from disk, it forgets whoever became a new person since it was last seen. */
    public static void onJoin(Entity entity, boolean loadedFromDisk, UniverseSavedData data) {
        if (!data.forgetsAnyone() || !remembers(entity)) {
            return;
        }
        CompoundTag persistent = entity.getPersistentData();
        if (loadedFromDisk && !data.exemptFromCut(entity)) {
            forgetIn(entity, data, persistent.getInt(STAMP));
        }
        persistent.putInt(STAMP, data.forgetGeneration());
    }

    private static boolean remembers(Entity entity) {
        return entity instanceof TamableAnimal
                || entity instanceof AbstractHorse
                || entity instanceof Villager
                || entity instanceof Allay;
    }

    // seenGeneration: the last forgetting this entity has seen; only later ones reach it
    private static void forgetIn(Entity entity, UniverseSavedData data, int seenGeneration) {
        if (entity instanceof TamableAnimal pet && forgets(data, pet.getOwnerUUID(), seenGeneration)) {
            pet.setOrderedToSit(false);
            pet.setInSittingPose(false);
            pet.setTame(false, true);
            pet.setOwnerUUID(null);
        }
        if (entity instanceof AbstractHorse horse && forgets(data, horse.getOwnerUUID(), seenGeneration)) {
            horse.setOwnerUUID(null);
            horse.setTamed(false);
        }
        if (entity instanceof Villager villager) {
            for (UUID subject : List.copyOf(villager.getGossips().getGossipEntries().keySet())) {
                if (forgets(data, subject, seenGeneration)) {
                    for (GossipType type : GossipType.values()) {
                        villager.getGossips().remove(subject, type);
                    }
                }
            }
        }
        if (entity instanceof Allay allay) {
            Optional<UUID> liked = allay.getBrain().getMemory(MemoryModuleType.LIKED_PLAYER);
            if (liked.isPresent() && forgets(data, liked.get(), seenGeneration)) {
                allay.getBrain().eraseMemory(MemoryModuleType.LIKED_PLAYER);
            }
        }
    }

    private static boolean forgets(UniverseSavedData data, UUID subject, int seenGeneration) {
        if (subject == null) {
            return false;
        }
        int at = data.forgottenAt(subject);
        return at > 0 && at > seenGeneration;
    }
}
