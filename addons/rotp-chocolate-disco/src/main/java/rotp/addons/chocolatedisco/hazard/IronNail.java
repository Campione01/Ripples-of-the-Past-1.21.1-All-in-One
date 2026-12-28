package rotp.addons.chocolatedisco.hazard;

import java.util.LinkedHashMap;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.util.functions.DamageUtil;

/** A physical nail from a held iron nugget. */
final class IronNail extends ModdedProjectileEntity {
    @Nullable private NailVolley volley;
    private long motionGeneration;
    private Vec3 original = Vec3.ZERO;
    private final LinkedHashMap<UUID, Turn> turns = new LinkedHashMap<>();

    private record Turn(long generation, Vec3 velocity) {}

    IronNail(EntityType<? extends IronNail> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    void bind(NailVolley volley) {
        this.volley = volley;
    }

    @Nullable NailVolley volley() {
        return volley;
    }

    String generation() {
        return motionGeneration + "/" + (turns.isEmpty() ? "native" : turns.lastEntry().getKey());
    }

    // An independent deflection owns the new trajectory, even if a later turn points the same way.
    @Override
    public void setDeltaMovement(Vec3 velocity) {
        if (!velocity.equals(getDeltaMovement())) motionGeneration++;
        super.setDeltaMovement(velocity);
    }

    boolean owns(UUID record) {
        var turn = turns.get(record);
        return turn != null && turn.generation == motionGeneration;
    }

    void turn(UUID record, Vec3 velocity) {
        if (turns.isEmpty() || !owns(turns.lastEntry().getKey())) original = getDeltaMovement();
        turns.put(record, new Turn(motionGeneration, velocity));
        steer(velocity);
    }

    void undoTurn(UUID record) {
        boolean top = owns(record) && turns.lastEntry().getKey().equals(record);
        turns.remove(record);
        if (top) steer(!turns.isEmpty() && owns(turns.lastEntry().getKey())
                ? turns.lastEntry().getValue().velocity : original);
    }

    private void steer(Vec3 velocity) {
        super.setDeltaMovement(velocity);
        rotateTowardsMovement(1);
        hasImpulse = true;
        hurtMarked = true;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!isRemoved() && reason.shouldDestroy() && level() instanceof ServerLevel level && !turns.isEmpty()) {
            NailVolley.spent(level, getUUID(), turns.keySet());
        }
        super.remove(reason);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (volley == null) return;
        var saved = volley.save();
        saved.putLong("generation", motionGeneration);
        if (!turns.isEmpty()) {
            saved.put("original", NailVolley.vector(original));
            var layers = new ListTag();
            turns.forEach((id, turn) -> {
                var layer = NailVolley.vector(turn.velocity);
                layer.putUUID("record", id);
                layer.putLong("generation", turn.generation);
                layers.add(layer);
            });
            saved.put("turns", layers);
        }
        tag.put("DiscoVolley", saved);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        var saved = tag.getCompound("DiscoVolley");
        volley = NailVolley.load(saved);
        motionGeneration = saved.getLong("generation");
        original = NailVolley.vector(saved.getCompound("original"));
        turns.clear();
        var layers = saved.getList("turns", Tag.TAG_COMPOUND);
        for (int i = 0; i < layers.size(); i++) {
            var layer = layers.getCompound(i);
            if (layer.hasUUID("record")) turns.put(layer.getUUID("record"),
                    new Turn(layer.getLong("generation"), NailVolley.vector(layer)));
        }
    }

    @Override
    public int ticksLifespan() {
        return 40;
    }

    @Override
    protected float getBaseDamage() {
        return 3.5F;
    }

    @Override
    protected boolean hurtTarget(Entity target, DamageSource source, float damage) {
        if (target instanceof LivingEntity living) {
            damage = DamageUtil.addArmorPiercing(damage, 0.25F, living, source);
        }
        return super.hurtTarget(target, source, damage);
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return -1.0F;
    }

    @Override
    public boolean standDamage() {
        return false;
    }
}
