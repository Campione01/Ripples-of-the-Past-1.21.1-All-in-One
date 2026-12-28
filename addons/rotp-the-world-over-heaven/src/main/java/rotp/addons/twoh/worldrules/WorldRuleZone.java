package rotp.addons.twoh.worldrules;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

public record WorldRuleZone(long id, ResourceLocation rule, String option, Scope scope, Form form,
        ResourceKey<Level> dimension, BlockPos center, int radius, UUID owner, String ownerName,
        @Nullable UUID realm, long createdAt, long soulsPaid, long fixedTime, long holdEndsAt) {

    public WorldRuleZone(long id, ResourceLocation rule, String option, Scope scope, Form form,
            ResourceKey<Level> dimension, BlockPos center, int radius, UUID owner, String ownerName,
            @Nullable UUID realm, long createdAt, long soulsPaid, long fixedTime) {
        this(id, rule, option, scope, form, dimension, center, radius, owner, ownerName, realm, createdAt,
                soulsPaid, fixedTime, 0);
    }

    public WorldRuleZone {
        center = center.immutable();
    }

    boolean dormantRealmInscription() {
        return scope == Scope.REALM && realm == null;
    }

    WorldRuleZone inRealm(ResourceKey<Level> at, BlockPos origin, @Nullable UUID session) {
        return new WorldRuleZone(id, rule, option, scope, form, at, origin, radius, owner, ownerName, session,
                createdAt, soulsPaid, fixedTime);
    }

    public boolean covers(ResourceKey<Level> at, BlockPos position) {
        if (dormantRealmInscription()) return false;
        if (scope == Scope.UNIVERSE || scope == Scope.SERVER) return true;
        if (!dimension.equals(at)) return false;
        if (scope != Scope.AREA) return true;

        long dx = (long) center.getX() - position.getX();
        long dz = (long) center.getZ() - position.getZ();
        return dx * dx + dz * dz <= (long) radius * radius;
    }
}
