package rotp.addons.wired;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One server-side search, shared by target selection and validation of a live exit. */
final class WiredBait {
    private static final int RANGE = 96;
    // A data pack reload replaces the loot tables. Keep no registry or level alive across reloads.
    private static final Map<LootTable, Set<Item>> DROPS = new WeakHashMap<>();

    private final ServerLevel level;
    private final LivingEntity user;
    private final BlockPos pot;
    private final AABB bounds;
    private final Item item;
    private final EntityType<?> eggType;
    private final boolean items;
    private final boolean holders;
    private final boolean inventories;
    private final boolean mobDrops;
    private final boolean containers;
    private final boolean enderChests;

    private WiredBait(ServerLevel level, LivingEntity user, BlockPos pot, ItemStack bait) {
        this.level = level;
        this.user = user;
        this.pot = pot;
        bounds = new AABB(pot).inflate(RANGE);
        item = bait.getItem();
        eggType = item instanceof SpawnEggItem egg && WiredData.unlocked(user, "wired_bait_eggs")
                ? egg.getType(bait) : null;
        items = eggType == null && WiredData.unlocked(user, "wired_bait_items");
        holders = eggType == null && WiredData.unlocked(user, "wired_bait_holders");
        inventories = holders && WiredData.unlocked(user, "wired_bait_inventories");
        // Mob drops follow loose bait in the skill tree, so they are learned without holders.
        mobDrops = eggType == null && WiredData.unlocked(user, "wired_bait_mob_drops");
        containers = eggType == null && WiredData.unlocked(user, "wired_bait_containers");
        enderChests = eggType == null && WiredData.unlocked(user, "wired_bait_ender_chests")
                && user instanceof Player player && player.getEnderChestInventory().hasAnyMatching(this::isBait);
    }

    static List<Spot> find(ServerLevel level, LivingEntity user, BlockPos pot, ItemStack bait) {
        if (bait.isEmpty() || user.level() != level) return List.of();
        return new WiredBait(level, user, pot, bait).collect();
    }

    private List<Spot> collect() {
        List<Spot> spots = new ArrayList<>();
        for (Entity entity : level.getEntities(user, bounds, this::matchesEntity)) {
            spots.add(new Spot(entity, null));
        }
        if (containers || enderChests) {
            ChunkPos.rangeClosed(new ChunkPos(pot), RANGE / 16).forEach(pos -> {
                LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (chunk == null) return;
                for (BlockEntity block : chunk.getBlockEntities().values()) {
                    if (matchesBlock(block)) spots.add(new Spot(null, block.getBlockPos()));
                }
            });
        }
        spots.removeIf(spot -> !spot.ticking(level));
        Vec3 origin = Vec3.atCenterOf(pot);
        spots.sort(Comparator.comparingDouble((Spot spot) -> spot.position().distanceToSqr(origin))
                .thenComparingLong(spot -> spot.entity() == null ? spot.block().asLong() : spot.entity().getId()));
        return spots;
    }

    /** Whether an item or a shot let out at this exit lands in open air. */
    static boolean room(ServerLevel level, Vec3 exit) {
        return level.noCollision(new AABB(exit.x - 0.25, exit.y, exit.z - 0.25, exit.x + 0.25, exit.y + 0.5, exit.z + 0.25));
    }

    private boolean isBait(ItemStack stack) {
        return !stack.isEmpty() && stack.is(item);
    }

    private boolean matchesEntity(Entity entity) {
        if (entity == user || !entity.isAlive() || entity.isSpectator()) return false;
        if (eggType != null) return entity instanceof LivingEntity && entity.getType() == eggType;
        if (entity instanceof ItemEntity drop) {
            return items && !pot.equals(drop.blockPosition()) && isBait(drop.getItem());
        }
        if (entity instanceof ItemFrame frame) return holders && isBait(frame.getItem());
        if (entity instanceof LivingEntity living) {
            return holders && carries(living) || mobDrops && drops(living);
        }
        return containers && entity instanceof ContainerEntity vehicle
                && vehicle.hasAnyMatching(this::isBait);
    }

    private boolean carries(LivingEntity living) {
        for (ItemStack stack : living.getAllSlots()) {
            if (isBait(stack)) return true;
        }
        if (!inventories) return false;
        if (living instanceof Player player) return player.getInventory().hasAnyMatching(this::isBait);
        return living instanceof InventoryCarrier carrier && carrier.getInventory().hasAnyMatching(this::isBait);
    }

    private boolean drops(LivingEntity living) {
        LootTable table = level.getServer().reloadableRegistries().getLootTable(living.getLootTable());
        return DROPS.computeIfAbsent(table, this::outputs).contains(item);
    }

    // Walk only the entry tree. An item in a condition or a function is not a drop.
    private Set<Item> outputs(LootTable root) {
        Set<Item> items = new HashSet<>();
        Set<LootTable> visited = new HashSet<>();
        collectTable(root, items, visited);
        return Set.copyOf(items);
    }

    private void collectTable(LootTable table, Set<Item> items, Set<LootTable> visited) {
        if (!visited.add(table)) return;
        LootTable.DIRECT_CODEC.encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE), table)
                .result().ifPresent(json -> collectPools(json.getAsJsonObject(), items, visited));
    }

    private void collectPools(JsonObject table, Set<Item> items, Set<LootTable> visited) {
        if (!table.has("pools")) return;
        for (JsonElement pool : table.getAsJsonArray("pools")) {
            collectEntries(pool.getAsJsonObject().getAsJsonArray("entries"), items, visited);
        }
    }

    private void collectEntries(JsonArray entries, Set<Item> items, Set<LootTable> visited) {
        if (entries == null) return;
        for (JsonElement element : entries) {
            JsonObject entry = element.getAsJsonObject();
            switch (entry.get("type").getAsString()) {
                case "minecraft:item" -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(entry.get("name").getAsString()))
                        .ifPresent(items::add);
                case "minecraft:tag" -> {
                    var tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(entry.get("name").getAsString()));
                    BuiltInRegistries.ITEM.getTagOrEmpty(tag).forEach(holder -> items.add(holder.value()));
                }
                case "minecraft:loot_table" -> {
                    JsonElement nested = entry.get("value");
                    if (nested.isJsonObject()) {
                        collectPools(nested.getAsJsonObject(), items, visited);
                    } else {
                        var key = ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(nested.getAsString()));
                        collectTable(level.getServer().reloadableRegistries().getLootTable(key), items, visited);
                    }
                }
                case "minecraft:alternatives", "minecraft:sequence", "minecraft:group" ->
                        collectEntries(entry.getAsJsonArray("children"), items, visited);
            }
        }
    }

    private boolean matchesBlock(BlockEntity block) {
        if (block.isRemoved() || !bounds.contains(Vec3.atCenterOf(block.getBlockPos()))) return false;
        boolean bait = block instanceof EnderChestBlockEntity ? enderChests
                // The donor searches the actual slots, including vanilla containers with deferred loot.
                : containers && block instanceof Container container && container.hasAnyMatching(this::isBait);
        // The exit sits over the container. A container under a solid block has nowhere to let anything out.
        return bait && room(level, new Spot(null, block.getBlockPos()).position());
    }

    /** Identity is independent of position, so moving bait survives a resort when cycling targets. */
    record Spot(Entity entity, BlockPos block) {
        Spot {
            if ((entity == null) == (block == null)) throw new IllegalArgumentException("Expected one bait target");
            if (block != null) block = block.immutable();
        }

        UUID entityId() {
            return entity == null ? null : entity.getUUID();
        }

        boolean matches(ServerLevel level, LivingEntity user, BlockPos pot, ItemStack bait) {
            if (bait.isEmpty() || user.level() != level || !ticking(level)) return false;
            WiredBait search = new WiredBait(level, user, pot, bait);
            if (entity != null) {
                return level.getEntity(entity.getUUID()) == entity && search.bounds.intersects(entity.getBoundingBox())
                        && search.matchesEntity(entity);
            }
            ChunkPos pos = new ChunkPos(block);
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            BlockEntity target = chunk == null ? null : chunk.getBlockEntities().get(block);
            return target != null && search.matchesBlock(target);
        }

        // A loaded chunk that does not tick entities would leave a barb, a sent item or a shot hanging at the exit.
        boolean ticking(ServerLevel level) {
            return level.isPositionEntityTicking(BlockPos.containing(position()));
        }

        Vec3 position() {
            if (entity == null) return Vec3.atBottomCenterOf(block).add(0, 1.6, 0);
            if (entity instanceof LivingEntity) return entity.position().add(0, entity.getBbHeight() + 0.6, 0);
            if (entity instanceof ItemFrame frame) {
                return frame.position().add(Vec3.atLowerCornerOf(frame.getDirection().getNormal()).scale(0.3));
            }
            return entity.position().add(0, 0.2, 0);
        }

        Vec3 hookPosition() {
            if (entity == null) return Vec3.atCenterOf(block);
            if (entity instanceof ItemFrame) return entity.position();
            return entity.position().add(0, entity.getBbHeight() * 0.55, 0);
        }
    }
}
