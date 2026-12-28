package rotp.addons.sbrextras.wardrobe;

import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.sbrextras.mount.MountSync;

public final class MountCoats {
    private MountCoats() {}

    static Optional<ResourceLocation> resolve(Mob mount) {
        return CoatAliases.match(mount, mount.getCustomName());
    }

    /** Every coat a name can give. */
    public static Set<ResourceLocation> namedCoats() {
        return CoatAliases.looks();
    }

    @Nullable
    public static ResourceLocation look(LivingEntity entity) {
        return entity instanceof Mob mount ? MountSync.coat(mount).orElse(null) : null;
    }
}
