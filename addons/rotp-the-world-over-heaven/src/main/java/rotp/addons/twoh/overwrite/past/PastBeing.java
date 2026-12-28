package rotp.addons.twoh.overwrite.past;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** Another being as the past remembers it: it may be gone, so the name stays with it. */
public record PastBeing(UUID id, ResourceLocation type, Component name, boolean player) {
    static final Codec<PastBeing> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(PastBeing::id),
            ResourceLocation.CODEC.fieldOf("type").forGetter(PastBeing::type),
            ComponentSerialization.CODEC.fieldOf("name").forGetter(PastBeing::name),
            Codec.BOOL.optionalFieldOf("player", false).forGetter(PastBeing::player)
    ).apply(instance, PastBeing::new));

    public static PastBeing of(Entity entity) {
        return new PastBeing(entity.getUUID(), BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
                entity.getName().copy(), entity instanceof Player);
    }

    /** Somebody of whom only the id is known: with their name if they can be found or are a player who was here, else without. */
    static PastBeing named(MinecraftServer server, UUID id) {
        LivingEntity being = find(server, id);
        if (being != null) return of(being);
        String known = server.getProfileCache() == null ? null : server.getProfileCache().get(id).map(GameProfile::getName).orElse(null);
        return known == null ? new PastBeing(id, BuiltInRegistries.ENTITY_TYPE.getDefaultKey(), Component.empty(), false)
                : new PastBeing(id, BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.PLAYER), Component.literal(known), true);
    }

    /** Null when the being is dead, gone, or in a chunk that is not loaded. */
    @Nullable
    public LivingEntity find(MinecraftServer server) {
        return find(server, id);
    }

    @Nullable
    static LivingEntity find(MinecraftServer server, UUID id) {
        if (server.getPlayerList().getPlayer(id) instanceof LivingEntity player) return player.isAlive() ? player : null;
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof LivingEntity living && living.isAlive() && !living.isRemoved()) return living;
        }
        return null;
    }
}
