package rotp.addons.softandwet.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;

public final class SoftAndWetBubbleEntity extends ModdedProjectileEntity {
    public SoftAndWetBubbleEntity(EntityType<? extends SoftAndWetBubbleEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            discard();
        }
    }

    @Override
    protected float getBaseDamage() {
        return 0;
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return 0;
    }

    @Override
    public boolean standDamage() {
        return true;
    }

    @Override
    public int ticksLifespan() {
        return 1;
    }

    public Kind getKind() {
        return Kind.DAMAGING;
    }

    public enum Kind {
        DAMAGING, BLIND, STUN, EXPLOSION, WALL
    }
}
