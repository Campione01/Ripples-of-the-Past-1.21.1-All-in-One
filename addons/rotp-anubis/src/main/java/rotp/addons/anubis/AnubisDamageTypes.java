package rotp.addons.anubis;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;

public final class AnubisDamageTypes {
    /** The cut somebody gives their own hand with the sword; nobody has dealt it. Same tags as the game's generic damage. */
    public static final ResourceKey<DamageType> OWN_BLADE = ResourceKey.create(Registries.DAMAGE_TYPE, AnubisAddon.id("own_blade"));

    private AnubisDamageTypes() {}
}
