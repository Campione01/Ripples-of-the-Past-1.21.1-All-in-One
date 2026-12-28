package rotp.addons.inasilentway.construct;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;

/** One rule for the shield and its AI. */
final class SpinPiercing {
    private static final TagKey<EntityType<?>> NAILS = TagKey.create(Registries.ENTITY_TYPE,
            InASilentWayAddon.id("pierces_kana"));

    private SpinPiercing() {}

    static boolean pierces(Projectile shot) {
        int spin = Interplay.strength(shot, Element.SPIN);
        return spin >= 2 || spin == 1 && shot.getType().is(NAILS);
    }
}
