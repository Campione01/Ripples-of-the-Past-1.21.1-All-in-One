package rotp.addons.scarymonsters.gametest;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryInfections;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.Habitat;
import rotp.addons.scarymonsters.kind.DinosaurKind.Instinct;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKind.Profile;
import rotp.addons.scarymonsters.kind.DinosaurKind.Rarity;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.state.ScaryInfectionData;

/**
 * Phase M (design 0.6.6; the owner: 「概率設定不給高了，常見小型6.25%，常見中型12.5%為基準即可，稀有度可以跨體型提高概率」): a landed
 * hit of an owner's dinosaur rolls a chance by its size and rarity, under a cap, to put the virus on its target; never
 * on a friend, a boss, another mod's large creature, or a target already infected.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryBiteGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;

    private ScaryBiteGameTests() {}

    @GameTest(template = "empty", batch = "scary_m_chance", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void biteChancesFollowSizeRarityAndTheCap(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            h.assertTrue(ScaryInfections.biteChance(kind(Rarity.COMMON, null), ScaryDinosaurType.SMALL) == 6.25D
                            && ScaryInfections.biteChance(kind(Rarity.COMMON, null), ScaryDinosaurType.MEDIUM) == 12.5D
                            && ScaryInfections.biteChance(kind(Rarity.COMMON, null), ScaryDinosaurType.LARGE) == 18.75D,
                    "The chances by size are not the owner's 6.25, 12.5 and 18.75 %");
            // a rare small kind beats a common medium one, as the owner asked; the cap holds the rest
            h.assertTrue(ScaryInfections.biteChance(kind(Rarity.RARE, null), ScaryDinosaurType.SMALL) == 18.75D
                            && ScaryInfections.biteChance(kind(Rarity.UNCOMMON, null), ScaryDinosaurType.MEDIUM) == 18.75D
                            && ScaryInfections.biteChance(kind(Rarity.RARE, null), ScaryDinosaurType.LARGE) == 25.0D,
                    "Rarity does not add 6.25 and 12.5 %, or the 25 % cap does not hold");
            h.assertTrue(ScaryInfections.biteChance(kind(Rarity.RARE, 0.0D), ScaryDinosaurType.LARGE) == 0.0D
                            && ScaryInfections.biteChance(kind(Rarity.COMMON, 100.0D), ScaryDinosaurType.SMALL) == 25.0D,
                    "A kind's own chance is not used, or escapes the cap");
            LOGGER.info("R773_SCARY_M_CHANCE_PASS");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_m_bite", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aBiteInfectsByChanceButNeverAFriendABossOrTheInfected(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "MBite");
            double medium = ScaryMonstersConfig.BITE_MEDIUM.get();
            double cap = ScaryMonstersConfig.BITE_CAP.get();
            boolean on = ScaryMonstersConfig.BITE_INFECTION.get();
            List<? extends String> bosses = ScaryMonstersConfig.BOSS_ENTITIES.get();
            boolean modded = ScaryMonstersConfig.VIRUS_MODDED_LARGE.get();
            List<? extends String> allow = ScaryMonstersConfig.VIRUS_LARGE_ALLOW.get();
            try {
                h.assertTrue(ScaryMonstersConfig.BITE_INFECTION.getDefault(), "Bite infection is off by default");
                ScaryMonstersConfig.BITE_MEDIUM.set(100.0D);
                ScaryMonstersConfig.BITE_CAP.set(100.0D);
                ScaryMonstersConfig.VIRUS_MODDED_LARGE.set(false);
                ScaryMonstersConfig.VIRUS_LARGE_ALLOW.set(List.of());
                ScaryDinosaurEntity raptor = ScaryInstinctGameTests.made(f, EntityType.COW, "utahraptor", f.at(0.0D, 0.0D, 0.0D));
                ScaryInfectionData data = ScaryInfectionData.get(f.level);
                // at 100 %, the landed hit itself (the damage event) infects for the owner; the cow lives through it
                Cow bitten = f.mob(EntityType.COW, f.at(1.5D, 0.0D, 0.0D));
                maxHealth(bitten, 200.0F);
                h.assertTrue(raptor.doHurtTarget(bitten), "fixture: the raptor's bite did not land");
                h.assertTrue(data.get(bitten.getUUID()) != null && f.owner.getUUID().equals(data.get(bitten.getUUID()).owner()),
                        "A landed bite at 100 % did not infect for the owner");
                // never his tamed wolf (a friend by the core's relation)
                Wolf wolf = f.mob(EntityType.WOLF, f.at(-1.5D, 0.0D, 0.0D));
                wolf.tame(f.owner);
                bite(f, raptor, wolf);
                h.assertTrue(data.get(wolf.getUUID()) == null, "A bite infected a friend");
                // never a boss
                ScaryMonstersConfig.BOSS_ENTITIES.set(List.of("minecraft:pig"));
                var pig = f.mob(EntityType.PIG, f.at(0.0D, 0.0D, 1.5D));
                bite(f, raptor, pig);
                h.assertTrue(data.get(pig.getUUID()) == null, "A bite infected a boss");
                ScaryMonstersConfig.BOSS_ENTITIES.set(bosses);
                // never one infected already
                Cow infected = f.mob(EntityType.COW, f.at(0.0D, 0.0D, -1.5D));
                data.infect(infected.getUUID(), java.util.UUID.randomUUID(), 999);
                var before = data.get(infected.getUUID());
                bite(f, raptor, infected);
                h.assertTrue(data.get(infected.getUUID()).equals(before), "A bite infected a target infected already");
                // never another mod's large creature, as the virus
                @SuppressWarnings("unchecked")
                EntityType<Mob> turtles = (EntityType<Mob>) BuiltInRegistries.ENTITY_TYPE.get(
                        ResourceLocation.fromNamespaceAndPath("jojo_ripples", "coco_jumbo_turtle"));
                Mob turtle = f.mob(turtles, f.at(1.5D, 0.0D, 1.5D));
                maxHealth(turtle, 60.0F);
                bite(f, raptor, turtle);
                h.assertTrue(data.get(turtle.getUUID()) == null, "A bite infected another mod's large creature");
                // never one that is a dinosaur already (another owner's)
                ScaryDinosaurEntity other = ScaryInstinctGameTests.made(f, EntityType.COW, "utahraptor", f.at(3.0D, 0.0D, -3.0D));
                try {
                    other.setOwnerUuid(java.util.UUID.randomUUID());
                    bite(f, raptor, other);
                    h.assertTrue(data.get(other.getUUID()) == null, "A bite infected a dinosaur");
                } finally {
                    other.discard();
                }
                // at 0 %, or switched off, never
                ScaryMonstersConfig.BITE_MEDIUM.set(0.0D);
                Cow lucky = f.mob(EntityType.COW, f.at(-1.5D, 0.0D, 1.5D));
                bite(f, raptor, lucky);
                h.assertTrue(data.get(lucky.getUUID()) == null, "A bite at 0 % infected");
                ScaryMonstersConfig.BITE_MEDIUM.set(100.0D);
                ScaryMonstersConfig.BITE_INFECTION.set(false);
                Cow spared = f.mob(EntityType.COW, f.at(-1.5D, 0.0D, -1.5D));
                bite(f, raptor, spared);
                h.assertTrue(data.get(spared.getUUID()) == null, "A bite infected with bite infection off");
                LOGGER.info("R773_SCARY_M_BITE_PASS");
            }
            finally {
                ScaryMonstersConfig.BITE_MEDIUM.set(medium);
                ScaryMonstersConfig.BITE_CAP.set(cap);
                ScaryMonstersConfig.BITE_INFECTION.set(on);
                ScaryMonstersConfig.BOSS_ENTITIES.set(bosses);
                ScaryMonstersConfig.VIRUS_MODDED_LARGE.set(modded);
                ScaryMonstersConfig.VIRUS_LARGE_ALLOW.set(allow);
                f.close();
            }
            h.succeed();
        });
    }

    /** One landed bite, as the damage event hands it on. */
    private static void bite(Fixture f, ScaryDinosaurEntity dinosaur, LivingEntity target) {
        ScaryInfections.onBite(target, f.level.damageSources().mobAttack(dinosaur));
    }

    private static DinosaurKind kind(Rarity rarity, Double own) {
        return new DinosaurKind(DinosaurKinds.id("test_biter"), KindList.LIVING, Body.GROUND,
                Set.of(ScaryDinosaurType.SMALL, ScaryDinosaurType.MEDIUM, ScaryDinosaurType.LARGE),
                DinosaurKinds.id("dinosaur_test_biter"), EntityDimensions.scalable(1, 1), 1.0D, 1.0D, 1.0D, 0.0D, 1, false,
                Instinct.NONE, new Profile(Habitat.LAND, rarity, "", Set.of(), Map.of(), List.of(), List.of(), own));
    }

    private static void maxHealth(LivingEntity entity, float maximum) {
        entity.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maximum);
        entity.setHealth(maximum);
    }
}
