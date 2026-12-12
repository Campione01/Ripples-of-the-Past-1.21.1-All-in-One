package rotp.addons.softandwet.ladder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.core.api.block.EntitySoftLandingDecision;
import rotp.core.api.block.EntitySoftLandingProviders;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.util.functions.JojoModUtil;

public final class BubbleLadders {
    private BubbleLadders() {}

    public static void register() {
        EntitySoftLandingProviders.register(ResourceLocation.fromNamespaceAndPath(SoftAndWetAddon.MOD_ID, "bubble_ladder"),
                query -> query.blockState().is(SoftAndWetAddon.BUBBLE_SCAFFOLD.get())
                        ? EntitySoftLandingDecision.softBounce(0, 0) : EntitySoftLandingDecision.pass());
    }

    public static boolean place(LivingEntity user, int index) {
        return place(user, Trail.start(user), index);
    }

    public static boolean place(LivingEntity user, Trail trail, int index) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive()
                || index < 0 || index >= SoftAndWetTuning.LADDER_STEPS) {
            return false;
        }
        BlockPos pos = trail.position(index);
        if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos) || !canPlace(level, pos, user)) {
            return false;
        }

        if (!level.setBlockAndUpdate(pos, SoftAndWetAddon.BUBBLE_SCAFFOLD.get().defaultBlockState())) {
            return false;
        }
        long now = level.getGameTime();
        LadderData data = data(level);
        // Keep unloaded positions in the owner cap until they expire or are removed.
        discardMatching(level, entry -> entry.getValue().expiresAt() <= now);
        data.blocks.put(pos, new PlacedBlock(user.getUUID(), now + SoftAndWetTuning.LADDER_LIFETIME));
        data.setDirty();
        List<BlockPos> owned = matching(data, entry -> entry.getValue().owner().equals(user.getUUID()));
        for (int i = 0; i < owned.size() - SoftAndWetTuning.LADDER_CAP; i++) {
            discard(level, owned.get(i));
        }
        level.playSound(null, pos, SoftAndWetAddon.BUBBLE_LADDER_SOUND.get(), SoundSource.BLOCKS, 1, 1);
        return true;
    }

    private static boolean canPlace(ServerLevel level, BlockPos pos, LivingEntity user) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return !(user instanceof Player player) || level.mayInteract(player, pos);
        }
        return state.canBeReplaced() && state.getDestroySpeed(level, pos) >= 0
                && JojoModUtil.canEntityDestroy(level, pos, state, user);
    }

    public static void clearOwned(LivingEntity user) {
        if (user.level() instanceof ServerLevel level) {
            clearOwned(level, user.getUUID());
        }
    }

    public static void clearOwned(ServerLevel level, UUID owner) {
        discardMatching(level, entry -> entry.getValue().owner().equals(owner));
    }

    public static void onNullification(StandNullificationEvent.Others event) {
        discardMatching(event.getLevel(), entry ->
                !event.isCaster(entry.getValue().owner()) && event.isInRange(entry.getKey()));
    }

    static void tickPlacedBlock(ServerLevel level, BlockPos pos) {
        PlacedBlock block = data(level).blocks.get(pos);
        if (block == null || block.expiresAt() <= level.getGameTime()) {
            discard(level, pos);
        }
    }

    static void untrack(ServerLevel level, BlockPos pos) {
        LadderData data = data(level);
        if (data.blocks.remove(pos) != null) {
            data.setDirty();
        }
    }

    private static void discardMatching(ServerLevel level, Predicate<Map.Entry<BlockPos, PlacedBlock>> selector) {
        for (BlockPos pos : matching(data(level), selector)) {
            discard(level, pos);
        }
    }

    private static List<BlockPos> matching(LadderData data, Predicate<Map.Entry<BlockPos, PlacedBlock>> selector) {
        List<BlockPos> matching = new ArrayList<>();
        for (Map.Entry<BlockPos, PlacedBlock> entry : data.blocks.entrySet()) {
            if (selector.test(entry)) {
                matching.add(entry.getKey());
            }
        }
        return matching;
    }

    private static void discard(ServerLevel level, BlockPos pos) {
        untrack(level, pos);
        if (level.hasChunkAt(pos) && level.getBlockState(pos).is(SoftAndWetAddon.BUBBLE_SCAFFOLD.get())) {
            level.removeBlock(pos, false);
        }
    }

    private static LadderData data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(LadderData.FACTORY, "rotp_sw_bubble_ladder");
    }

    public record Trail(Vec3 origin, Vec3 step) {
        public static Trail start(LivingEntity user) {
            float pitch = user.getXRot();
            if (Math.abs(pitch) > SoftAndWetTuning.LADDER_VERTICAL_PITCH) {
                return new Trail(user.position(), new Vec3(0, pitch < 0 ? 1 : -1, 0));
            }
            Vec3 look = user.getLookAngle();
            double stride = Math.max(Math.abs(look.x), Math.abs(look.z));
            return new Trail(user.position().subtract(0, 1, 0), new Vec3(look.x / stride, 0, look.z / stride));
        }

        public BlockPos position(int index) {
            int distance = step.y > 0 ? index : index + 1;
            return BlockPos.containing(origin.add(step.scale(distance)));
        }
    }

    private record PlacedBlock(UUID owner, long expiresAt) {}

    private static final class LadderData extends SavedData {
        private static final Factory<LadderData> FACTORY = new Factory<>(LadderData::new, LadderData::load);
        private final Map<BlockPos, PlacedBlock> blocks = new LinkedHashMap<>();

        private static LadderData load(CompoundTag tag, HolderLookup.Provider registries) {
            LadderData data = new LadderData();
            ListTag placements = tag.getList("Placements", Tag.TAG_COMPOUND);
            for (int i = 0; i < placements.size(); i++) {
                CompoundTag entry = placements.getCompound(i);
                if (entry.hasUUID("Owner")) {
                    data.blocks.put(BlockPos.of(entry.getLong("Position")),
                            new PlacedBlock(entry.getUUID("Owner"), entry.getLong("ExpiresAt")));
                }
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag placements = new ListTag();
            blocks.forEach((pos, block) -> {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("Owner", block.owner());
                entry.putLong("Position", pos.asLong());
                entry.putLong("ExpiresAt", block.expiresAt());
                placements.add(entry);
            });
            tag.put("Placements", placements);
            return tag;
        }
    }
}
