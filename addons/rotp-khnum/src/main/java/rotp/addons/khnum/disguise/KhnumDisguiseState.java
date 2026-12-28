package rotp.addons.khnum.disguise;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.khnum.KhnumAddon;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * The disguise on its user, so that it goes on with the Stand recalled. A synced attachment with no serializer: a
 * client gets it when it starts tracking the user, and nothing saves it, so a relog does not bring it back.
 */
public record KhnumDisguiseState(
        DisguiseMode mode,
        Optional<ResourceLocation> entityId,
        Optional<UUID> playerId,
        String playerName,
        String skinTextures,
        String skinSignature) {
    public static final KhnumDisguiseState NONE =
            new KhnumDisguiseState(
                    DisguiseMode.NONE,
                    Optional.empty(),
                    Optional.empty(),
                    "");
    public static final StreamCodec<
            RegistryFriendlyByteBuf, KhnumDisguiseState> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BYTE,
                    state -> state.mode().id(),
                    ByteBufCodecs.optional(
                            ResourceLocation.STREAM_CODEC),
                    KhnumDisguiseState::entityId,
                    ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC),
                    KhnumDisguiseState::playerId,
                    ByteBufCodecs.STRING_UTF8,
                    KhnumDisguiseState::playerName,
                    ByteBufCodecs.STRING_UTF8,
                    KhnumDisguiseState::skinTextures,
                    ByteBufCodecs.STRING_UTF8,
                    KhnumDisguiseState::skinSignature,
                    (id, entityId, playerId, playerName, textures, signature) ->
                            new KhnumDisguiseState(
                                    DisguiseMode.byId(id),
                                    entityId,
                                    playerId,
                                    playerName,
                                    textures,
                                    signature));

    public KhnumDisguiseState(DisguiseMode mode, Optional<ResourceLocation> entityId,
            Optional<UUID> playerId, String playerName) {
        this(mode, entityId, playerId, playerName, "", "");
    }

    public static KhnumDisguiseState of(@Nullable LivingEntity user) {
        KhnumDisguiseState state = user != null
                ? user.getExistingDataOrNull(
                        KhnumAddon.DISGUISE_STATE)
                : null;
        return state != null ? state : NONE;
    }

    public static void clear(@Nullable LivingEntity user) {
        if (user == null || user.level().isClientSide()) {
            return;
        }
        if (user.hasData(KhnumAddon.DISGUISE_STATE)) {
            user.removeData(KhnumAddon.DISGUISE_STATE);
        }
        DisguiseScaleService.reset(user);
    }

    public static boolean disguiseCreature(Mob user) {
        if (user.level().isClientSide() || !user.isAlive() || !KhnumAddon.isKhnumUser(user)
                || of(user).isDisguised() || !passesAsVillager(user)) {
            return false;
        }
        user.setData(KhnumAddon.DISGUISE_STATE, new KhnumDisguiseState(DisguiseMode.ENTITY,
                Optional.of(ResourceLocation.withDefaultNamespace("villager")), Optional.empty(), ""));
        return true;
    }

    /**
     * Whether a creature's body is close enough to a villager's of its age to wear the look: the look is drawn over
     * the creature's own hitbox and shadow, so a spider or an enderman would show a villager where its body is not.
     */
    public static boolean passesAsVillager(LivingEntity creature) {
        if (creature.getType() == EntityType.VILLAGER) {
            return false;
        }
        EntityDimensions villager = EntityType.VILLAGER.getDimensions().scale(creature.getAgeScale());
        float width = creature.getBbWidth() / villager.width();
        float height = creature.getBbHeight() / villager.height();
        return width >= 0.5F && width <= 1.6F && height >= 0.65F && height <= 1.35F;
    }

    public boolean isDisguised() {
        return mode != DisguiseMode.NONE;
    }
}
