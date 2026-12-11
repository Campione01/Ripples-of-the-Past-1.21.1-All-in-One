package rotp.addons.whitesnake.blockentity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.block.MeltHeartBlock;
import rotp.addons.whitesnake.block.MeltHeartSpared;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class MeltHeartBlockEntity extends BlockEntity {
    private static final String OWNER_ID_TAG = "OwnerId";
    private static final String SPARED_TAG = "Spared";
    private static final String ABILITY_NAME = "melt_your_heart";
    public static final int SPARED_REFRESH_TICKS = 10;
    // a player this near is listed before he can walk into the melt
    private static final double SPARED_REACH = 16.0D;

    @Nullable
    private UUID ownerId;
    private List<UUID> spared = List.of();

    public MeltHeartBlockEntity(
            BlockPos position, BlockState state) {
        super(
                WhitesnakeAddon.MELT_HEART_BLOCK_ENTITY.get(),
                position,
                state);
    }

    public void initialize(UUID ownerId) {
        this.ownerId = ownerId;
        setChanged();
        if (level instanceof ServerLevel server) {
            spared = sparedNow(server);
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Nullable
    public UUID ownerId() {
        return ownerId;
    }

    public List<UUID> sparedPlayers() {
        return spared;
    }

    public boolean sparesOnClient(LivingEntity living) {
        UUID controller = living.getControllingPassenger() instanceof Player rider ? rider.getUUID() : null;
        return MeltHeartSpared.spares(spared, living instanceof Player, living.getUUID(), controller);
    }

    // UF4-CG-D07: a client knows no bonds, so the server lists the players near a creature's melt that it spares
    private List<UUID> sparedNow(ServerLevel level) {
        if (ownerId == null || !(level.getEntity(ownerId) instanceof Mob)) {
            return List.of();
        }
        List<UUID> players = new ArrayList<>();
        for (Player player : level.getEntitiesOfClass(Player.class, new AABB(worldPosition).inflate(SPARED_REACH))) {
            if (MeltHeartBlock.spares(level, worldPosition, player)) {
                players.add(player.getUUID());
            }
        }
        players.sort(null);
        return List.copyOf(players);
    }

    // the owner's id goes to the client with the chunk and with each update, for the HUD's recall sign (OQ-C04); the
    // players a creature's melt spares go with it
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        tag.putLongArray(SPARED_TAG, MeltHeartSpared.encode(spared));
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public static void serverTick(
            Level level,
            BlockPos position,
            BlockState state,
            MeltHeartBlockEntity blockEntity) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!blockEntity.hasValidOwner(serverLevel)) {
            serverLevel.removeBlock(position, false);
            return;
        }
        if (serverLevel.getGameTime() % SPARED_REFRESH_TICKS == 0) {
            List<UUID> now = blockEntity.sparedNow(serverLevel);
            if (!now.equals(blockEntity.spared)) {
                blockEntity.spared = now;
                serverLevel.sendBlockUpdated(position, state, state, Block.UPDATE_CLIENTS);
            }
        }
    }

    private boolean hasValidOwner(ServerLevel level) {
        if (ownerId == null) {
            return false;
        }
        LivingEntity owner = findOwner(level, ownerId);
        return owner != null
                && owner.level() == level
                && WhitesnakeAddon.holdsWhitesnakeSkill(
                        owner, ABILITY_NAME);
    }

    @Nullable
    private static LivingEntity findOwner(
            ServerLevel level, UUID ownerId) {
        Entity entity = level.getEntity(ownerId);
        if (entity instanceof LivingEntity living) {
            return living;
        }
        ServerPlayer player =
                level.getServer().getPlayerList().getPlayer(ownerId);
        return player;
    }

    @Override
    protected void saveAdditional(
            CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (ownerId != null) {
            tag.putUUID(OWNER_ID_TAG, ownerId);
        }
    }

    @Override
    protected void loadAdditional(
            CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ownerId = tag.hasUUID(OWNER_ID_TAG)
                ? tag.getUUID(OWNER_ID_TAG)
                : null;
        spared = MeltHeartSpared.decode(tag.getLongArray(SPARED_TAG));
    }
}
