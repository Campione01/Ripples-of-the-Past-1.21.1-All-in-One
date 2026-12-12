package rotp.addons.tusk.entity;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.HoleControl;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.HoleSurfaceFrame;

public final class HoleBodyEntity extends LivingEntity {
    private static final EntityDataAccessor<Integer> OWNER =
            SynchedEntityData.defineId(HoleBodyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STAGE =
            SynchedEntityData.defineId(HoleBodyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HOLE =
            SynchedEntityData.defineId(HoleBodyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Direction> NORMAL =
            SynchedEntityData.defineId(HoleBodyEntity.class, EntityDataSerializers.DIRECTION);
    private static final EntityDataAccessor<Vector3f> LOOK =
            SynchedEntityData.defineId(HoleBodyEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> FORWARD =
            SynchedEntityData.defineId(HoleBodyEntity.class, EntityDataSerializers.VECTOR3);

    public HoleBodyEntity(EntityType<? extends HoleBodyEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, -1);
        builder.define(STAGE, 1);
        builder.define(HOLE, -1);
        builder.define(NORMAL, Direction.UP);
        builder.define(LOOK, new Vector3f(0.0F, 0.0F, 1.0F));
        builder.define(FORWARD, new Vector3f(0.0F, 0.0F, 1.0F));
    }

    @Override
    protected Component getTypeName() {
        return TuskAddon.TUSK_ENTITY.get().getDescription();
    }

    public void bind(LivingEntity user) {
        entityData.set(OWNER, user.getId());
    }

    public LivingEntity owner() {
        return level().getEntity(entityData.get(OWNER)) instanceof LivingEntity user ? user : null;
    }

    public NailHoleEntity hole() {
        return level().getEntity(entityData.get(HOLE)) instanceof NailHoleEntity hole ? hole : null;
    }

    public int stage() {
        return entityData.get(STAGE);
    }

    public Direction normal() {
        return entityData.get(NORMAL);
    }

    public Vec3 look() {
        return new Vec3(entityData.get(LOOK));
    }

    public Quaternionf frame() {
        Vec3 normal = SurfacePath.normal(normal());
        Vec3 forward = new Vec3(entityData.get(FORWARD));
        Vec3 left = normal.cross(forward).normalize();
        Matrix3f axes = new Matrix3f()
                .setColumn(0, left.toVector3f())
                .setColumn(1, normal.toVector3f())
                .setColumn(2, forward.toVector3f());
        return new Quaternionf().setFromNormalized(axes);
    }

    public void follow(HoleControl control) {
        NailHoleEntity hole = control.hole();
        if (hole == null) {
            return;
        }
        entityData.set(HOLE, hole.getId());
        entityData.set(STAGE, control.stage());
        entityData.set(NORMAL, hole.getSurfaceNormal());
        entityData.set(LOOK, control.look().toVector3f());
        entityData.set(FORWARD, control.forward().toVector3f());
        setPos(hole.position());
        setDeltaMovement(Vec3.ZERO);
        updateBounds();
    }

    private void updateBounds() {
        Quaternionf frame = frame();
        boolean armOnly = stage() == 1;
        double halfWidth = armOnly ? 0.22 : 0.55;
        double height = armOnly ? 0.65 : 1.3;
        double depth = armOnly ? 0.85 : 0.95;
        AABB bounds = null;

        for (double x : new double[] {-halfWidth, halfWidth}) {
            for (double y : new double[] {0.02, height}) {
                for (double z : new double[] {-0.18, depth}) {
                    Vec3 corner = HoleSurfaceFrame.rotate(frame, new Vec3(x, y, z)).add(position());
                    AABB point = new AABB(corner, corner);
                    bounds = bounds == null ? point : bounds.minmax(point);
                }
            }
        }
        setBoundingBox(bounds);
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide()) {
            updateBounds();
            return;
        }

        LivingEntity user = owner();
        TuskState state = TuskAddon.state(user);
        if (state == null || !user.isAlive() || !state.holes().active() || state.holes().projection() != this) {
            discard();
            return;
        }
        follow(state.holes());
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        LivingEntity user = owner();
        if (level().isClientSide() || user == null || !user.isAlive() || !Float.isFinite(amount) || amount <= 0.0F) {
            return false;
        }

        TuskState state = TuskAddon.state(user);
        if (state == null) {
            return false;
        }
        HoleControl control = state.holes();
        if (!control.active() || control.projection() != this) {
            return false;
        }
        if (source.getEntity() instanceof Player attacker && user instanceof Player target && !attacker.canHarmPlayer(target)) {
            return false;
        }
        return control.hurtProjection(source, amount * (stage() == 1 ? 0.3F : 1.0F));
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState block) {
    }

    @Override
    protected void playBlockFallSound() {
    }

    @Override
    public boolean isPickable() {
        return isAlive();
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        LivingEntity user = owner();
        return stage() == 2 && user != null && user.isAlive() && user.canBeSeenAsEnemy();
    }

    @Override
    public PlayerTeam getTeam() {
        LivingEntity user = owner();
        return user != null ? user.getTeam() : super.getTeam();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return List.of();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack item) {
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }
}
