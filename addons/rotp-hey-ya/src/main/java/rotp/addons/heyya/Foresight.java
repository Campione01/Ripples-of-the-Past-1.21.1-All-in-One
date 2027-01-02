package rotp.addons.heyya;

import java.util.Comparator;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.core.api.stand.StandUserSize;

@EventBusSubscriber(modid = HeyYaMod.MOD_ID)
public final class Foresight {
    public static final int RADIUS = 24;
    // How near the passive speaks up, and how far one place reaches around what it spoke of.
    private static final int PASSIVE_RADIUS = 6;
    private static final int MAX_TOLD_PLACES = 64;
    // D4C exposes this tag for other modules. It excludes replicas and is empty without D4C.
    private static final TagKey<Item> CORPSE_PARTS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_parts"));

    private Foresight() {}

    record Hint(@Nullable BlockPos block, @Nullable Entity contact, String message) {}

    public static int radius(LivingEntity user) {
        return Math.round(RADIUS * StandUserSize.stand(user).rangeScale());
    }

    static void ping(ServerPlayer user) {
        Hint hint = select(user);
        ForesightPayload.send(user, hint.block(), hint.contact(), null);
        HeyYaAbility.message(user, hint.message());
    }

    static Hint select(ServerPlayer user) {
        ServerLevel level = user.serverLevel();
        int radius = radius(user);
        AABB area = user.getBoundingBox().inflate(radius);
        Comparator<Entity> nearest = Comparator.<Entity>comparingDouble(user::distanceToSqr)
                .thenComparingInt(Entity::getId);
        ItemEntity part = level.getEntitiesOfClass(ItemEntity.class, area, item -> item.isAlive()
                && item.getItem().is(CORPSE_PARTS) && user.distanceToSqr(item) <= radius * radius)
                .stream().min(nearest).orElse(null);
        if (part != null) return new Hint(null, part, "foresight.corpse");
        BlockPos treasure = findTreasure(user, radius, pos -> false);
        if (treasure != null) return new Hint(treasure, null, "foresight.treasure");
        Mob ambush = level.getEntitiesOfClass(Mob.class, area, mob -> mob instanceof Enemy && mob.isAlive()
                && !user.isAlliedTo(mob) && user.distanceToSqr(mob) <= radius * radius)
                .stream().sorted(nearest).filter(mob -> behindCover(user, mob)).findFirst().orElse(null);
        return new Hint(null, ambush, ambush == null ? "foresight.clear" : "foresight.ambush");
    }

    static boolean validContact(Entity target) {
        return target.isAlive() && (!(target instanceof ItemEntity item) || item.getItem().is(CORPSE_PARTS));
    }

    static boolean nearTreasure(ServerPlayer user) {
        return findTreasure(user, passiveRadius(user), pos -> false) != null;
    }

    /** Whether treasure is close by at a place not told of yet; the place counts as told from then on. */
    static boolean tellOfTreasure(ServerPlayer user) {
        var told = user.getData(HeyYaMod.TOLD_TREASURE);
        var dimension = user.level().dimension();
        BlockPos found = findTreasure(user, passiveRadius(user), pos -> told.stream().anyMatch(place ->
                place.dimension() == dimension && place.pos().distSqr(pos) <= PASSIVE_RADIUS * PASSIVE_RADIUS));
        if (found == null) return false;
        if (told.size() >= MAX_TOLD_PLACES) told.removeFirst();
        told.add(GlobalPos.of(dimension, found));
        return true;
    }

    private static int passiveRadius(ServerPlayer user) {
        return Math.round(PASSIVE_RADIUS * StandUserSize.stand(user).rangeScale());
    }

    @Nullable
    public static BlockPos nearbyOpportunity(ServerPlayer recipient) {
        return findTreasure(recipient, PASSIVE_RADIUS, pos -> false);
    }

    static boolean rareOre(BlockState state) {
        return state.is(Tags.Blocks.ORES_DIAMOND) || state.is(Tags.Blocks.ORES_EMERALD)
                || state.is(Tags.Blocks.ORES_GOLD) || state.is(Blocks.ANCIENT_DEBRIS);
    }

    @Nullable
    private static BlockPos findTreasure(ServerPlayer user, int radius, Predicate<BlockPos> skipped) {
        ServerLevel level = user.serverLevel();
        BlockPos origin = user.blockPosition();
        int minX = origin.getX() - radius, maxX = origin.getX() + radius;
        int minZ = origin.getZ() - radius, maxZ = origin.getZ() + radius;
        int minY = Math.max(origin.getY() - radius, level.getMinBuildHeight());
        int maxY = Math.min(origin.getY() + radius, level.getMaxBuildHeight() - 1);
        Predicate<BlockState> candidate = state -> state.getBlock() instanceof ChestBlock || rareOre(state);
        BlockPos best = null;
        double bestDistance = radius * radius + 1;
        // Skip cold chunks and sections whose palette has no candidate.
        for (int x = minX >> 4; x <= maxX >> 4; x++) {
            for (int z = minZ >> 4; z <= maxZ >> 4; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (int y = minY >> 4; y <= maxY >> 4; y++) {
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(y));
                    if (section.hasOnlyAir() || !section.maybeHas(candidate)) continue;
                    for (BlockPos pos : BlockPos.betweenClosed(
                            Math.max(minX, x << 4), Math.max(minY, y << 4), Math.max(minZ, z << 4),
                            Math.min(maxX, (x << 4) + 15), Math.min(maxY, (y << 4) + 15), Math.min(maxZ, (z << 4) + 15))) {
                        double distance = origin.distSqr(pos);
                        if (distance >= bestDistance) continue;
                        BlockState state = section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
                        if (!candidate.test(state) || skipped.test(pos)) continue;
                        // Looking inside a chest would roll its loot with the wrong player's luck.
                        if (state.getBlock() instanceof ChestBlock
                                && (!(chunk.getBlockEntity(pos) instanceof ChestBlockEntity chest)
                                    || chest.getLootTable() == null)) continue;
                        best = pos.immutable();
                        bestDistance = distance;
                    }
                }
            }
        }
        return best;
    }

    private static boolean behindCover(ServerPlayer user, Mob mob) {
        // Vanilla sight clips can query intermediate chunks as well as the two endpoints.
        AABB path = new AABB(user.getEyePosition(), mob.getEyePosition()).inflate(0.001);
        BlockPos from = BlockPos.containing(path.minX, path.minY, path.minZ);
        BlockPos to = BlockPos.containing(path.maxX, path.maxY, path.maxZ);
        for (int x = from.getX() >> 4; x <= to.getX() >> 4; x++) {
            for (int z = from.getZ() >> 4; z <= to.getZ() >> 4; z++) {
                if (user.serverLevel().getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return !user.hasLineOfSight(mob);
    }

    @SubscribeEvent
    public static void expire(PlayerTickEvent.Post event) {
        ForesightPayload.expire(event.getEntity());
    }
}
