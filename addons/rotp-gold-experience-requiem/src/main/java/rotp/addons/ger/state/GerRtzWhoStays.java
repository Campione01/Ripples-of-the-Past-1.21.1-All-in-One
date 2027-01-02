package rotp.addons.ger.state;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.WholeWorldSession.Being;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.state.GerRtzMark.MadeOf;
import rotp.addons.kingcrimson.state.KingCrimsonCreatureErase;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.level.ChunkPos;

/**
 * Whom a zero leaves as they are. The user, their Stand and every creature that is not hostile stay where they stand; the
 * hostile ones and all other players go back, and their dead stay dead. A creature nobody can judge stays. Things are never
 * among them. Nor is a creature that something else has become since, for that is there again. Whoever an immunity keeps out is
 * added by the core.
 */
final class GerRtzWhoStays {
    /** Data packs keep these out of this rewind: what has landed is no plan that could be undone. */
    private static final TagKey<EntityType<?>> KEEP_LANDED_VISUAL = TagKey.create(
            Registries.ENTITY_TYPE, GoldExperienceRequiemAddon.id("rtz_keep_landed_visual"));

    /** NeoForge's key for an entity's own data in its save. */
    private static final String PERSISTENT_DATA = "NeoForgeData";

    private GerRtzWhoStays() {}

    static Set<UUID> deadPlayers(GerRtzMark mark, MinecraftServer server) {
        Set<UUID> stays = new HashSet<>();
        for (UUID id : mark.session().playersReached()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && player.isDeadOrDying()) {
                stays.add(id);
            }
        }
        return stays;
    }

    /** @param beings is filled with all that the mark knows of */
    static Set<UUID> of(ServerPlayer user, GerRtzMark mark, Map<UUID, Being> beings) {
        MinecraftServer server = user.server;
        Set<UUID> stays = deadPlayers(mark, server);
        stays.add(user.getUUID());
        Entity stand = GoldExperienceRequiemAddon.activeStand(user);
        if (stand != null) {
            stays.add(stand.getUUID());
        }
        for (Being being : mark.session().beings()) {
            beings.put(being.id(), being);
            Entity live = find(server, being.id());
            if (isBodyOfAnErase(being) || (live != null ? stays(user, mark, live) : staysAway(mark, being))) {
                stays.add(being.id());
            }
        }
        mark.conversions().forEach((after, conversion) -> {
            Being first = beings.get(conversion.first());
            if (first == null || first.then() == null) {
                return;
            }
            if (!conversion.wasHostile()) {
                stays.remove(after);
            }
            else if (stays.contains(after)) {
                stays.add(first.id());
            }
        });
        mark.dinosaursMade().forEach((dinosaur, of) -> {
            Being being = beings.get(dinosaur);
            if (being != null && being.then() == null && comesBack(mark, of, stays)) {
                stays.remove(dinosaur);
            }
        });
        return stays;
    }

    /** A block with its chunk, an item with the bag it was in. */
    private static boolean comesBack(GerRtzMark mark, MadeOf of, Set<UUID> stays) {
        return of.block() != null
                ? mark.session().reaches(of.block().dimension(), new ChunkPos(of.block().pos()))
                : mark.session().playersReached().contains(of.carrier()) && !stays.contains(of.carrier());
    }

    /**
     * Takes those dinosaurs of the mark out of the ones that stay whose source has come out or gone in since: it goes back by
     * itself, and they would be left without it or with a second one.
     *
     * @return them, for they are no opponents all the same
     */
    static Set<UUID> takeOutRefilled(GerRtzMark mark, Map<UUID, Being> beings, Set<UUID> stays) {
        Set<UUID> refilled = new HashSet<>(mark.dinosaursRefilled());
        refilled.removeIf(dinosaur -> beings.get(dinosaur) == null || beings.get(dinosaur).then() == null);
        refilled.retainAll(stays);
        stays.removeAll(refilled);
        return refilled;
    }

    /**
     * The body with which a creature hunts inside its Time Erase is a plain creature of its kind, and goes with the erase.
     * One brought back from a sample taken in the erase would be a second creature for good.
     */
    private static boolean isBodyOfAnErase(Being being) {
        CompoundTag then = being.then();
        // a constant: it is read without King Crimson too
        return then != null && then.getCompound(PERSISTENT_DATA).getBoolean(KingCrimsonCreatureErase.FAKE_BODY_TAG);
    }

    static boolean keepsLandedVisual(EntityType<?> type) {
        return type.is(KEEP_LANDED_VISUAL);
    }

    private static boolean stays(ServerPlayer user, GerRtzMark mark, Entity live) {
        if (live instanceof StandEntity stand) {
            LivingEntity standUser = stand.getUser();
            if (standUser == null || standUser == user) {
                return true;
            }
            return standUser instanceof ServerPlayer player ? player.isDeadOrDying() : stays(user, mark, standUser);
        }
        if (!(live instanceof LivingEntity living) || !isCreature(live.getType())) {
            return keepsLandedVisual(live.getType());
        }
        return living.isDeadOrDying()
                ? mark.diedHostile(living.getUUID())
                : !GerSides.isHostile(user, living);
    }

    private static boolean staysAway(GerRtzMark mark, Being being) {
        EntityType<?> kind = being.kind();
        if (kind != null && keepsLandedVisual(kind)) {
            return true;
        }
        if (being.gone()) {
            return mark.diedHostile(being.id());
        }
        Boolean hostile = mark.hostileAsItLeft(being.id());
        if (hostile != null) {
            return !hostile;
        }
        return kind != null && isCreature(kind) && kind.getCategory() != MobCategory.MONSTER;
    }

    /** An armor stand is alive to the game alone: it is a thing somebody has set up. */
    static boolean isCreature(EntityType<?> type) {
        return type != EntityType.ARMOR_STAND && DefaultAttributes.hasSupplier(type);
    }

    @Nullable
    static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }
}
