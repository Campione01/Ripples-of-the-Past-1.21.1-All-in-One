package rotp.addons.ultimate_lifeform.entity;

import rotp.addons.ultimate_lifeform.OldUltimateHamonCharges;
import rotp.core.impl.powers.hamon.entity.HamonBlockChargeEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * The charge of a block in a world saved while it was the add-on's own (OldUltimateHamonCharges): its first tick puts
 * the core's in its place. Nothing else makes one.
 */
public final class OldHamonBlockChargeEntity extends Entity {
    private static final String[] SAVED_KEYS = {
            "ChargedBlock", "BlockChargeAge", "MoveScale", "ChargeStrength", "UltimateHamonCharge", "BlockCharge"};

    private final CompoundTag saved = new CompoundTag();

    public OldHamonBlockChargeEntity(EntityType<? extends OldHamonBlockChargeEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    @Override
    public void tick() {
        if (level() instanceof ServerLevel level) {
            CompoundTag charge = coreCharge();
            if (!charge.isEmpty() && saved.contains("ChargedBlock")) {
                BlockPos block = BlockPos.of(saved.getLong("ChargedBlock"));
                HamonBlockChargeEntity core = new HamonBlockChargeEntity(level, block);
                CompoundTag tag = core.saveWithoutId(new CompoundTag());
                tag.putInt("Age", saved.getInt("BlockChargeAge"));
                tag.putFloat("MoveScale", scale("MoveScale"));
                tag.putFloat("StatScale", scale("ChargeStrength"));
                tag.put("HamonCharge", charge);
                core.load(tag);
                level.addFreshEntity(core);
            }
            discard();
        }
    }

    // the oldest saves kept a core charge under "BlockCharge"
    private CompoundTag coreCharge() {
        if (saved.contains("UltimateHamonCharge", Tag.TAG_COMPOUND)) {
            return OldUltimateHamonCharges.asCoreCharge(saved.getCompound("UltimateHamonCharge"));
        }
        return saved.contains("BlockCharge", Tag.TAG_COMPOUND)
                ? OldUltimateHamonCharges.raised(saved.getCompound("BlockCharge").copy()) : new CompoundTag();
    }

    private float scale(String key) {
        return saved.contains(key, Tag.TAG_FLOAT) ? saved.getFloat(key) : 1.0F;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        for (String key : SAVED_KEYS) {
            if (tag.contains(key)) {
                saved.put(key, tag.get(key).copy());
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.merge(saved);
    }
}
