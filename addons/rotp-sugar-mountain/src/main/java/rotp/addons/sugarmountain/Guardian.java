package rotp.addons.sugarmountain;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The tree's attendant is a stationary interlocutor. Her hands are previews, never an inventory. */
public final class Guardian extends Entity {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, SugarMountainAddon.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<Guardian>> GUARDIAN =
            TYPES.register("guardian", id -> EntityType.Builder.<Guardian>of(Guardian::new, MobCategory.MISC)
                    .sized(0.75F, 1.75F).noSummon().fireImmune().clientTrackingRange(8).updateInterval(5)
                    .build(id.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<PortableSpring>> PORTABLE_SPRING =
            TYPES.register("portable_spring", id -> EntityType.Builder.<PortableSpring>of(PortableSpring::new, MobCategory.MISC)
                    .sized(1.0F, 0.875F).noSummon().fireImmune().clientTrackingRange(6).updateInterval(5)
                    .build(id.toString()));

    private static final EntityDataAccessor<ItemStack> ORIGINAL =
            SynchedEntityData.defineId(Guardian.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> TREASURE =
            SynchedEntityData.defineId(Guardian.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Long> PRESENTED =
            SynchedEntityData.defineId(Guardian.class, EntityDataSerializers.LONG);
    private static final int SHOW_TICKS = 600;
    private BlockPos source;

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }

    private Guardian(EntityType<? extends Guardian> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    private static UUID identity(ServerLevel level, BlockPos source) {
        return UUID.nameUUIDFromBytes((SugarMountainAddon.MOD_ID + ":" + level.dimension().location()
                + ":" + source.asLong()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public static void spawn(ServerLevel level, BlockPos source) {
        BlockPos bank = source.north(3).above();
        if (!level.isPositionEntityTicking(bank) || !level.areEntitiesLoaded(ChunkPos.asLong(bank))) {
            return;
        }
        UUID id = identity(level, source);
        if (level.getEntity(id) == null) {
            Guardian attendant = new Guardian(GUARDIAN.get(), level);
            attendant.source = source.immutable();
            attendant.setUUID(id);
            attendant.setPos(Vec3.atBottomCenterOf(bank));
            level.addFreshEntity(attendant);
        }
    }

    public static void present(ServerLevel level, BlockPos source, ItemStack original, ItemStack treasure) {
        if (level.getEntity(identity(level, source)) instanceof Guardian guardian) {
            // Keep private containers, books and the actual reward's custody token off the wire.
            guardian.entityData.set(ORIGINAL, preview(original));
            guardian.entityData.set(TREASURE, preview(treasure));
            guardian.entityData.set(PRESENTED, level.getGameTime());
        }
    }

    private static ItemStack preview(ItemStack item) {
        if (item.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack display = new ItemStack(item.getItem());
        if (item.hasFoil()) {
            display.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return display;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        if (source == null || !blockPosition().equals(source.north(3).above())
                || (tickCount % 20 == 0
                && level.getChunkSource().getChunkNow(source.getX() >> 4, source.getZ() >> 4) != null
                && !level.getBlockState(source).is(GreatTree.SPRING.get()))) {
            discard();
            return;
        }
        if (!original().isEmpty() && level.getGameTime() - presentedAt() >= SHOW_TICKS) {
            entityData.set(ORIGINAL, ItemStack.EMPTY);
            entityData.set(TREASURE, ItemStack.EMPTY);
        }
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer visitor && source != null) {
            SpringTrial.prompt(visitor, GlobalPos.of(level().dimension(), source));
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    public ItemStack original() {
        return entityData.get(ORIGINAL);
    }

    public ItemStack treasure() {
        return entityData.get(TREASURE);
    }

    public long presentedAt() {
        return entityData.get(PRESENTED);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ORIGINAL, ItemStack.EMPTY);
        builder.define(TREASURE, ItemStack.EMPTY);
        builder.define(PRESENTED, 0L);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("Spring", source.asLong());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        source = BlockPos.of(tag.getLong("Spring"));
    }
}
