package rotp.addons.twoh;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.api.soul.SoulAscensionQuery;
import rotp.core.api.soul.SoulAscensionSuppressionProviders;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.util.functions.DamageUtil;

/**
 * A soul killed or plundered by The World Over Heaven does not appear at all: no soul rises from a death by its Stand,
 * its user or its own damage types, from a death while its erosion holds the victim, or from a sinner whose soul a DIO
 * diary harvests. Other deaths still let the soul rise.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohSoulPlunderGameTests {
    private static final String BATCH = "twoh_soul_plunder";
    private static final List<String> DAMAGE_TYPES = List.of("heaven_true", "execute", "erosion", "lightning_strike",
            "whirlwind", "wind_pressure", "black_hole", "black_hole_burst", "overwrite", "harm", "erase",
            "form_destroyed");

    private TwohSoulPlunderGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void everyTwohDamageTypeTakesTheSoul(GameTestHelper helper) {
        var types = helper.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        for (String path : DAMAGE_TYPES) {
            var key = twohType(path);
            var holder = types.getHolder(key);
            helper.assertTrue(holder.isPresent(), "Fixture: no TWOH damage type " + key.location());
            helper.assertTrue(holder.get().is(SoulAscensionSuppressionProviders.DAMAGE_TAG),
                    key.location() + " is not in #jojo_ripples:suppresses_soul_ascension; a death by it lets a"
                            + " soul rise");
        }
        long ours = types.getTag(SoulAscensionSuppressionProviders.DAMAGE_TAG).stream()
                .flatMap(tag -> tag.stream())
                .filter(type -> type.unwrapKey().map(key -> key.location().getNamespace().equals(
                        TheWorldOverHeavenAddon.MOD_ID)).orElse(false))
                .count();
        helper.assertTrue(ours == DAMAGE_TYPES.size(), "The soul suppression tag holds " + ours
                + " TWOH damage types, expected its " + DAMAGE_TYPES.size());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void twohKillsLeaveNoSoulWhileOtherKillsLetItRise(GameTestHelper helper) {
        var owner = twoh(helper);
        var power = StandPower.get(owner);
        helper.assertTrue(power.getPowerType().summon(owner, power), "Fixture: the TWOH Stand did not summon");
        StandEntity stand = power.getSummonedStandEntity();
        var level = helper.getLevel();

        var punched = victim(helper, 1);
        dies(punched, standHit(stand));
        expectSouls(helper, punched, 0, "a punch of The World Over Heaven");

        var hit = victim(helper, 2);
        dies(hit, owner.damageSources().playerAttack(owner));
        expectSouls(helper, hit, 0, "a hit of its user");

        var blown = victim(helper, 3);
        dies(blown, DamageUtil.make(level, twohType("whirlwind")));
        expectSouls(helper, blown, 0, "its whirlwind with no attacker known, only its damage type");

        var other = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(other).setStand(ModStands.STAR_PLATINUM.get());
        var ordinary = victim(helper, 4);
        dies(ordinary, other.damageSources().playerAttack(other));
        expectSouls(helper, ordinary, 1, "an ordinary Stand user's hit");
        helper.succeed();
    }

    // erosion takes the soul exactly when its death records it for the eroder: a link that ran out, or one already
    // credited, lets the golden soul rise
    @GameTest(template = "empty", batch = BATCH)
    public static void erosionPlundersTheSoulOfItsVictim(GameTestHelper helper) {
        var caster = twoh(helper);
        var cow = cow(helper, 1);
        DamageSource fall = cow.damageSources().fall();
        helper.assertFalse(plunders(cow, fall), "A fall of an uneroded cow took its soul");
        TwohErosion.apply(caster, cow, null);
        long now = helper.getLevel().getGameTime();
        int left = TwohErosion.erodedRemainingTicks(cow);
        helper.assertTrue(left > 0 && left < Integer.MAX_VALUE, "Fixture: erosion did not take hold for a time");
        helper.assertTrue(plunders(cow, fall), "A death of an eroded victim, here by a fall, left its soul to rise");
        helper.assertTrue(TwohErosion.plundersSoul(cow, now + left) && !TwohErosion.plundersSoul(cow, now + left + 1),
                "Erosion that runs out at tick " + (now + left) + " takes the soul then: "
                        + TwohErosion.plundersSoul(cow, now + left) + ", and a tick later: "
                        + TwohErosion.plundersSoul(cow, now + left + 1) + "; expected true, then false");
        DamageSource pulse = TwohTrueDamage.erosion(helper.getLevel(), caster.getUUID(), caster.getScoreboardName(),
                caster, 1.0F);
        helper.assertTrue(plunders(cow, pulse) && pulse.is(SoulAscensionSuppressionProviders.DAMAGE_TAG),
                "An erosion pulse did not take the soul");

        // a death already credited to the eroder (the victim came back) gives no soul again
        helper.assertTrue(TwohErosion.finishDeath(new LivingDeathEvent(cow, fall), false),
                "Fixture: the eroded death was not recorded");
        helper.assertFalse(plunders(cow, fall) || TwohErosion.plundersSoul(cow),
                "A cow whose eroded death was already credited lost its next soul too");

        var cured = cow(helper, 2);
        TwohErosion.apply(caster, cured, null);
        helper.assertTrue(plunders(cured, fall), "Fixture: the second cow's erosion did not take hold");
        cured.removeEffect(TwohErosion.ERODED);
        helper.assertFalse(plunders(cured, fall), "The soul of a cow whose erosion was cured was still taken");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void diaryHarvestTakesTheSinnersSoul(GameTestHelper helper) {
        var holder = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(holder).setStand(ModStands.THE_WORLD.get());
        ItemStack diary = TwohItems.DIO_DIARY.toStack();
        holder.getInventory().setItem(9, diary);
        DamageSource hit = holder.damageSources().playerAttack(holder);
        Pillager sinner = EntityType.PILLAGER.create(helper.getLevel());
        helper.assertTrue(sinner != null, "Fixture: could not create the pillager");

        var vessel = SinnerVessels.harvestingVessel(sinner, hit);
        helper.assertTrue(vessel.equals(Optional.of(TheWorldOverHeavenAddon.id("dio_diary"))),
                "The diary's vessel is not the one that would take the sinner: " + vessel);
        helper.assertTrue(plunders(sinner, hit), "A sinner whose soul the diary takes left a soul to rise");
        helper.assertTrue(SinnerSoulLedger.effective(diary) == 0, "Asking about the soul credited the diary");
        helper.assertFalse(plunders(cow(helper, 1), hit),
                "A cow, no sinner, killed by the diary's holder lost its soul");

        var kind = SinnerQuotas.kindOf(sinner.getType()).orElseThrow();
        SinnerSoulLedger.setKind(diary, kind.id(), kind.count());
        helper.assertFalse(plunders(sinner, hit), "A sinner the diary has no room for lost its soul");
        SinnerSoulLedger.addWildcard(diary, SinnerQuotas.current().total());
        helper.assertFalse(plunders(sinner, hit), "A sinner killed with a full diary lost its soul");
        helper.succeed();
    }

    // switched off, The World Over Heaven credits no kill and takes no soul by it, while a diary still harvests sinners
    @GameTest(template = "empty", batch = BATCH)
    public static void switchedOffTwohTakesOnlyHarvestedSouls(GameTestHelper helper) {
        var owner = twoh(helper);
        var holder = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(holder).setStand(ModStands.THE_WORLD.get());
        holder.getInventory().setItem(9, TwohItems.DIO_DIARY.toStack());
        Pillager sinner = EntityType.PILLAGER.create(helper.getLevel());
        helper.assertTrue(sinner != null, "Fixture: could not create the pillager");
        var cow = cow(helper, 1);
        boolean enabled = TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.get();
        try {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
            helper.assertFalse(plunders(cow, owner.damageSources().playerAttack(owner)),
                    "A switched off The World Over Heaven still took the soul of its kill");
            helper.assertTrue(plunders(sinner, holder.damageSources().playerAttack(holder)),
                    "With The World Over Heaven switched off, a sinner the diary harvests left a soul to rise");
        }
        finally {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(enabled);
        }
        helper.succeed();
    }

    private static boolean plunders(LivingEntity victim, DamageSource source) {
        return SoulAscensionSuppressionProviders.isSuppressed(
                new SoulAscensionQuery(victim, StandPower.get(victim), source, null));
    }

    private static TwohMockPlayer twoh(GameTestHelper helper) {
        var owner = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        PowerClass.STAND.attachGet(owner).setStand(TheWorldOverHeavenAddon.TWOH.get());
        return owner;
    }

    // a Stand user whose soul can ascend
    private static ServerPlayer victim(GameTestHelper helper, int x) {
        var victim = new TwohMockPlayer(helper);
        victim.setPos(helper.absoluteVec(new Vec3(x + 0.5, 2.0, 3.5)));
        StandPower power = PowerClass.STAND.attachGet(victim);
        power.setStand(ModStands.STAR_PLATINUM.get());
        power.setResolveLevel(1);
        helper.assertTrue(power.canSpawnSoulOnDeath(), "Fixture: the victim's soul cannot spawn");
        cleanup(helper, () -> {
            souls(helper, victim).forEach(SoulEntity::discard);
            // the Stand disc a death may drop
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, victim.getBoundingBox().inflate(4.0D))
                    .forEach(ItemEntity::discard);
        });
        return victim;
    }

    private static Cow cow(GameTestHelper helper, int x) {
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(x, 2, 1));
        cleanup(helper, cow::discard);
        return cow;
    }

    private static DamageSource standHit(StandEntity stand) {
        var source = DamageUtil.make(stand.level(), ModDamageTypes.STAND_ATTACK, stand);
        ((DamageSourceModified) source).jojo_ripples$setStandPower(StandPower.get(stand.getUser()));
        return source;
    }

    // the death as the game posts it: the core spawns the soul first, TWOH credits it last
    private static void dies(ServerPlayer victim, DamageSource source) {
        victim.setHealth(0.0F);
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(victim, source));
    }

    private static void expectSouls(GameTestHelper helper, ServerPlayer victim, int expected, String death) {
        int souls = souls(helper, victim).size();
        helper.assertTrue(souls == expected,
                "A death by " + death + " spawned " + souls + " souls, expected " + expected);
    }

    private static List<SoulEntity> souls(GameTestHelper helper, LivingEntity origin) {
        return helper.getLevel().getEntitiesOfClass(SoulEntity.class, origin.getBoundingBox().inflate(16.0D),
                soul -> soul.isAlive() && soul.getOriginEntity() == origin);
    }

    private static void cleanup(GameTestHelper helper, Runnable action) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { action.run(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { action.run(); }
            @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }

    private static ResourceKey<DamageType> twohType(String path) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id(path));
    }
}
