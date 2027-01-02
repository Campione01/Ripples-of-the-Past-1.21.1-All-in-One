package rotp.addons.bastet;

import rotp.core.api.interplay.Elements;
import net.minecraft.world.damagesource.DamageTypes;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import rotp.addons.bastet.block.BastetOutletBlock;
import rotp.addons.bastet.block.BastetOutletBlockEntity;
import rotp.addons.bastet.magnet.HeldItems;
import rotp.addons.bastet.magnet.MagnetForceHandler;
import rotp.addons.bastet.magnet.MagnetizedData;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandDamageContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = BastetAddon.MOD_ID)
public final class BastetEvents {
    /** 1.16 BastetOutletTriggerHandler: touching an outlet hurts for 5 (magic) once per outlet and magnetizes. */
    public static final float OUTLET_DAMAGE = 5.0F;
    public static final double OUTLET_TRIGGER_RADIUS = 1.0D;
    private static final String OUTLET_HURT_PREFIX = "BastetOutletHurt_";
    /** Marks the armor the magnetism cursed, so that only that armor gets its Curse of Binding back off. */
    public static final String ARMOR_LOCK_TAG = "BastetMagnetLock";
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    public static final int ITEM_RECOVERY_INTERVAL_TICKS = 20;
    public static final int RELEASED_ITEM_LIFESPAN = 6000;
    public static final int RELEASED_ITEM_PICKUP_DELAY = 10;

    private BastetEvents() {}

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        MagnetizedData.clearAll();
        MagnetForceHandler.clearCaches();
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity living
                && living.getRemovalReason() != null && living.getRemovalReason().shouldDestroy()) {
            MagnetizedData.clearMagnetization(living);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof ItemEntity item) {
            HeldItems.look(item);
        }
    }

    // A rewind writes an older state into things that stay in the level, and with it an owner they had lost.
    @SubscribeEvent
    public static void onRewind(RewindAppliedEvent event) {
        lookAtItems(event.getLevel());
    }

    @SubscribeEvent
    public static void onWorldRewind(WorldRewindEvent.Post event) {
        event.getServer().getAllLevels().forEach(BastetEvents::lookAtItems);
    }

    private static void lookAtItems(ServerLevel level) {
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof ItemEntity item) {
                HeldItems.look(item);
            }
        }
    }

    // 1.16 LivingUpdateEvent, which ran before the entity's own tick
    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LivingEntity entity) || entity.level().isClientSide()) {
            return;
        }
        checkOutletTouch(entity);
        if (entity instanceof Mob && MagnetizedData.isMagnetized(entity)) {
            lockArmor(entity);
        }
        MagnetizedData.tick(entity);
    }

    // 1.16 BastetOutletTriggerHandler: any creature within a block of an outlet
    private static void checkOutletTouch(LivingEntity entity) {
        Level level = entity.level();
        AABB area = entity.getBoundingBox().inflate(OUTLET_TRIGGER_RADIUS);
        BlockPos min = BlockPos.containing(area.minX, area.minY, area.minZ);
        BlockPos max = BlockPos.containing(area.maxX, area.maxY, area.maxZ);
        int bottom = Math.max(level.getMinSection(), min.getY() >> 4);
        int top = Math.min(level.getMaxSection() - 1, max.getY() >> 4);
        Long2ObjectOpenHashMap<LevelChunk> candidates = null;
        for (int x = min.getX() >> 4; x <= max.getX() >> 4; x++) {
            for (int z = min.getZ() >> 4; z <= max.getZ() >> 4; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (int y = bottom; y <= top; y++) {
                    var section = chunk.getSection(level.getSectionIndexFromSectionY(y));
                    if (section.maybeHas(state -> state.getBlock() instanceof BastetOutletBlock)) {
                        if (candidates == null) candidates = new Long2ObjectOpenHashMap<>(2);
                        candidates.put(SectionPos.asLong(x, y, z), chunk);
                    }
                }
            }
        }
        if (candidates == null) return;

        // Keep the original order even where several sections meet.
        boolean first = true;
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            LevelChunk chunk = candidates.get(SectionPos.asLong(pos));
            if (chunk == null || !(chunk.getBlockState(pos).getBlock() instanceof BastetOutletBlock)) {
                continue;
            }
            UUID owner = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE)
                    instanceof BastetOutletBlockEntity outlet ? outlet.getOwnerUUID() : null;
            // 1.16 let the trap catch the one who had set it.
            if (entity.getUUID().equals(owner)) {
                continue;
            }
            Entity placer = owner != null && level instanceof ServerLevel world ? world.getEntity(owner) : null;
            LivingEntity user = placer instanceof LivingEntity living ? living : null;
            if (StoppedTime.holds(user)) {
                continue;
            }
            CompoundTag nbt = entity.getPersistentData();
            String key = OUTLET_HURT_PREFIX + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
            boolean fresh = !nbt.getBoolean(key);
            // an outlet that hurt it before does not hide another one in reach that has not
            if (!first && !fresh) {
                continue;
            }
            first = false;
            if (placer instanceof Mob) {
                MagnetizedData.rememberCreatureOutlet(entity, owner);
            }
            if (fresh) {
                try (var running = StandDamageContext.enter(MagnetizedData.bastetPowerNear(entity))) {
                    Elements.hurtAs(entity, DamageTypes.MAGIC, OUTLET_DAMAGE, user, user);
                }
                nbt.putBoolean(key, true);
            }
            if (!MagnetizedData.isMagnetized(entity) && !isProof(entity, placer, fresh)) {
                MagnetizedData.magnetize(entity, owner);
            }
            if (fresh) {
                return;
            }
        }
    }

    // The first touch strikes and may be answered; whoever stays in reach is only asked about, tick after tick.
    private static boolean isProof(LivingEntity entity, Entity placer, boolean firstTouch) {
        var query = new PowerEffectImmunity.Query(entity, placer instanceof LivingEntity living ? living : null,
                PowerClass.STAND, BastetAddon.BASTET.getId(), PowerEffectImmunity.Kind.STATE,
                PowerEffectImmunity.Intent.HARMFUL, false, null);
        return (firstTouch ? PowerEffectImmunity.resolve(query) : PowerEffectImmunity.test(query))
                != PowerEffectImmunity.Verdict.PASS;
    }

    // 1.16 MagnetArmorLockHandler: a magnetized player's iron armor gets Curse of Binding, and loses it again after
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        if (MagnetizedData.isMagnetized(player)) {
            lockArmor(player);
        }
        else {
            unlockArmor(player);
        }
    }

    // a mob's armor is never unlocked, as in 1.16
    private static void lockArmor(LivingEntity entity) {
        Level level = entity.level();
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (MagnetForceHandler.isIronArmorItem(stack)
                    && MagnetForceHandler.getEnchantLevel(level, stack, Enchantments.BINDING_CURSE) <= 0) {
                stack.enchant(MagnetForceHandler.enchantment(level, Enchantments.BINDING_CURSE), 1);
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(ARMOR_LOCK_TAG, true));
                entity.setItemSlot(slot, stack);
            }
        }
    }

    /*
     * 1.16 took Curse of Binding off every worn piece of armor of every player who was not magnetized, the vanilla curse
     * included; only the curse the magnetism put on comes off here.
     */
    public static void unlockArmor(LivingEntity entity) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty() || !isMagnetLocked(stack)) {
                continue;
            }
            ItemStack copy = stack.copy();
            EnchantmentHelper.updateEnchantments(copy,
                    enchantments -> enchantments.removeIf(holder -> holder.is(Enchantments.BINDING_CURSE)));
            CustomData.update(DataComponents.CUSTOM_DATA, copy, tag -> tag.remove(ARMOR_LOCK_TAG));
            entity.setItemSlot(slot, copy);
        }
    }

    private static boolean isMagnetLocked(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(ARMOR_LOCK_TAG);
    }

    // 1.16 MagnetItemRecoveryHandler: once a second, items whose holder is gone or no longer magnetized fall again
    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || level.getGameTime() % ITEM_RECOVERY_INTERVAL_TICKS != 0L) {
            return;
        }
        for (ItemEntity item : HeldItems.in(level)) {
            CompoundTag nbt = item.getPersistentData();
            UUID ownerId = nbt.getUUID(MagnetForceHandler.ITEM_OWNER_TAG);
            Entity owner = level.getEntity(ownerId);
            boolean ownerValid = owner instanceof LivingEntity living
                    && living.isAlive() && MagnetizedData.isMagnetized(living);
            if (!ownerValid) {
                item.setNoGravity(false);
                item.lifespan = RELEASED_ITEM_LIFESPAN;
                item.setPickUpDelay(RELEASED_ITEM_PICKUP_DELAY);
                nbt.remove(MagnetForceHandler.ITEM_OWNER_TAG);
                nbt.remove(MagnetForceHandler.ITEM_HURT_TAG);
                item.hurtMarked = true;
            }
        }
    }
}
