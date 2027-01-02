package rotp.addons.oasis;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.util.functions.DamageUtil;

/**
 * What the wearer's ground or hand does. For a death by somebody the game takes the text without a suffix, which in this module
 * is the one for a death by nobody.
 */
public final class WearerDamageSource extends DamageSource {
    /** @param wearer null if he is not known any more */
    public WearerDamageSource(ServerLevel level, ResourceKey<DamageType> type, @Nullable LivingEntity wearer) {
        super(DamageUtil.type(level, type), wearer);
    }

    @Override
    public Component getLocalizedDeathMessage(LivingEntity body) {
        return getEntity() == null ? super.getLocalizedDeathMessage(body)
                : Component.translatable("death.attack." + type().msgId() + ".player", body.getDisplayName(), getEntity().getDisplayName());
    }
}
