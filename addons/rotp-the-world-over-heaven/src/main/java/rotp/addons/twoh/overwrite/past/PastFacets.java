package rotp.addons.twoh.overwrite.past;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.MushroomCow.MushroomType;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.overwrite.past.mixin.PastCreeperAccess;
import rotp.addons.twoh.overwrite.past.mixin.PastMobAccess;
import rotp.core.api.creature.CreatureBonds;

/** Everything a rewrite can set on a being. They stand in one list because a saved record names them. */
final class PastFacets {
    private static final Map<String, MobSpawnType> WAYS_TO_SPAWN = Arrays.stream(MobSpawnType.values())
            .collect(Collectors.toUnmodifiableMap(MobSpawnType::name, Function.identity()));

    static final PastFacet<Integer> FIRE_TICKS = new PastFacet<>("fire_ticks", Codec.INT) {
        @Override
        Integer read(LivingEntity being) {
            return Math.max(0, being.getRemainingFireTicks());
        }

        @Override
        void write(LivingEntity being, Integer ticks) {
            being.setRemainingFireTicks(ticks);
        }

        @Override
        Integer afterwards(Integer was, long elapsedTicks) {
            return (int) Math.max(0, was - elapsedTicks);
        }
    };

    static final PastFacet<PastGrudge> GRUDGE = new PastFacet<>("grudge", PastGrudge.CODEC) {
        @Override
        PastGrudge read(LivingEntity being) {
            return being instanceof Mob mob ? PastGrudge.of(mob) : PastGrudge.NONE;
        }

        @Override
        void write(LivingEntity being, PastGrudge grudge) {
            if (being instanceof Mob mob) grudge.put(mob);
        }

        /** One that lost sight of its prey has not found another. */
        @Override
        boolean isStill(PastGrudge left, PastGrudge present) {
            return present.foe().isEmpty() || present.foe().equals(left.foe());
        }

        @Override
        PastGrudge afterwards(PastGrudge was, long elapsedTicks) {
            return was.after(elapsedTicks);
        }
    };

    static final PastFacet<PastOwner> OWNER = new PastFacet<>("owner", PastOwner.CODEC) {
        @Override
        PastOwner read(LivingEntity being) {
            return PastOwner.of((Mob) being);
        }

        @Override
        void write(LivingEntity being, PastOwner owner) {
            owner.put((Mob) being);
        }

        /** It may have sat down, or been hurt. */
        @Override
        boolean isStill(PastOwner left, PastOwner present) {
            return present.master().equals(left.master()) && present.tame() == left.tame();
        }

        @Override
        void takeBack(LivingEntity being, PastOwner was, PastOwner left, long elapsedTicks) {
            was.putBack((Mob) being, left);
        }
    };

    /** Whether a mob stays when nobody is near for a long time. */
    static final PastFacet<Boolean> STAYS = new PastFacet<>("stays", Codec.BOOL) {
        @Override
        Boolean read(LivingEntity being) {
            return being instanceof Mob mob && mob.isPersistenceRequired();
        }

        @Override
        void write(LivingEntity being, Boolean stays) {
            if (being instanceof Mob mob) ((PastMobAccess) mob).twoh$stays(stays);
        }

        /** By now it may stay for another reason. */
        @Override
        void takeBack(LivingEntity being, Boolean was, Boolean left, long elapsedTicks) {
            if (was || !being.hasCustomName() && !CreatureBonds.isBonded(being)) write(being, was);
        }
    };

    static final PastFacet<Optional<Component>> NAME = new PastFacet<>("name", ExtraCodecs.optionalEmptyMap(ComponentSerialization.CODEC)) {
        @Override
        Optional<Component> read(LivingEntity being) {
            return Optional.ofNullable(being.getCustomName());
        }

        @Override
        void write(LivingEntity being, Optional<Component> name) {
            being.setCustomName(name.orElse(null));
        }
    };

    static final PastFacet<List<UUID>> RIDERS = new PastFacet<>("riders", UUIDUtil.CODEC.listOf()) {
        @Override
        List<UUID> read(LivingEntity being) {
            return being.getPassengers().stream().map(Entity::getUUID).toList();
        }

        @Override
        void write(LivingEntity being, List<UUID> riders) {
            for (Entity rider : List.copyOf(being.getPassengers())) {
                if (!riders.contains(rider.getUUID())) rider.stopRiding();
            }
            for (UUID id : riders) {
                Entity rider = ((ServerLevel) being.level()).getEntity(id);
                if (rider != null && rider.getVehicle() != being) rider.startRiding(being, true);
            }
        }

        /** Whoever walked away, or rides something else, is not fetched. */
        @Override
        void takeBack(LivingEntity being, List<UUID> was, List<UUID> left, long elapsedTicks) {
            double blocks = PastRules.current().reach().seatBlocks();
            write(being, was.stream().filter(id -> ((ServerLevel) being.level()).getEntity(id) instanceof Entity rider && !rider.isPassenger()
                    && rider.closerThan(being, blocks)).toList());
        }
    };

    static final PastFacet<PastLeash> LEASH = new PastFacet<>("leash", PastLeash.CODEC) {
        @Override
        PastLeash read(LivingEntity being) {
            return being instanceof Mob mob ? PastLeash.of(mob) : PastLeash.NONE;
        }

        @Override
        void write(LivingEntity being, PastLeash leash) {
            if (being instanceof Mob mob) leash.put(mob);
        }
    };

    static final PastFacet<PastTrade> TRADE = new PastFacet<>("trade", PastTrade.CODEC) {
        @Override
        boolean isFor(LivingEntity being) {
            return being instanceof AbstractVillager;
        }

        @Override
        PastTrade read(LivingEntity being) {
            return PastTrade.of((AbstractVillager) being);
        }

        @Override
        void write(LivingEntity being, PastTrade trade) {
            trade.put((AbstractVillager) being);
        }

        /** It may have taken something up again; only once somebody has dealt with it in that, that counts. */
        @Override
        boolean isStill(PastTrade left, PastTrade present) {
            return !present.isUsed();
        }
    };

    static final PastFacet<PastAge> AGE = new PastFacet<>("age", PastAge.CODEC) {
        @Override
        PastAge read(LivingEntity being) {
            return PastAge.of((Mob) being);
        }

        @Override
        void write(LivingEntity being, PastAge age) {
            age.put((Mob) being);
        }

        @Override
        boolean isStill(PastAge left, PastAge present) {
            return left.isStill(present);
        }

        @Override
        PastAge afterwards(PastAge was, long elapsedTicks) {
            return was.after(elapsedTicks);
        }
    };

    /** The charge that a creeper has from lightning. */
    static final PastFacet<Boolean> CHARGED = new PastFacet<>("charged", Codec.BOOL) {
        @Override
        Boolean read(LivingEntity being) {
            return being instanceof Creeper creeper && creeper.isPowered();
        }

        @Override
        void write(LivingEntity being, Boolean charged) {
            if (being instanceof Creeper) being.getEntityData().set(PastCreeperAccess.twoh$charge(), charged);
        }
    };

    static final PastFacet<MushroomType> COLOUR = new PastFacet<>("colour", MushroomType.CODEC) {
        @Override
        boolean isFor(LivingEntity being) {
            return being instanceof MushroomCow;
        }

        @Override
        MushroomType read(LivingEntity being) {
            return ((MushroomCow) being).getVariant();
        }

        @Override
        void write(LivingEntity being, MushroomType colour) {
            ((MushroomCow) being).setVariant(colour);
        }
    };

    /** Whether an iron golem takes itself for the work of players, whom it never attacks then. */
    static final PastFacet<Boolean> BUILT = new PastFacet<>("built", Codec.BOOL) {
        @Override
        Boolean read(LivingEntity being) {
            return being instanceof IronGolem golem && golem.isPlayerCreated();
        }

        @Override
        void write(LivingEntity being, Boolean built) {
            if (being instanceof IronGolem golem) golem.setPlayerCreated(built);
        }
    };

    /** How it came into the world, as the game noted it then. */
    static final PastFacet<Optional<MobSpawnType>> SPAWNED = new PastFacet<>("spawned",
            ExtraCodecs.optionalEmptyMap(Codec.stringResolver(MobSpawnType::name, WAYS_TO_SPAWN::get))) {
        @Override
        Optional<MobSpawnType> read(LivingEntity being) {
            return Optional.ofNullable(((Mob) being).getSpawnType());
        }

        @Override
        void write(LivingEntity being, Optional<MobSpawnType> way) {
            ((PastMobAccess) being).twoh$spawnType(way.orElse(null));
        }
    };

    /** How long an animal is still in the mood for a mate, in ticks. */
    static final PastFacet<Integer> LOVE = new PastFacet<>("love", Codec.INT) {
        @Override
        Integer read(LivingEntity being) {
            return being instanceof Animal animal ? animal.getInLoveTime() : 0;
        }

        @Override
        void write(LivingEntity being, Integer ticks) {
            if (being instanceof Animal animal) animal.setInLoveTime(ticks);
        }

        @Override
        Integer afterwards(Integer was, long elapsedTicks) {
            return (int) Math.max(0, was - elapsedTicks);
        }
    };

    /** Its wool or its pumpkin. */
    static final PastFacet<Boolean> COAT = new PastFacet<>("coat", Codec.BOOL) {
        @Override
        Boolean read(LivingEntity being) {
            return PastCare.hasCoat(being);
        }

        @Override
        void write(LivingEntity being, Boolean coat) {
            PastCare.coat(being, coat);
        }
    };

    /** How near a horse is to being tamed. */
    static final PastFacet<Integer> TEMPER = new PastFacet<>("temper", Codec.INT) {
        @Override
        Integer read(LivingEntity being) {
            return being instanceof AbstractHorse horse ? horse.getTemper() : 0;
        }

        @Override
        void write(LivingEntity being, Integer temper) {
            if (being instanceof AbstractHorse horse) horse.setTemper(temper);
        }
    };

    /** The block that an enderman has in its hands. */
    static final PastFacet<Optional<BlockState>> CARRIED = new PastFacet<>("carried", ExtraCodecs.optionalEmptyMap(BlockState.CODEC)) {
        @Override
        Optional<BlockState> read(LivingEntity being) {
            return being instanceof EnderMan enderman ? Optional.ofNullable(enderman.getCarriedBlock()) : Optional.empty();
        }

        @Override
        void write(LivingEntity being, Optional<BlockState> block) {
            if (being instanceof EnderMan enderman) enderman.setCarriedBlock(block.orElse(null));
        }
    };

    private static final Map<String, PastFacet<?>> ALL = List.<PastFacet<?>>of(FIRE_TICKS, GRUDGE, OWNER, STAYS, NAME, RIDERS, LEASH, TRADE,
            AGE, CHARGED, COLOUR, BUILT, SPAWNED, LOVE, COAT, TEMPER, CARRIED).stream()
            .collect(Collectors.toUnmodifiableMap(facet -> facet.name, Function.identity()));

    static final Codec<PastFacet<?>> CODEC = Codec.STRING.comapFlatMap(name -> {
        PastFacet<?> facet = ALL.get(name);
        return facet == null ? DataResult.error(() -> "Nothing about a being is called " + name) : DataResult.success(facet);
    }, facet -> facet.name);

    private PastFacets() {}
}
