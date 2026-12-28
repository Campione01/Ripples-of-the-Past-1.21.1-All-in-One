package rotp.addons.tusk.ability;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.powersystem.standpower.StandPower;

public final class Act4Nails {
    private static final int NAILS_PER_HAND = 5;

    private Act4Nails() {}

    public static NailEntity spawn(LivingEntity owner, int ticks, int slot, boolean infinite) {
        if (!(owner.level() instanceof ServerLevel server) || slot < 0 || slot >= 2 * NAILS_PER_HAND) {
            return null;
        }
        NailEntity nail = new NailEntity(owner, server);
        nail.setPointShot(true);
        nail.setChargeTicks(ticks);
        boolean golden = infinite && ticks >= Act2Nails.FULL_CHARGE && TuskGoldenSpin.active(owner);
        nail.setInfiniteNail(golden, golden);
        var state = TuskAddon.state(owner);
        nail.setBlockBarrage(golden && state != null && state.isNailMode());
        HumanoidArm arm = slot < NAILS_PER_HAND ? owner.getMainArm() : owner.getMainArm().getOpposite();
        nail.setPos(Act1PointShot.muzzle(owner, arm));
        Vec3 direction = Act1PointShot.direction(owner, nail.position());
        nail.shoot(direction.x, direction.y, direction.z, Act2Nails.speed(ticks), 0.0F);
        if (!server.addFreshEntity(nail) || nail.isRemoved()) {
            return null;
        }
        if (golden) {
            TuskGoldenSpin.spend(owner, 0.5F);
        }
        server.playSound(null, owner.blockPosition(), TuskAddon.ACT2_SHOOT.get(), owner.getSoundSource(), 1.0F, 1.0F);
        return nail;
    }

    public static TuskEntity stand(LivingEntity owner) {
        StandPower power = owner != null ? StandPower.get(owner) : null;
        if (power != null && power.isSummoned() && power.getSummonedStandEntity() instanceof TuskEntity stand
                && stand.getAct() == TuskAddon.ACT_4 && stand.getUser() == owner && stand.isAlive()) {
            return stand;
        }
        return null;
    }

    public static boolean carrierGolden(Entity carrier) {
        return carrier instanceof NailEntity nail && nail.carrierGolden()
                || carrier instanceof NailHoleEntity hole && hole.carrierGolden();
    }

    public static void impact(LivingEntity owner, Entity carrier, Entity hit) {
        LivingEntity target = TuskMultipartTargets.living(hit);
        if (target != null) {
            boolean wasSpinning = InfiniteSpinEffect.active(target);
            InfiniteSpinEffect.applyNail(target, owner, carrierGolden(carrier));
            TuskEntity stand = stand(owner);
            if (stand != null) {
                stand.beginNailImpact(carrier, hit, wasSpinning || InfiniteSpinEffect.active(target));
            }
        }
    }
}
