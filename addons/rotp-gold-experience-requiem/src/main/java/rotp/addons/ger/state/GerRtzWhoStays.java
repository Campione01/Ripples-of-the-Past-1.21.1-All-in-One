package rotp.addons.ger.state;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.WholeWorldSession.Being;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

/**
 * Whom a zero leaves as they are. The user, their Stand and every creature that is not hostile stay where they stand; the
 * hostile ones and all other players go back, and their dead stay dead. A creature nobody can judge stays. Things are never
 * among them. Whoever an immunity keeps out is added by the core.
 */
final class GerRtzWhoStays {
    /** Data packs keep these out of this rewind: what has landed is no plan that could be undone. */
    private static final TagKey<EntityType<?>> KEEP_LANDED_VISUAL = TagKey.create(
            Registries.ENTITY_TYPE, GoldExperienceRequiemAddon.id("rtz_keep_landed_visual"));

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

    static Set<UUID> of(ServerLevel level, ServerPlayer user, GerRtzMark mark, Map<UUID, Being> beings) {
        MinecraftServer server = level.getServer();
        Set<UUID> stays = deadPlayers(mark, server);
        stays.add(user.getUUID());
        Entity stand = GoldExperienceRequiemAddon.activeStand(user);
        if (stand != null) {
            stays.add(stand.getUUID());
        }
        for (Being being : mark.session().beings()) {
            beings.put(being.id(), being);
            Entity live = find(server, being.id());
            if (live != null ? stays(user, mark, live) : staysAway(mark, being)) {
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
        return stays;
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
