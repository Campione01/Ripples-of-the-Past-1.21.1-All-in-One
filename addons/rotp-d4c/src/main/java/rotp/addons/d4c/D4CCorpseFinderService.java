package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.addons.d4c.network.D4CPayloads;
import rotp.addons.d4c.network.DevilPalmMarkerPayload;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.world.FinishedChunks;

/**
 * The donor's Corpse Finder ("Guardian Spirit", {@code com.mrlang.rotp_d4c.al.ab} + {@code al.ae}). 1.16 reached it
 * through a private Ctrl+R binding. The same key now starts unbound and remains independent of the player's Stand.
 *
 * <p>A player holding at least one Saint Corpse part is pointed at a desert location 5000-25000 blocks away for
 * the left arm if they neither hold it nor have already obtained it through the finder. Within 200 blocks of that
 * location the {@code rotp_d4c:devil_palm} structure is placed on the ground and, three seconds later, the part is
 * put into one of its trapped chests (tagged {@code from_finder_system}). Once every part has been obtained through
 * the finder the system closes for that player.</p>
 *
 * <p>Deserts are the biomes in {@code c:is_desert}, so modded deserts count; the target's height comes from the
 * world generator without loading the chunk, and the Palm stands on the real surface once its chunk is loaded. The
 * pending chest fill is part of the player's saved finder data (1.16 lost it with its sleeping thread on a stop), and a
 * target whose part has left its chest, or whose Palm never got its part, is dropped at the next use.</p>
 *
 * <p>Storage follows the donor: the current target lives in the root persistent data (dropped on respawn, as in
 * 1.16), the obtained-parts record in {@link Player#PERSISTED_NBT_TAG}.</p>
 */
public final class D4CCorpseFinderService {
    static final String FINDER_TAG = "CorpseFinder";
    private static final String CURRENT_TARGET = "CurrentTarget";
    private static final String TARGET_X = "TargetPosX";
    private static final String TARGET_Y = "TargetPosY";
    private static final String TARGET_Z = "TargetPosZ";
    // the donor's key: the Palm stands
    private static final String PALM_PLACED = "ChestGenerated";
    private static final String FILL_AT = "FillAtGameTime";
    private static final String FILLED = "ChestFilled";
    private static final String CHEST_X = "ChestPosX";
    private static final String CHEST_Y = "ChestPosY";
    private static final String CHEST_Z = "ChestPosZ";
    private static final String LAST_USE_TIME = "LastUseTime";
    static final String OBTAINED_PARTS = "FinderObtainedParts";
    static final String FROM_FINDER_SYSTEM = "from_finder_system";
    private static final long COOLDOWN_MILLIS = 6000L;
    private static final double STRUCTURE_TRIGGER_DISTANCE = 200.0D;
    private static final double MARKER_BROADCAST_DISTANCE_SQR = 62500.0D;
    private static final int CHEST_FILL_DELAY_TICKS = 60;
    private static final int GUIDE_FRAMES = 60;
    private static final int CHEST_SEARCH_RADIUS = 50;
    // the Palm template is 46 x 26 x 47 from its corner
    static final int PALM_FOOTPRINT = 48;

    private static final List<ScheduledTask> TASKS = new ArrayList<>();

    private D4CCorpseFinderService() {}

    /** Donor order ({@code al.ab.am}) with the left eye followed by the right eye. */
    static List<Item> parts() {
        return List.of(
                D4CAddon.SAINT_CORPSE_HEART.get(),
                D4CAddon.SAINT_CORPSE_RIGHT_ARM.get(),
                D4CAddon.SAINT_CORPSE_LEFT_EYE.get(),
                D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(),
                D4CAddon.SAINT_CORPSE_EARS.get(),
                D4CAddon.SAINT_CORPSE_LEGS.get(),
                D4CAddon.SAINT_CORPSE_THORAX.get(),
                D4CAddon.SAINT_CORPSE_HEAD.get(),
                D4CAddon.SAINT_CORPSE_SPINE.get(),
                D4CAddon.SAINT_CORPSE_LEFT_ARM.get());
    }

    private static String partNameKey(Item item) {
        String path = BuiltInRegistries.ITEM.getKey(item).getPath();
        return "corpse.part." + path.substring("saint_corpse_".length());
    }

    @Nullable
    private static Item partFromNameKey(String key) {
        for (Item item : parts()) {
            if (partNameKey(item).equals(key)) {
                return item;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ request (donor al.ab.aj)

    public static void requestGuidance(ServerPlayer player) {
        if (!player.level().dimension().equals(Level.OVERWORLD)) {
            message(player, Component.translatable(
                    "message.rotp_d4c.corpse_finder.only_overworld"));
            return;
        }
        long remaining = cooldownRemaining(player);
        if (remaining > 0L) {
            message(player, Component.translatable(
                    "message.rotp_d4c.corpse_finder_cooldown",
                    (int) Math.ceil(remaining / 1000.0D)));
            return;
        }
        boolean allObtained = true;
        for (Item item : parts()) {
            if (!D4CCorpseRegistry.springOnly(item) && !hasObtainedThroughFinder(player, item)) {
                allObtained = false;
                break;
            }
        }
        if (allObtained) {
            message(player, Component.translatable(
                    "message.rotp_d4c.corpse_finder.system_closed"));
            return;
        }
        if (has(player, D4CAddon.COMPLETE_SAINT_CORPSE.get())) {
            message(player, Component.translatable(
                    "message.rotp_d4c.corpse_finder.complete_no_need"));
            return;
        }
        if (!hasAnyPart(player)) {
            message(player, Component.translatable(
                    "message.rotp_d4c.corpse_finder.need_part_first"));
            return;
        }
        Item currentTarget = currentTarget(player);
        if (currentTarget != null && !retireUnfilledTarget(player, currentTarget)) {
            if (D4CCorpseRegistry.springOnly(currentTarget) || has(player, currentTarget)) {
                clearTarget(player);
            }
            else if (targetStillHolds(player, currentTarget)) {
                repeatGuidance(player);
                markUsed(player);
                return;
            }
            else {
                clearTarget(player);
                message(player, Component.translatable(
                        "message.rotp_d4c.corpse_finder.target_lost",
                        Component.translatable(partNameKey(currentTarget))));
            }
        }
        Item next = nextPart(player);
        if (next == null && !allHeldOrObtained(player)) {
            D4CCorpseGuidance.Pull pull = D4CCorpseRegistry.enforced(player.server)
                    ? D4CCorpseGuidance.nearestPull(player) : null;
            message(player, pull != null
                    ? Component.translatable("message.rotp_d4c.corpse_finder.all_out",
                            Component.translatable("direction.rotp_d4c." + pull.direction()),
                            Component.literal(String.format("%.0f", pull.distance()))
                                    .append(Component.translatable("unit.rotp_d4c.blocks")))
                    : Component.translatable("message.rotp_d4c.corpse_finder.all_out_unknown"));
            markUsed(player);
            return;
        }
        if (next == null) {
            message(player, Component.translatable(
                    has(player, D4CAddon.COMPLETE_SAINT_CORPSE.get())
                            ? "message.rotp_d4c.corpse_finder.congratulations_complete"
                            : "message.rotp_d4c.corpse_finder.congratulations_all"));
            return;
        }
        chooseTarget(player, next);
        markUsed(player);
    }

    public static boolean hasAnyPart(Player player) {
        for (Item item : parts()) {
            if (has(player, item)) {
                return true;
            }
        }
        return has(player, D4CAddon.COMPLETE_SAINT_CORPSE.get());
    }

    static boolean has(Player player, Item item) {
        return D4CSaintCorpse.hasPart(player, D4CSaintCorpse.id(item));
    }

    @Nullable
    private static Item nextPart(ServerPlayer player) {
        Item arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        if (has(player, arm) || hasObtainedThroughFinder(player, arm)) return null;
        if (!D4CCorpseRegistry.enforced(player.server)) return arm;
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
        return registry.discoverable(player.serverLevel()).contains(arm) || registry.reservedFor(player, arm) ? arm : null;
    }

    // Old chests keep their part and guidance. Only a pending fill can still create a part at a Palm.
    private static boolean retireUnfilledTarget(ServerPlayer player, Item part) {
        if (part == D4CAddon.SAINT_CORPSE_LEFT_ARM.get()) return false;
        CompoundTag finder = player.getPersistentData().getCompound(FINDER_TAG);
        if (finder.getBoolean(PALM_PLACED) && (!finder.contains(FILLED) || finder.getBoolean(FILLED))) return false;
        return resetFinder(player);
    }

    private static boolean allHeldOrObtained(ServerPlayer player) {
        for (Item item : parts()) {
            if (!has(player, item) && !hasObtainedThroughFinder(player, item)) {
                return false;
            }
        }
        return true;
    }

    // A target waits for its Palm or its fill, or its part still lies in the Palm's chest.
    private static boolean targetStillHolds(ServerPlayer player, Item part) {
        CompoundTag finder = player.getPersistentData().getCompound(FINDER_TAG);
        if (!finder.getBoolean(PALM_PLACED) || (finder.contains(FILLED) && !finder.getBoolean(FILLED))) {
            // before the fill the part waits as his reservation, which can lapse
            return !D4CCorpseRegistry.enforced(player.server)
                    || D4CCorpseRegistry.get(player.server).reservedFor(player, part);
        }
        ServerLevel level = player.server.getLevel(Level.OVERWORLD);
        if (level == null) {
            return false;
        }
        if (finder.contains(CHEST_X)) {
            BlockPos chest = new BlockPos(finder.getInt(CHEST_X), finder.getInt(CHEST_Y), finder.getInt(CHEST_Z));
            // an unloaded chest is not loaded to look: the target is kept until its chest can be seen
            return !FinishedChunks.isReady(level, chest)
                    || level.getBlockEntity(chest) instanceof TrappedChestBlockEntity found && holds(found, part);
        }
        // a Palm placed before the fill was saved: look for the part in its loaded chests
        BlockPos center = targetPos(finder);
        if (!FinishedChunks.isReady(level, center)) {
            return true;
        }
        for (TrappedChestBlockEntity chest : trappedChestsAround(level, center)) {
            if (holds(chest, part)) {
                return true;
            }
        }
        return false;
    }

    private static boolean holds(TrappedChestBlockEntity chest, Item part) {
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            if (chest.getItem(slot).is(part)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ target selection

    private static void chooseTarget(ServerPlayer player, Item part) {
        ServerLevel level = player.serverLevel();
        BlockPos origin = player.blockPosition();
        BlockPos target = findDesertLocation(level, origin, level.getRandom());
        if (target == null) {
            message(player, Component.translatable(
                    "message.rotp_d4c.corpse_finder.no_suitable_location"));
            return;
        }
        if (D4CCorpseRegistry.enforced(player.server)
                && !D4CCorpseRegistry.get(player.server).reserve(player, part)) {
            message(player, Component.translatable("message.rotp_d4c.corpse_finder.all_out_unknown"));
            return;
        }
        setTarget(player, part, target);
        sendGuidance(player, target);
    }

    static void setTarget(ServerPlayer player, Item part, BlockPos target) {
        CompoundTag finder = new CompoundTag();
        finder.putString(CURRENT_TARGET, partNameKey(part));
        finder.putInt(TARGET_X, target.getX());
        finder.putInt(TARGET_Y, target.getY());
        finder.putInt(TARGET_Z, target.getZ());
        finder.putBoolean(PALM_PLACED, false);
        player.getPersistentData().put(FINDER_TAG, finder);
    }

    @Nullable
    private static BlockPos findDesertLocation(
            ServerLevel level, BlockPos origin, RandomSource random) {
        // generator samples only: no chunk is loaded or generated for a candidate
        var generator = level.getChunkSource().getGenerator();
        var randomState = level.getChunkSource().randomState();
        var biomes = generator.getBiomeSource();
        for (int attempt = 0; attempt < 50; attempt++) {
            double angle = random.nextDouble() * 2.0D * Math.PI;
            int distance = 5000 + random.nextInt(20001);
            int x = origin.getX() + (int) (Math.cos(angle) * distance);
            int z = origin.getZ() + (int) (Math.sin(angle) * distance);
            // the biome first (cheap), then the generator's surface
            if (!isDesert(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(level.getSeaLevel()),
                    QuartPos.fromBlock(z), randomState.sampler()))) {
                continue;
            }
            int y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, randomState);
            if (isDesert(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z),
                    randomState.sampler()))) {
                return new BlockPos(x, y, z);
            }
        }
        return null;
    }

    // The 1.16 desert set (desert, desert_hills, desert_lakes) collapsed into minecraft:desert in 1.18; the common tag
    // also holds modded and generator deserts.
    static boolean isDesert(Holder<Biome> biome) {
        return biome.is(Tags.Biomes.IS_DESERT);
    }

    private static void repeatGuidance(ServerPlayer player) {
        sendGuidance(player, targetPos(player.getPersistentData().getCompound(FINDER_TAG)));
    }

    private static BlockPos targetPos(CompoundTag finder) {
        return new BlockPos(finder.getInt(TARGET_X), finder.getInt(TARGET_Y), finder.getInt(TARGET_Z));
    }

    private static void sendGuidance(ServerPlayer player, BlockPos target) {
        BlockPos from = player.blockPosition();
        double distance = Math.sqrt(from.distSqr(target));
        message(player, Component.translatable(
                "message.rotp_d4c.corpse_finder.guidance",
                direction(from, target),
                Component.literal(String.format("%.0f", distance))
                        .append(Component.translatable(
                                "unit.rotp_d4c.blocks"))));
        playGuide(player, target);
    }

    static MutableComponent direction(BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        MutableComponent text = Component.empty();
        if (dy > 10.0D) {
            text.append(Component.translatable("direction.rotp_d4c.above"));
        }
        else if (dy < -10.0D) {
            text.append(Component.translatable("direction.rotp_d4c.below"));
        }
        return text.append(Component.translatable(
                "direction.rotp_d4c." + horizontalDirection(dx, dz)));
    }

    public static String horizontalDirection(double dx, double dz) {
        double degrees = Math.atan2(dz, dx) * 180.0D / Math.PI;
        if (degrees < 0.0D) {
            degrees += 360.0D;
        }
        if (degrees >= 337.5D || degrees < 22.5D) {
            return "east";
        }
        if (degrees < 67.5D) {
            return "southeast";
        }
        if (degrees < 112.5D) {
            return "south";
        }
        if (degrees < 157.5D) {
            return "southwest";
        }
        if (degrees < 202.5D) {
            return "west";
        }
        if (degrees < 247.5D) {
            return "northwest";
        }
        if (degrees < 292.5D) {
            return "north";
        }
        return "northeast";
    }

    /** Donor {@code al.ae.aa}: guide sound plus a 3-second flame arrow pointing 6 blocks toward the target. */
    private static void playGuide(ServerPlayer player, BlockPos target) {
        ServerLevel level = player.serverLevel();
        Vec3 origin = player.position();
        level.playSound(null, player.blockPosition(),
                D4CAddon.CORPSE_FINDER_GUIDE.get(),
                SoundSource.PLAYERS, 1.0F, 1.0F);
        Vec3 delta = new Vec3(
                target.getX() - origin.x,
                target.getY() - origin.y,
                target.getZ() - origin.z);
        double length = delta.length();
        if (length <= 0.0D) {
            return;
        }
        Vec3 direction = delta.scale(1.0D / length);
        long now = level.getServer().getTickCount();
        for (int frame = 0; frame < GUIDE_FRAMES; frame++) {
            schedule(level.getServer(), now + frame,
                    () -> guideFrame(level, origin, direction));
        }
    }

    private static void guideFrame(ServerLevel level, Vec3 origin, Vec3 dir) {
        for (int i = 0; i <= 12; i++) {
            double t = i / 12.0D;
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    origin.x + dir.x * 6.0D * t,
                    origin.y + 1.0D + dir.y * 6.0D * t,
                    origin.z + dir.z * 6.0D * t,
                    2, 0.1D, 0.1D, 0.1D, 0.02D);
        }
        double tipX = origin.x + dir.x * 6.0D;
        double tipY = origin.y + 1.0D + dir.y * 6.0D;
        double tipZ = origin.z + dir.z * 6.0D;
        for (int i = 0; i < 8; i++) {
            double angle = i / 8.0D * 2.0D * Math.PI;
            level.sendParticles(ParticleTypes.FLAME,
                    tipX + Math.cos(angle) * 0.3D,
                    tipY,
                    tipZ + Math.sin(angle) * 0.3D,
                    1, 0.05D, 0.05D, 0.05D, 0.01D);
        }
        level.sendParticles(ParticleTypes.FLAME, tipX, tipY, tipZ,
                3, 0.1D, 0.1D, 0.1D, 0.02D);
    }

    // ------------------------------------------------------------------ proximity check (donor al.ab.am, every 20 ticks)

    public static void tickPlayer(ServerPlayer player) {
        if (player.tickCount % 20 == 0) {
            checkTarget(player);
        }
    }

    static void checkTarget(ServerPlayer player) {
        if (!player.level().dimension().equals(Level.OVERWORLD)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (!data.contains(FINDER_TAG, Tag.TAG_COMPOUND)) {
            return;
        }
        CompoundTag finder = data.getCompound(FINDER_TAG);
        if (!finder.contains(CURRENT_TARGET)) {
            return;
        }
        String partKey = finder.getString(CURRENT_TARGET);
        Item part = partFromNameKey(partKey);
        if (part != null && retireUnfilledTarget(player, part)) return;
        if (part == null || D4CCorpseRegistry.springOnly(part)) {
            clearTarget(player);
            return;
        }
        BlockPos target = targetPos(finder);
        if (Math.sqrt(player.blockPosition().distSqr(target)) > STRUCTURE_TRIGGER_DISTANCE) {
            return;
        }
        ServerLevel level = player.serverLevel();
        // the Palm is built and filled only where the world is already loaded: nothing is loaded or generated for it
        if (!footprintLoaded(level, target)) {
            return;
        }
        if (!finder.getBoolean(PALM_PLACED)) {
            BlockPos placed = placeDevilPalm(level, target);
            if (placed == null) {
                return;
            }
            finder.putInt(TARGET_Y, placed.getY());
            D4CCorpseRegistry.get(player.server).recordFinderPalm(level, placed);
            finder.putBoolean(PALM_PLACED, true);
            finder.putBoolean(FILLED, false);
            finder.putLong(FILL_AT, level.getGameTime() + CHEST_FILL_DELAY_TICKS);
            data.put(FINDER_TAG, finder);
            message(player, Component.translatable(
                    "message.rotp_d4c.corpse_finder.structure_appeared",
                    Component.translatable(partKey)));
            return;
        }
        if (finder.contains(FILLED) && !finder.getBoolean(FILLED)
                && level.getGameTime() >= finder.getLong(FILL_AT)) {
            ItemStack stack = D4CCorpseRegistry.enforced(player.server)
                    ? D4CCorpseRegistry.get(player.server).issueReserved(player, part, level, target)
                    : new ItemStack(part);
            BlockPos chest = stack.isEmpty() ? null : fillTrappedChest(level, target, stack);
            finder.putBoolean(FILLED, true);
            if (chest != null) {
                finder.putInt(CHEST_X, chest.getX());
                finder.putInt(CHEST_Y, chest.getY());
                finder.putInt(CHEST_Z, chest.getZ());
            }
            data.put(FINDER_TAG, finder);
        }
    }

    static boolean footprintLoaded(ServerLevel level, BlockPos corner) {
        for (int chunkX = (corner.getX() - 1) >> 4; chunkX <= (corner.getX() + PALM_FOOTPRINT) >> 4; chunkX++) {
            for (int chunkZ = (corner.getZ() - 1) >> 4; chunkZ <= (corner.getZ() + PALM_FOOTPRINT) >> 4; chunkZ++) {
                if (level.getChunkSource().getChunkNow(chunkX, chunkZ) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    // The Palm stands on the ground the chunk really has; null if the template is missing.
    @Nullable
    private static BlockPos placeDevilPalm(ServerLevel level, BlockPos requested) {
        Optional<StructureTemplate> template = level.getStructureManager()
                .get(D4CAddon.id("devil_palm"));
        if (template.isEmpty()) {
            return null;
        }
        int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, requested.getX(), requested.getZ());
        int top = level.getMaxBuildHeight() - template.get().getSize().getY() - 1;
        BlockPos pos = new BlockPos(
                requested.getX(),
                Math.max(level.getMinBuildHeight() + 1, Math.min(top, surface)),
                requested.getZ());
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(Rotation.NONE)
                .setMirror(Mirror.NONE)
                .setIgnoreEntities(false)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
        BlockPos origin = template.get().getZeroPositionWithTransform(
                pos, Mirror.NONE, Rotation.NONE);
        template.get().placeInWorld(
                level, origin, origin, settings, level.getRandom(), 2);
        broadcastMarker(level, pos);
        return pos;
    }

    static ItemStack finderStack(ItemStack part) {
        ItemStack stack = part.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, stack,
                tag -> tag.putBoolean(FROM_FINDER_SYSTEM, true));
        return stack;
    }

    static boolean isFinderStack(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getBoolean(FROM_FINDER_SYSTEM);
    }

    static boolean consumeFinderMark(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return false;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.getBoolean(FROM_FINDER_SYSTEM)) {
            return false;
        }
        tag.remove(FROM_FINDER_SYSTEM);
        if (tag.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
        }
        else {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        return true;
    }

    /** Donor {@code al.ab.aa(ServerWorld, BlockPos, Item)}: first trapped chest in x → y → z scan order. */
    @Nullable
    private static BlockPos fillTrappedChest(ServerLevel level, BlockPos center, ItemStack part) {
        ItemStack stack = finderStack(part);
        for (TrappedChestBlockEntity chest : trappedChestsAround(level, center)) {
            if (chest.getItem(13).isEmpty()) {
                chest.setItem(13, stack.copy());
                chest.setChanged();
                broadcastMarker(level, center);
                return chest.getBlockPos();
            }
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                if (chest.getItem(slot).isEmpty()) {
                    chest.setItem(slot, stack.copy());
                    chest.setChanged();
                    broadcastMarker(level, center);
                    return chest.getBlockPos();
                }
            }
        }
        level.setBlock(center, Blocks.TRAPPED_CHEST.defaultBlockState(), 3);
        if (level.getBlockEntity(center) instanceof TrappedChestBlockEntity chest) {
            chest.setItem(13, stack.copy());
            chest.setChanged();
            broadcastMarker(level, center);
            return center;
        }
        return null;
    }

    private static List<TrappedChestBlockEntity> trappedChestsAround(ServerLevel level, BlockPos center) {
        List<TrappedChestBlockEntity> chests = new ArrayList<>();
        int minX = center.getX() - CHEST_SEARCH_RADIUS;
        int maxX = center.getX() + CHEST_SEARCH_RADIUS;
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - 25);
        int maxY = Math.min(level.getMaxBuildHeight(), center.getY() + 50);
        int minZ = center.getZ() - CHEST_SEARCH_RADIUS;
        int maxZ = center.getZ() + CHEST_SEARCH_RADIUS;
        for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }
                for (Map.Entry<BlockPos, BlockEntity> entry
                        : chunk.getBlockEntities().entrySet()) {
                    BlockPos pos = entry.getKey();
                    if (entry.getValue() instanceof TrappedChestBlockEntity chest
                            && pos.getX() >= minX && pos.getX() <= maxX
                            && pos.getY() >= minY && pos.getY() <= maxY
                            && pos.getZ() >= minZ && pos.getZ() <= maxZ) {
                        chests.add(chest);
                    }
                }
            }
        }
        chests.sort(Comparator
                .comparingInt((TrappedChestBlockEntity chest) -> chest.getBlockPos().getX())
                .thenComparingInt(chest -> chest.getBlockPos().getY())
                .thenComparingInt(chest -> chest.getBlockPos().getZ()));
        return chests;
    }

    private static void broadcastMarker(ServerLevel level, BlockPos pos) {
        DevilPalmMarkerPayload payload = new DevilPalmMarkerPayload(pos);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos.getX(), pos.getY(), pos.getZ())
                    < MARKER_BROADCAST_DISTANCE_SQR
                    && D4CPayloads.canReceive(player, DevilPalmMarkerPayload.TYPE)) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    // ------------------------------------------------------------------ state

    @Nullable
    static Item currentTarget(ServerPlayer player) {
        CompoundTag finder = player.getPersistentData().getCompound(FINDER_TAG);
        return finder.contains(CURRENT_TARGET)
                ? partFromNameKey(finder.getString(CURRENT_TARGET))
                : null;
    }

    @Nullable
    static BlockPos filledChest(ServerPlayer player) {
        CompoundTag finder = player.getPersistentData().getCompound(FINDER_TAG);
        return finder.contains(CHEST_X)
                ? new BlockPos(finder.getInt(CHEST_X), finder.getInt(CHEST_Y), finder.getInt(CHEST_Z))
                : null;
    }

    @Nullable
    static BlockPos targetPos(ServerPlayer player) {
        CompoundTag finder = player.getPersistentData().getCompound(FINDER_TAG);
        return finder.contains(TARGET_X) && finder.contains(TARGET_Y) && finder.contains(TARGET_Z)
                ? targetPos(finder) : null;
    }

    /** Drops the player's finder target and cooldown, as the donor's {@code corpseadmin reset}; false if none. */
    static boolean resetFinder(ServerPlayer player) {
        D4CCorpseRegistry.get(player.server).dropReservations(player.getUUID());
        if (!player.getPersistentData().contains(FINDER_TAG)) {
            return false;
        }
        clearTarget(player);
        return true;
    }

    static boolean palmPlaced(ServerPlayer player) {
        return player.getPersistentData().getCompound(FINDER_TAG).getBoolean(PALM_PLACED);
    }

    private static void clearTarget(ServerPlayer player) {
        player.getPersistentData().remove(FINDER_TAG);
    }

    private static long cooldownRemaining(ServerPlayer player) {
        CompoundTag finder = player.getPersistentData().getCompound(FINDER_TAG);
        if (!finder.contains(LAST_USE_TIME)) {
            return 0L;
        }
        long elapsed = System.currentTimeMillis() - finder.getLong(LAST_USE_TIME);
        return elapsed >= COOLDOWN_MILLIS ? 0L : COOLDOWN_MILLIS - elapsed;
    }

    static void clearCooldown(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (data.contains(FINDER_TAG, Tag.TAG_COMPOUND)) {
            data.getCompound(FINDER_TAG).remove(LAST_USE_TIME);
        }
    }

    private static void markUsed(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        CompoundTag finder = data.getCompound(FINDER_TAG);
        finder.putLong(LAST_USE_TIME, System.currentTimeMillis());
        data.put(FINDER_TAG, finder);
    }

    static boolean hasObtainedThroughFinder(Player player, Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        ListTag list = persisted(player).getList(OBTAINED_PARTS, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            if (list.getString(i).equals(id)) {
                return true;
            }
        }
        return false;
    }

    static void recordObtainedThroughFinder(Player player, String itemId) {
        CompoundTag persisted = persisted(player);
        ListTag list = persisted.getList(OBTAINED_PARTS, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            if (list.getString(i).equals(itemId)) {
                return;
            }
        }
        list.add(StringTag.valueOf(itemId));
        persisted.put(OBTAINED_PARTS, list);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    private static CompoundTag persisted(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static void message(ServerPlayer player, Component text) {
        player.sendSystemMessage(text);
    }

    // ------------------------------------------------------------------ server-tick scheduling

    private static void schedule(MinecraftServer server, long runAtTick, Runnable task) {
        synchronized (TASKS) {
            TASKS.add(new ScheduledTask(server, runAtTick, task));
        }
    }

    public static void tickServer(MinecraftServer server) {
        List<Runnable> due = new ArrayList<>();
        synchronized (TASKS) {
            Iterator<ScheduledTask> iterator = TASKS.iterator();
            while (iterator.hasNext()) {
                ScheduledTask task = iterator.next();
                if (task.server() != server) {
                    continue;
                }
                if (server.getTickCount() >= task.runAtTick()) {
                    due.add(task.task());
                    iterator.remove();
                }
            }
        }
        due.forEach(Runnable::run);
    }

    public static void clearRuntimeState() {
        synchronized (TASKS) {
            TASKS.clear();
        }
    }

    private record ScheduledTask(MinecraftServer server, long runAtTick, Runnable task) {}
}
