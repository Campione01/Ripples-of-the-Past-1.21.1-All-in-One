package rotp.addons.badcompany.client;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import rotp.addons.badcompany.entity.BadCompanyMissileEntity;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityrender.stand.StandVisualContext;

public final class BadCompanyMissileTrail {
    private BadCompanyMissileTrail() {}

    public static void tick(BadCompanyMissileEntity missile) {
        emit(missile.level(), missile.position(), missile.getRandom(),
                BadCompanyVisuals.context(missile, 1.0F));
    }

    static void emit(LevelAccessor level, Vec3 pos, RandomSource random,
            @Nullable StandVisualContext context) {
        if (!ClientGlobals.canSeeStands || context == null || context.effectiveAlpha() <= 0.0F) {
            return;
        }
        spawn(level, pos, random, ParticleTypes.FLAME, 4, 0.1D);
        spawn(level, pos, random, ParticleTypes.CAMPFIRE_COSY_SMOKE, 6, 0.2D);
    }

    private static void spawn(LevelAccessor level, Vec3 pos, RandomSource random,
            ParticleOptions type, int count, double spread) {
        for (int i = 0; i < count; i++) {
            level.addParticle(type, pos.x, pos.y, pos.z,
                    spread * (0.5D - random.nextDouble()),
                    spread * (0.5D - random.nextDouble()),
                    spread * (0.5D - random.nextDouble()));
        }
    }
}
