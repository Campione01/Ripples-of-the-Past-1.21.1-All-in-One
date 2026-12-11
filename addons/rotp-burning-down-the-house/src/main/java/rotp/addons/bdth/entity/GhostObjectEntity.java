package rotp.addons.bdth.entity;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.addons.bdth.ghost.GhostUtil;
import rotp.addons.bdth.item.GhostItem;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

public class GhostObjectEntity extends Entity {
    private static final EntityDataAccessor<ItemStack> STACK =
            SynchedEntityData.defineId(GhostObjectEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final int PASS_THROUGH_PERIOD = 10;

    public GhostObjectEntity(EntityType<? extends GhostObjectEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        setNoGravity(true);
    }

    /** Spawns a ghost of one item of {@code stack}; null when the level refused the entity. */
    @Nullable
    public static GhostObjectEntity spawn(Level level, ItemStack stack, Vec3 pos, float yRot) {
        GhostObjectEntity entity = new GhostObjectEntity(BdthAddon.GHOST_OBJECT.get(), level);
        entity.setStack(stack.copyWithCount(1));
        entity.moveTo(pos.x, pos.y, pos.z, yRot, 0.0F);
        return level.addFreshEntity(entity) ? entity : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(STACK, ItemStack.EMPTY);
    }

    public ItemStack getStack() {
        return entityData.get(STACK);
    }

    public void setStack(ItemStack stack) {
        entityData.set(STACK, stack);
        refreshDimensions();
    }

    @Nullable
    public GhostObjectType getGhostType() {
        return getStack().getItem() instanceof GhostItem item ? item.getGhostType() : null;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (STACK.equals(key)) {
            refreshDimensions();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        GhostObjectType type = getGhostType();
        return type != null ? EntityDimensions.scalable(type.getWidth(), type.getHeight()) : super.getDimensions(pose);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            if (getStack().isEmpty() || getGhostType() == null) {
                discard();
                return;
            }
            if (tickCount % PASS_THROUGH_PERIOD == 0) {
                spawnPassThroughEffect();
            }
        }
    }

    private void spawnPassThroughEffect() {
        List<LivingEntity> inside = level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().deflate(0.05),
                entity -> entity.isAlive() && !entity.isSpectator());
        if (!inside.isEmpty()) {
            LivingEntity first = inside.get(0);
            ((ServerLevel) level()).sendParticles(ParticleTypes.END_ROD, first.getX(), first.getY() + first.getBbHeight() / 2.0F,
                    first.getZ(), 3, 0.2, 0.3, 0.2, 0.01);
        }
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        Entity attacker = source.getEntity();
        if (!level().isClientSide() && attacker instanceof Player player && GhostUtil.canTouchGhosts(player)) {
            pickUp(player);
            return true;
        }
        return false;
    }

    @Override
    public InteractionResult interactAt(Player player, Vec3 hitVec, InteractionHand hand) {
        if (!GhostUtil.canTouchGhosts(player)) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (StandManualInput.isShiftHeld(player) || getGhostType() != GhostObjectType.PIANO) {
            pickUp(player);
        }
        else {
            playPianoKey(hitVec);
        }
        return InteractionResult.CONSUME;
    }

    private void playPianoKey(Vec3 hitVec) {
        Vec3 local = hitVec.yRot((float) Math.toRadians(getYRot()));
        int note = Mth.clamp((int) ((local.x + 0.7) / 1.4 * 24.0), 0, 24);
        float pitch = (float) Math.pow(2.0, (note - 12) / 12.0);
        level().playSound(null, getX(), getY() + 0.6, getZ(), SoundEvents.NOTE_BLOCK_HARP.value(), SoundSource.RECORDS, 2.0F, pitch);
        ((ServerLevel) level()).sendParticles(ParticleTypes.NOTE, getX() + local.x, getY() + 1.1, getZ(), 1, 0.0, 0.0, 0.0,
                note / 24.0);
    }

    /** Into the inventory, else into the pocket; the ghost goes away only once one of them took the stack. */
    public void pickUp(Player player) {
        if (isRemoved()) {
            return;
        }
        ItemStack stack = getStack().copy();
        boolean taken = player.getInventory().add(stack);
        if (!taken) {
            taken = GhostUserData.get(player).getPocket().addItem(stack).isEmpty();
        }
        if (taken) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.4F);
            discard();
        }
        else {
            player.displayClientMessage(Component.translatable("message.burningdownthehouse.no_room"), true);
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag nbt) {
        ItemStack stack = getStack();
        if (!stack.isEmpty()) {
            nbt.put("Item", stack.save(registryAccess()));
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag nbt) {
        ItemStack stack = ItemStack.parseOptional(registryAccess(), nbt.getCompound("Item"));
        setStack(stack.getItem() instanceof GhostItem ? stack.copyWithCount(1) : ItemStack.EMPTY);
    }
}
