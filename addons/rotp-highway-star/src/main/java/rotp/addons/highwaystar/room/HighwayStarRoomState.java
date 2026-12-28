package rotp.addons.highwaystar.room;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import rotp.addons.highwaystar.entity.HighwayStarSoleEntity;
import rotp.addons.highwaystar.network.HighwayStarRoomPayloads.ViewEndPayload;
import rotp.addons.highwaystar.network.HighwayStarRoomPayloads.ViewStartPayload;

public final class HighwayStarRoomState {
    public record RoomRef(UUID roomId, ResourceKey<Level> dimension) {
        private static final Codec<RoomRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("room_id").forGetter(RoomRef::roomId),
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(RoomRef::dimension)
        ).apply(instance, RoomRef::new));
    }

    private record Hunt(UUID victim, List<UUID> soles) {
        private static final Codec<Hunt> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("victim").forGetter(Hunt::victim),
                UUIDUtil.CODEC.listOf().fieldOf("soles").forGetter(Hunt::soles)
        ).apply(instance, Hunt::new));
    }

    public static final Codec<HighwayStarRoomState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            RoomRef.CODEC.optionalFieldOf("room").forGetter(state -> Optional.ofNullable(state.room)),
            Hunt.CODEC.optionalFieldOf("hunt").forGetter(state -> Optional.ofNullable(state.hunt))
    ).apply(instance, HighwayStarRoomState::new));

    @Nullable private RoomRef room;
    @Nullable private Hunt hunt;
    @Nullable private ResourceLocation recentCombatType;
    private long recentCombatTick;
    @Nullable private ViewStartPayload clientView;
    @Nullable private Entity clientPreview;
    private int clientTicks;

    public HighwayStarRoomState() {}

    private HighwayStarRoomState(Optional<RoomRef> room, Optional<Hunt> hunt) {
        this.room = room.orElse(null);
        this.hunt = hunt.orElse(null);
    }

    public boolean hasRoomOrHunt() {
        return room != null || hunt != null;
    }

    public void startHunt(UUID victim, List<UUID> soles) {
        hunt = soles.isEmpty() ? null : new Hunt(victim, List.copyOf(soles));
    }

    // Only the last Room's own burst counts. A recalled Stand can still have soles far from its user.
    public boolean isHunting(ServerPlayer owner) {
        if (hunt == null) {
            return false;
        }
        var level = owner.serverLevel();
        Entity victim = level.getEntity(hunt.victim());
        if (victim != null && victim.isAlive()) {
            for (UUID id : hunt.soles()) {
                if (level.getEntity(id) instanceof HighwayStarSoleEntity sole && sole.isAlive()
                        && owner.getUUID().equals(sole.getOwnerUUID()) && sole.isHunting(hunt.victim())) {
                    return true;
                }
            }
        }
        hunt = null;
        return false;
    }

    @Nullable
    public RoomRef getRoom() {
        return room;
    }

    @Nullable
    RoomRef replaceRoom(@Nullable RoomRef replacement) {
        RoomRef previous = room;
        room = replacement;
        return previous;
    }

    void rememberCombat(ResourceLocation entityType, long gameTick) {
        recentCombatType = entityType;
        recentCombatTick = gameTick;
    }

    @Nullable
    ResourceLocation recentCombatType(long gameTick, int maxAge) {
        long age = gameTick - recentCombatTick;
        return age >= 0 && age <= maxAge ? recentCombatType : null;
    }

    @Nullable
    public ViewStartPayload getClientView() {
        return clientView;
    }

    public void startClientView(ViewStartPayload view) {
        clearClientView();
        clientView = view;
    }

    public void endClientView(ViewEndPayload end) {
        if (clientView != null && clientView.roomId().equals(end.roomId())
                && clientView.dimension().equals(end.dimension())) {
            clearClientView();
        }
    }

    public void clearClientView() {
        clientView = null;
        clientPreview = null;
        clientTicks = 0;
    }

    public int getClientTicks() {
        return clientTicks;
    }

    public void tickClientView() {
        if (clientView != null && ++clientTicks >= clientView.durationTicks()) {
            clearClientView();
        }
    }

    @Nullable
    public Entity getClientPreview() {
        return clientPreview;
    }

    public void setClientPreview(@Nullable Entity preview) {
        clientPreview = preview;
    }
}
