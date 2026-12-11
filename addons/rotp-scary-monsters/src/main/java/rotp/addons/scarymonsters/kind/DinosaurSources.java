package rotp.addons.scarymonsters.kind;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.vehicle.Boat;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;

/** What a source becomes: its body family (owner: 「可飛行生物應該轉化為翼龍系」) and its size class. */
public final class DinosaurSources {
    /** Entity types that count as flying, aquatic or ground whatever their class says. Ground wins, then flying. */
    public static final TagKey<EntityType<?>> FLYING = tag("flying_sources");
    public static final TagKey<EntityType<?>> AQUATIC = tag("aquatic_sources");
    public static final TagKey<EntityType<?>> GROUND = tag("ground_sources");

    private DinosaurSources() {}

    private static TagKey<EntityType<?>> tag(String path) {
        return TagKey.create(Registries.ENTITY_TYPE, DinosaurKinds.id(path));
    }

    public static Body body(Entity source) {
        EntityType<?> type = source.getType();
        if (type.is(GROUND)) return Body.GROUND;
        if (type.is(FLYING)) return Body.FLYING;
        if (type.is(AQUATIC)) return Body.AQUATIC;
        if (source instanceof FlyingAnimal || source instanceof FlyingMob || source instanceof Bat
                || source instanceof Vex) {
            return Body.FLYING;
        }
        if (source instanceof WaterAnimal
                || source instanceof Mob mob && mob.getNavigation() instanceof WaterBoundPathNavigation) {
            return Body.AQUATIC;
        }
        return Body.GROUND;
    }

    /** A creature's size class is its type by max health (owner 2026-11-21, R-H1). */
    /** An object's body family: a boat swims, everything else walks. */
    public static Body objectBody(Entity source) {
        return source instanceof Boat ? Body.AQUATIC : Body.GROUND;
    }

    public static ScaryDinosaurType size(LivingEntity source) {
        return ScaryDinosaurType.byMaxHealth(source.getMaxHealth());
    }
}
