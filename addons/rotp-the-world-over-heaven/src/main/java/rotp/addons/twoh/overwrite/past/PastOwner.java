package rotp.addons.twoh.overwrite.past;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Vex;
import org.jetbrains.annotations.Nullable;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;

/**
 * Whose a being is, as far as its own kind keeps that. An animal or a horse can have any player for a master, an allay
 * for a friend; a hungry zombie or a vex can only lose the one it has. Of all others the bonds of the core know it, or
 * nothing but their past, see {@link PastTies}. Server thread.
 *
 * @param temper how close a horse is to being tamed, as the game counts it
 * @param baseMaxHealth in points, without any modifier: a wolf grows when it gets a master and shrinks without one
 * @param health in points
 */
public record PastOwner(Optional<UUID> master, boolean tame, boolean sits, int temper, double baseMaxHealth, float health) {
    public static final Codec<PastOwner> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.optionalFieldOf("master").forGetter(PastOwner::master),
            Codec.BOOL.optionalFieldOf("tame", false).forGetter(PastOwner::tame),
            Codec.BOOL.optionalFieldOf("sits", false).forGetter(PastOwner::sits),
            Codec.INT.optionalFieldOf("temper", 0).forGetter(PastOwner::temper),
            Codec.DOUBLE.fieldOf("base_max_health").forGetter(PastOwner::baseMaxHealth),
            Codec.FLOAT.fieldOf("health").forGetter(PastOwner::health)
    ).apply(instance, PastOwner::new));

    public static PastOwner of(Mob mob) {
        AttributeInstance most = mob.getAttribute(Attributes.MAX_HEALTH);
        return new PastOwner(Optional.ofNullable(masterOf(mob)), mob instanceof TamableAnimal animal && animal.isTame()
                || mob instanceof AbstractHorse tamed && tamed.isTamed(), mob instanceof TamableAnimal pet && pet.isOrderedToSit(),
                mob instanceof AbstractHorse horse ? horse.getTemper() : 0, most == null ? mob.getMaxHealth() : most.getBaseValue(),
                mob.getHealth());
    }

    @Nullable
    private static UUID masterOf(Mob mob) {
        return switch (mob) {
            case TamableAnimal animal -> animal.getOwnerUUID();
            case AbstractHorse horse -> horse.getOwnerUUID();
            case Allay allay -> allay.getBrain().getMemory(MemoryModuleType.LIKED_PLAYER).orElse(null);
            case HungryZombieEntity zombie -> zombie.getOwnerUUID();
            case Vex vex when vex.getOwner() != null -> vex.getOwner().getUUID();
            default -> null;
        };
    }

    /** Whether any player can be its master, and it knows by itself what that means. */
    public static boolean takesAny(Mob mob) {
        return mob instanceof TamableAnimal || mob instanceof AbstractHorse || mob instanceof Allay;
    }

    /**
     * The same body with another master: it stands up, and a horse that has none is as shy as it once was. Nothing changes before
     * {@link #put}.
     *
     * @param master null for nobody
     */
    public PastOwner now(Mob mob, @Nullable LivingEntity master) {
        return new PastOwner(Optional.ofNullable(master).filter(any -> takesAny(mob)).map(LivingEntity::getUUID), master != null, false,
                master == null ? 0 : temper, baseMaxHealth, health);
    }

    /** Makes it so. */
    public void put(Mob mob) {
        switch (mob) {
            case TamableAnimal animal -> {
                float missing = mob.getMaxHealth() - mob.getHealth();
                animal.setOwnerUUID(master.orElse(null));
                if (animal.isTame() != tame) {
                    animal.setTame(tame, true);
                    // The game heals a new companion; to write whose it is heals nobody. A smaller body holds less.
                    animal.setHealth(tame ? Math.max(1, animal.getMaxHealth() - missing) : animal.getHealth());
                }
                animal.setOrderedToSit(sits);
                animal.setInSittingPose(sits);
            }
            case AbstractHorse horse -> {
                horse.setOwnerUUID(master.orElse(null));
                horse.setTamed(tame);
                horse.setTemper(temper);
            }
            case Allay allay -> allay.getBrain().setMemory(MemoryModuleType.LIKED_PLAYER, master);
            case HungryZombieEntity zombie -> zombie.setOwner(find(mob));
            case Vex vex -> vex.setOwner(find(mob) instanceof Mob evoker ? evoker : null);
            default -> {}
        }
    }

    @Nullable
    private LivingEntity find(Mob mob) {
        return master.map(id -> PastBeing.find(mob.getServer(), id)).orElse(null);
    }

    /** As it was before a rewrite that left the other one: what it lost or gained in health since then stays. */
    public void putBack(Mob mob, PastOwner left) {
        float since = mob.getHealth() - left.health;
        put(mob);
        AttributeInstance most = mob.getAttribute(Attributes.MAX_HEALTH);
        if (most != null) most.setBaseValue(baseMaxHealth);
        mob.setHealth(Math.max(Math.min(1, health), health + since));
    }
}
