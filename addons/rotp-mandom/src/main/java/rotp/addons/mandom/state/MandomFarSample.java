package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.slf4j.Logger;
import rotp.addons.mandom.mixin.ItemDropAccess;
import rotp.addons.mandom.mixin.MobDropAccess;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.util.mod.LogOnce;

/** Detached copies let us detect in-place counts and component changes of an entity that is not saved in every tick. */
final class MandomFarSample {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final EquipmentSlot[] EQUIPMENT = EquipmentSlot.values();
    private final EntityType<?> type;
    private final List<ItemStack> stacks;
    private final int backpackSize;
    /** What clients are told of one that keeps still: the picture in a frame, the pose of an armour stand. Else null. */
    @Nullable private final List<SynchedEntityData.DataValue<?>> shown;
    /** What another mod's thing that keeps still lets others take out of it; empty for the game's own. */
    private final List<ItemStack> offered;
    /** NaN where the saved data says it, which {@link #body} keeps up to date. */
    private final float health;
    private final float absorption;

    /**
     * @param still whether it is one that keeps still
     * @param whole whether its saved data says all of it: else a change of its health needs a new record
     */
    MandomFarSample(Entity entity, boolean still, boolean whole) {
        type = entity.getType();
        Container pack = backpack(entity);
        backpackSize = pack == null ? -1 : pack.getContainerSize();
        Slots slots = new Slots(null);
        slots.visit(entity, pack);
        stacks = List.copyOf(slots.stacks);
        shown = still ? shown(entity) : null;
        offered = still ? offered(entity) : List.of();
        boolean apart = !whole && entity instanceof LivingEntity;
        health = apart ? ((LivingEntity) entity).getHealth() : Float.NaN;
        absorption = apart ? ((LivingEntity) entity).getAbsorptionAmount() : Float.NaN;
    }

    boolean matches(Entity entity, CompoundTag tag) {
        if (entity.getType() != type) return false;
        if (shown != null && !(sameValues(shown, shown(entity)) && sameStacks(offered, offered(entity)))) return false;
        if (!Float.isNaN(health) && entity instanceof LivingEntity living
                && (living.getHealth() != health || living.getAbsorptionAmount() != absorption)) return false;
        if (entity instanceof Mob mob) {
            MobDropAccess access = (MobDropAccess) mob;
            if (!sameChances(tag, "HandDropChances", access.rotpMandom$handDropChances())
                    || !sameChances(tag, "ArmorDropChances", access.rotpMandom$armorDropChances())
                    || (!mob.getBodyArmorItem().isEmpty()
                        && tag.getFloat("body_armor_drop_chance") != access.rotpMandom$bodyArmorDropChance())) {
                return false;
            }
            if (mob instanceof AbstractChestedHorse horse && horse.hasChest() != tag.getBoolean("ChestedHorse")) {
                return false;
            }
        }
        if (entity instanceof ServerPlayer player) {
            boolean open = player.containerMenu != player.inventoryMenu;
            if (open != tag.contains("MandomMenu")
                    || open && player.containerMenu.containerId != tag.getInt("MandomMenu")) return false;
        }
        if (entity instanceof ContainerEntity vehicle
                && !sameLoot(tag, vehicle.getLootTable(), vehicle.getLootTableSeed())) return false;
        if (entity instanceof RandomizableContainer container
                && !sameLoot(tag, container.getLootTable(), container.getLootTableSeed())) return false;
        Container pack = backpack(entity);
        return backpackSize == (pack == null ? -1 : pack.getContainerSize()) && new Slots(stacks).visit(entity, pack);
    }

    private static List<SynchedEntityData.DataValue<?>> shown(Entity entity) {
        List<SynchedEntityData.DataValue<?>> values = entity.getEntityData().getNonDefaultValues();
        return values == null ? List.of() : values;
    }

    private static boolean sameValues(List<SynchedEntityData.DataValue<?>> then, List<SynchedEntityData.DataValue<?>> now) {
        if (then.size() != now.size()) return false;
        for (int i = 0; i < then.size(); i++) {
            Object before = then.get(i).value();
            Object after = now.get(i).value();
            if (then.get(i).id() != now.get(i).id() || !(before instanceof ItemStack stack && after instanceof ItemStack other
                    ? ItemStack.matches(stack, other) : before.equals(after))) return false;
        }
        return true;
    }

    private static List<ItemStack> offered(Entity entity) {
        if (isOfTheGame(entity)) return List.of();
        try {
            IItemHandler handler = entity.getCapability(Capabilities.ItemHandler.ENTITY);
            if (handler == null) return List.of();
            List<ItemStack> stacks = new ArrayList<>(handler.getSlots());
            for (int slot = 0; slot < handler.getSlots(); slot++) stacks.add(handler.getStackInSlot(slot).copy());
            return stacks;
        }
        catch (RuntimeException failure) {
            LogOnce.warn(LOGGER, entity.getType(), "{} does not show what it holds; Mandom notices a change of it later",
                    EntityType.getKey(entity.getType()), failure);
            return List.of();
        }
    }

    static boolean isOfTheGame(Entity entity) {
        return EntityType.getKey(entity.getType()).getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
    }

    private static boolean sameStacks(List<ItemStack> then, List<ItemStack> now) {
        if (then.size() != now.size()) return false;
        for (int i = 0; i < then.size(); i++) {
            if (!ItemStack.matches(then.get(i), now.get(i))) return false;
        }
        return true;
    }

    private static boolean sameChances(CompoundTag tag, String key, float[] chances) {
        ListTag saved = tag.getList(key, Tag.TAG_FLOAT);
        if (saved.size() != chances.length) return false;
        for (int i = 0; i < chances.length; i++) {
            if (saved.getFloat(i) != chances[i]) return false;
        }
        return true;
    }

    private static boolean sameLoot(CompoundTag tag, ResourceKey<LootTable> table, long seed) {
        return table == null ? !tag.contains("LootTable")
                : table.location().toString().equals(tag.getString("LootTable")) && seed == tag.getLong("LootTableSeed");
    }

    private static Container backpack(Entity entity) {
        // CreatureBackpacks.items would create or resize the inventory during observation.
        var pack = entity.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_BACKPACK);
        return pack == null ? null : pack.items();
    }

    private static final class Slots {
        private final List<ItemStack> stacks;
        private final boolean collecting;
        private int index;

        private Slots(List<ItemStack> previous) {
            collecting = previous == null;
            stacks = collecting ? new ArrayList<>(EQUIPMENT.length) : previous;
        }

        private boolean item(ItemStack stack) {
            if (collecting) return stacks.add(stack.copy());
            return index < stacks.size() && ItemStack.matches(stacks.get(index++), stack);
        }

        private boolean inventory(Container container) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                if (!item(container.getItem(i))) return false;
            }
            return true;
        }

        private boolean visit(Entity entity, Container pack) {
            if (entity instanceof LivingEntity living && !(living instanceof Player)) {
                for (EquipmentSlot slot : EQUIPMENT) {
                    if (!item(living.getItemBySlot(slot))) return false;
                }
            }
            if (pack != null && !inventory(pack)) return false;
            if (entity instanceof AbstractHorse horse && !inventory(horse.getInventory())) return false;
            if (entity instanceof InventoryCarrier carrier && !inventory(carrier.getInventory())) return false;
            if (entity instanceof Player player
                    && (!inventory(player.getInventory()) || !inventory(player.getEnderChestInventory()))) return false;
            if (entity instanceof ServerPlayer player && !menu(player)) return false;
            if (entity instanceof ContainerEntity vehicle) {
                // Container.getItem can roll the vehicle's loot table.
                for (ItemStack stack : vehicle.getItemStacks()) {
                    if (!item(stack)) return false;
                }
            }
            else if (entity instanceof Container container
                    && !(container instanceof RandomizableContainer loot && loot.getLootTable() != null)
                    && !inventory(container)) return false;
            if (entity instanceof ItemEntity drop && !item(drop.getItem())) return false;
            if (entity instanceof AbstractArrow arrow && !item(arrow.getPickupItemStackOrigin())) return false;
            if (entity instanceof ItemSupplier supplier && !item(supplier.getItem())) return false;
            return collecting || index == stacks.size();
        }

        private boolean menu(ServerPlayer player) {
            for (int i = 1; i <= 4; i++) {
                if (!item(i < player.inventoryMenu.slots.size()
                        ? player.inventoryMenu.getSlot(i).getItem() : ItemStack.EMPTY)) return false;
            }
            var menu = player.containerMenu;
            if (!item(menu.getCarried())) return false;
            if (menu != player.inventoryMenu) {
                for (Slot slot : menu.slots) {
                    if (!item(MandomMenu.temporary(menu, slot) ? slot.getItem() : ItemStack.EMPTY)) return false;
                }
            }
            return true;
        }
    }

    static CompoundTag body(Entity entity, CompoundTag previous) {
        Body body = new Body(previous);
        // Vanilla saves a passenger's X/Z at its vehicle, and keeps the passenger's own Y.
        Entity at = entity.getVehicle() == null ? entity : entity.getVehicle();
        body.vector("Pos", at.getX(), entity.getY(), at.getZ());
        Vec3 motion = entity.getDeltaMovement();
        body.vector("Motion", motion.x, motion.y, motion.z);
        ListTag angles = previous.getList("Rotation", Tag.TAG_FLOAT);
        if (angles.getFloat(0) != entity.getYRot() || angles.getFloat(1) != entity.getXRot()) {
            ListTag rotation = new ListTag();
            rotation.add(FloatTag.valueOf(entity.getYRot()));
            rotation.add(FloatTag.valueOf(entity.getXRot()));
            body.write().put("Rotation", rotation);
        }
        body.decimal("FallDistance", entity.fallDistance);
        body.small("Fire", entity.getRemainingFireTicks());
        body.small("Air", entity.getAirSupply());
        if (previous.getBoolean("OnGround") != entity.onGround()) {
            body.write().putBoolean("OnGround", entity.onGround());
        }
        if (previous.getBoolean("NoGravity") != entity.isNoGravity()) {
            if (entity.isNoGravity()) body.write().putBoolean("NoGravity", true);
            else body.write().remove("NoGravity");
        }
        if (!entity.getTags().isEmpty()) {
            ListTag tags = new ListTag();
            for (String value : entity.getTags()) tags.add(StringTag.valueOf(value));
            if (!tags.equals(previous.get("Tags"))) body.write().put("Tags", tags);
        }
        else if (previous.contains("Tags")) body.write().remove("Tags");
        if (entity instanceof LivingEntity living) {
            body.decimal("Health", living.getHealth());
            body.decimal("AbsorptionAmount", living.getAbsorptionAmount());
            body.small("HurtTime", living.hurtTime);
            body.small("DeathTime", living.deathTime);
            if (previous.getInt("HurtByTimestamp") != living.getLastHurtByMobTimestamp()) {
                body.write().putInt("HurtByTimestamp", living.getLastHurtByMobTimestamp());
            }
        }
        if (entity instanceof Player player) {
            CompoundTag tag = body.write();
            tag.putInt("SelectedItemSlot", player.getInventory().selected);
            tag.putFloat("XpP", player.experienceProgress);
            tag.putInt("XpLevel", player.experienceLevel);
            tag.putInt("XpTotal", player.totalExperience);
            tag.putInt("XpSeed", player.getEnchantmentSeed());
            tag.putInt("MandomXpDelay", player.takeXpDelay);
            player.getFoodData().addAdditionalSaveData(tag);
        }
        if (entity instanceof ExperienceOrb orb) {
            // Only the four primitives Health, Age, Value and Count.
            orb.addAdditionalSaveData(body.write());
        }
        if (entity instanceof ItemEntity drop) {
            ItemDropAccess access = (ItemDropAccess) drop;
            body.small("Health", access.rotpMandom$health());
            body.small("Age", drop.getAge());
            body.small("PickupDelay", access.rotpMandom$pickupDelay());
            body.owner("Owner", drop.getTarget());
            body.owner("Thrower", access.rotpMandom$thrower());
            if (previous.getInt("Lifespan") != drop.lifespan) body.write().putInt("Lifespan", drop.lifespan);
        }
        return body.current;
    }

    private static final class Body {
        private final CompoundTag previous;
        private CompoundTag current;

        private Body(CompoundTag previous) {
            this.previous = previous;
            current = previous;
        }

        // Replace fields only. All unchanged descendants remain read-only and shared.
        private CompoundTag write() {
            if (current == previous) {
                current = new CompoundTag();
                for (String key : previous.getAllKeys()) current.put(key, previous.get(key));
            }
            return current;
        }

        private void vector(String key, double x, double y, double z) {
            ListTag saved = previous.getList(key, Tag.TAG_DOUBLE);
            if (saved.getDouble(0) == x && saved.getDouble(1) == y && saved.getDouble(2) == z) return;
            ListTag vector = new ListTag();
            vector.add(DoubleTag.valueOf(x));
            vector.add(DoubleTag.valueOf(y));
            vector.add(DoubleTag.valueOf(z));
            write().put(key, vector);
        }

        private void small(String key, int value) {
            if (previous.getShort(key) != (short) value) write().putShort(key, (short) value);
        }

        private void decimal(String key, float value) {
            if (previous.getFloat(key) != value) write().putFloat(key, value);
        }

        private void owner(String key, UUID id) {
            if (id == null) {
                if (previous.contains(key)) write().remove(key);
            }
            else if (!previous.hasUUID(key) || !id.equals(previous.getUUID(key))) write().putUUID(key, id);
        }
    }
}
