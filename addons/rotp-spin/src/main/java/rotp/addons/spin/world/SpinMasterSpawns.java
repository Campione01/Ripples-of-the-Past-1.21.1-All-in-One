package rotp.addons.spin.world;

import java.util.HashSet;
import java.util.Set;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.entity.SpinMasterEntity;
import rotp.addons.spin.power.SpinBiomes;

public final class SpinMasterSpawns {
    private SpinMasterSpawns() {}

    public static boolean canSpawn(EntityType<SpinMasterEntity> type, ServerLevelAccessor level, MobSpawnType reason,
            BlockPos pos, RandomSource random) {
        return level.getBlockState(pos.below()).isValidSpawn(level, pos.below(), type)
                && level.getRawBrightness(pos, 0) >= SpinConfig.MASTER_MIN_LIGHT.get()
                && (!(level instanceof ServerLevel server) || SpinMasterSites.get(server).allows(pos))
                && (reason != MobSpawnType.NATURAL && reason != MobSpawnType.CHUNK_GENERATION || rollNatural(random));
    }

    public static boolean rollNatural(RandomSource random) {
        return SpinMasterSpawnRules.rolled(random.nextDouble(), SpinConfig.MASTER_NATURAL_CHANCE.get());
    }

    public static boolean rollVillage(RandomSource random) {
        return SpinMasterSpawnRules.rolled(random.nextDouble(), SpinConfig.MASTER_VILLAGE_SPAWN_CHANCE.get());
    }

    public static void tickVillages(ServerLevel level) {
        if (!SpinConfig.MASTER_VILLAGE_SPAWN.get()
                || !SpinMasterSpawnRules.isCheckTick(level.getGameTime(), SpinConfig.MASTER_VILLAGE_CHECK_INTERVAL.get())) return;
        Set<ChunkPos> checked = new HashSet<>();
        for (var player : level.players()) {
            if (!player.isSpectator()) visit(level, player.blockPosition(), checked);
        }
    }

    private static void visit(ServerLevel level, BlockPos pos, Set<ChunkPos> checked) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var chunks = level.getChunkSource();
        var here = chunks.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (here == null) return;
        // StructureManager resolves every reference synchronously, including distant village starts.
        var starts = new java.util.ArrayList<StructureStart>();
        here.getAllReferences().forEach((structure, references) -> {
            if (!registry.getResourceKey(structure).map(key -> registry.getHolderOrThrow(key).is(StructureTags.VILLAGE)).orElse(false)) return;
            for (long ref : references) {
                var source = chunks.getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref));
                if (source != null) {
                    var start = source.getStartForStructure(structure);
                    if (start != null) starts.add(start);
                }
            }
        });
        for (StructureStart start : starts) {
            if (!start.isValid()) continue;
            var box = start.getBoundingBox();
            if (pos.getX() < box.minX() || pos.getX() > box.maxX()
                    || pos.getZ() < box.minZ() || pos.getZ() > box.maxZ()) continue;
            if (!checked.add(start.getChunkPos())) return;
            var origin = start.getChunkPos().getWorldPosition();
            if (chunks.getChunkNow(origin.getX() >> 4, origin.getZ() >> 4) == null) return;
            var center = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin);
            double radius = SpinConfig.MASTER_VILLAGE_RADIUS.get();
            if (!SpinMasterSpawnRules.categoryListed(SpinBiomes.category(level, center), SpinConfig.MASTER_VILLAGE_BIOME_CATEGORIES.get())
                    || !level.getEntitiesOfClass(SpinMasterEntity.class, new AABB(center.getX() - radius, box.minY() - radius,
                            center.getZ() - radius, center.getX() + radius, box.maxY() + radius, center.getZ() + radius)).isEmpty()
                    || !rollVillage(level.random)) return;
            int spread = SpinConfig.MASTER_VILLAGE_SPAWN_SPREAD.get();
            for (int i = 0; i < SpinConfig.MASTER_VILLAGE_SPAWN_ATTEMPTS.get(); i++) {
                BlockPos column = center.offset(SpinMasterSpawnRules.spreadOffset(level.random.nextDouble(), spread),
                        0, SpinMasterSpawnRules.spreadOffset(level.random.nextDouble(), spread));
                if (chunks.getChunkNow(column.getX() >> 4, column.getZ() >> 4) == null
                        || !SpinMasterSites.get(level).allows(column)) continue;
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
                var type = SpinAddon.SPIN_MASTER.get();
                if (!SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, top, type)) continue;
                SpinMasterEntity master = type.create(level);
                if (master == null) return;
                master.moveTo(top.getX() + 0.5D, top.getY(), top.getZ() + 0.5D, level.random.nextFloat() * 360.0F, 0.0F);
                var bounds = master.getBoundingBox().inflate(1.0000001);
                if (ChunkPos.rangeClosed(new ChunkPos(BlockPos.containing(bounds.minX, 0, bounds.minZ)),
                        new ChunkPos(BlockPos.containing(bounds.maxX, 0, bounds.maxZ)))
                        .anyMatch(cell -> chunks.getChunkNow(cell.x, cell.z) == null) || !level.noCollision(master)) continue;
                master.finalizeSpawn(level, level.getCurrentDifficultyAt(top), MobSpawnType.STRUCTURE, null);
                master.setPersistenceRequired();
                level.addFreshEntityWithPassengers(master);
                return;
            }
            return;
        }
    }

    public static void spawnHorse(ServerLevelAccessor level, SpinMasterEntity master, MobSpawnType reason) {
        Horse horse = EntityType.HORSE.create(level.getLevel());
        if (horse == null) return;
        double offset = SpinMasterSpawnRules.sameChunkOffset(master.getX(), SpinConfig.MASTER_HORSE_OFFSET.get());
        horse.moveTo(master.getX() + offset, master.getY(), master.getZ(), master.getYRot(), 0.0F);
        horse.finalizeSpawn(level, level.getCurrentDifficultyAt(master.blockPosition()), reason, null);
        horse.equipSaddle(new ItemStack(Items.SADDLE), SoundSource.NEUTRAL);
        horse.setLeashedTo(master, false);
        horse.setCustomName(Component.translatable("entity.rotp_spin.spin_master.horse"));
        horse.setPersistenceRequired();
        level.addFreshEntityWithPassengers(horse);
    }

    public record Natural() implements BiomeModifier {
        public static final MapCodec<Natural> CODEC = MapCodec.unit(Natural::new);

        @Override
        public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
            if (phase != Phase.ADD || !SpinConfig.MASTER_NATURAL_SPAWN.get()) return;
            if (SpinMasterSpawnRules.categoryListed(SpinBiomes.category(biome), SpinConfig.MASTER_BIOME_CATEGORIES.get())) {
                builder.getMobSpawnSettings().addSpawn(MobCategory.CREATURE,
                        new MobSpawnSettings.SpawnerData(SpinAddon.SPIN_MASTER.get(), SpinConfig.MASTER_SPAWN_WEIGHT.get(), 1, 1));
            }
        }

        @Override
        public MapCodec<? extends BiomeModifier> codec() {
            return CODEC;
        }
    }
}
