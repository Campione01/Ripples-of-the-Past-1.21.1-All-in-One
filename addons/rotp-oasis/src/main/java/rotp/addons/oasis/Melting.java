package rotp.addons.oasis;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.util.functions.DamageUtil;

/** What Oasis touches melts: past armour, and without a push. */
public final class Melting {
    public static final ResourceKey<DamageType> TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, OasisAddon.id("melt"));

    private Melting() {}

    /** @return whether it hurt */
    public static boolean hurt(ServerLevel level, LivingEntity body, LivingEntity wearer, float amount) {
        boolean hurt = DamageUtil.hurtThroughInvulTicks(body, new DamageSource(DamageUtil.type(level, TYPE), wearer), amount);
        if (hurt) {
            level.playSound(null, body.getX(), body.getY(), body.getZ(), OasisAddon.MELT.get(), body.getSoundSource(), 0.5F, 1);
        }
        return hurt;
    }
}
