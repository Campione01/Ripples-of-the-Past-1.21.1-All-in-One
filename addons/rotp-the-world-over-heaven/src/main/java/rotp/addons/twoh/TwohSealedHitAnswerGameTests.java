package rotp.addons.twoh;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/**
 * UC-D41 (TW-BT4-2): the answer a Gold Experience Requiem user gives to a hit is his Return to Zero acting by itself.
 * Once TWOH has sealed that move on him, the core's hit answer exemptions let every hit, effect and lethal blow
 * through; unsealed, nothing changes. The first test asks the core's own question (is this victim exempt) with The
 * World's time stop as the registered zeroing move; the others use the real Requiem, at 2 maximum health as measured.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohSealedHitAnswerGameTests {
    private static final String BATCH = "twoh_sealed_hit_answer";
    private static final String GER = "geraddon";
    private static final String ZEROING = "geraddon:ger_stand/ger_return_to_zero";
    private static final int SPAWN_GRACE_WAIT = 70;

    private TwohSealedHitAnswerGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void ucd41SealedZeroingExemptsItsVictimFromHitAnswers(GameTestHelper helper) {
        ResourceLocation standId = ModStands.THE_WORLD.getId();
        ZeroingAbilities.register(standId, "time_stop");
        var level = helper.getLevel();
        var victim = joined(helper);
        var attacker = joined(helper);
        var bystander = joined(helper);
        try {
            PowerClass.STAND.attachGet(victim).setStand(ModStands.THE_WORLD.get());
            PowerClass.STAND.attachGet(attacker).setStand(ModStands.THE_WORLD.get());
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 1, 1);
            TwohTestIsolation.of(helper).allow(cow);
            var seal = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("seal_ability"));
            helper.assertTrue(seal != null, "UC-D41 the single-skill seal is missing");
            var blows = List.of(level.damageSources().mobAttack(cow), level.damageSources().playerAttack(attacker),
                    level.damageSources().generic());
            String zeroing = standId.withSuffix("/time_stop").toString();
            String other = standId.withSuffix("/ts_punch").toString();

            helper.assertValueEqual(exempt(victim, blows), List.of(), "UC-D41 blows the unsealed victim is exempt from");
            helper.assertTrue(LivingOverwriteHandlers.apply(victim, victim, seal, other, 0, null, 600),
                    "UC-D41 could not seal another move of the victim");
            helper.assertValueEqual(exempt(victim, blows), List.of(),
                    "UC-D41 blows the victim is exempt from with another move sealed");
            clear(victim);

            helper.assertTrue(LivingOverwriteHandlers.apply(attacker, attacker, seal, zeroing, 0, null, 600),
                    "UC-D41 could not seal the attacker's zeroing");
            helper.assertValueEqual(exempt(victim, blows), List.of(),
                    "UC-D41 blows the victim is exempt from with only its attacker's zeroing sealed");
            helper.assertValueEqual(exempt(attacker, blows), blows, "UC-D41 blows the sealed attacker is exempt from");
            clear(attacker);

            helper.assertTrue(LivingOverwriteHandlers.apply(victim, victim, seal, zeroing, 0, null, 600),
                    "UC-D41 could not seal the victim's zeroing");
            helper.assertTrue(StandOverwrites.isZeroingSealed(victim), "UC-D41 the seal did not reach the zeroing");
            helper.assertValueEqual(exempt(victim, blows), blows, "UC-D41 blows the sealed victim is exempt from");
            helper.assertValueEqual(exempt(attacker, blows), List.of(),
                    "UC-D41 blows the unsealed attacker is exempt from with only the victim sealed");
            helper.assertValueEqual(exempt(bystander, blows), List.of(),
                    "UC-D41 blows a player holding no Stand is exempt from");
            helper.assertValueEqual(exempt(cow, blows), List.of(), "UC-D41 blows a cow is exempt from");

            clear(victim);
            helper.assertTrue(!StandOverwrites.isZeroingSealed(victim), "UC-D41 the zeroing stayed sealed");
            helper.assertValueEqual(exempt(victim, blows), List.of(),
                    "UC-D41 blows the victim is exempt from once its seal is lifted");
            helper.assertValueEqual(exempt(bystander, blows), List.of(),
                    "UC-D41 blows a player holding no Stand is exempt from after the seal is lifted");
        } finally {
            clear(victim);
            clear(attacker);
            ZeroingAbilities.unregister(standId, "time_stop");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 160)
    public static void ucd41SealedReturnToZeroLetsHitsLandAndKillARequiemUser(GameTestHelper helper) {
        if (withoutGer(helper)) {
            return;
        }
        var user = requiem(helper);
        helper.runAfterDelay(SPAWN_GRACE_WAIT, () -> {
            var player = user.player();
            var power = user.power();
            assertPastSpawnGrace(helper, player);
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 1, 1);
            TwohTestIsolation.of(helper).allow(cow);
            var blow = helper.getLevel().damageSources().mobAttack(cow);
            seal(helper, player);
            helper.assertTrue(StandOverwrites.isZeroingSealed(player), "UC-D41 the seal did not reach Return to Zero");

            power.setStamina(power.getMaxStamina());
            float stamina = power.getStamina();
            helper.assertTrue(player.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0), cow)
                            && player.hasEffect(MobEffects.POISON),
                    "UC-D41 the poison of a creature was returned to zero although Return to Zero is sealed");
            player.removeEffect(MobEffects.POISON);
            float whole = player.getHealth();
            helper.assertTrue(hit(player, blow, 1) && player.getHealth() < whole && player.getHealth() > 0.0F,
                    "UC-D41 an ordinary hit was answered although Return to Zero is sealed, health "
                            + player.getHealth());
            helper.assertValueEqual(power.getStamina(), stamina, "UC-D41 stamina spent on a hit that was not answered");
            helper.assertTrue(hit(player, blow, 5) && player.isDeadOrDying(),
                    "UC-D41 a lethal hit was answered although Return to Zero is sealed, health " + player.getHealth());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 160)
    public static void ucd41ReturnToZeroAnswersHitsAgainOnceItsSealIsLifted(GameTestHelper helper) {
        if (withoutGer(helper)) {
            return;
        }
        var user = requiem(helper);
        helper.runAfterDelay(SPAWN_GRACE_WAIT, () -> {
            var player = user.player();
            var power = user.power();
            assertPastSpawnGrace(helper, player);
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 1, 1);
            TwohTestIsolation.of(helper).allow(cow);
            var blow = helper.getLevel().damageSources().mobAttack(cow);
            seal(helper, player);
            power.setStamina(power.getMaxStamina());
            float whole = player.getHealth();
            helper.assertTrue(hit(player, blow, 1) && player.getHealth() < whole && player.getHealth() > 0.0F,
                    "UC-D41 an ordinary hit was answered although Return to Zero is sealed, health "
                            + player.getHealth());
            float hurt = player.getHealth();

            clear(player);
            helper.assertTrue(!StandOverwrites.isZeroingSealed(player), "UC-D41 Return to Zero stayed sealed");
            power.setStamina(power.getMaxStamina());
            float stamina = power.getStamina();
            helper.assertTrue(!hit(player, blow, 1) && player.getHealth() == hurt,
                    "UC-D41 an ordinary hit landed once the seal was lifted, health " + player.getHealth());
            helper.assertTrue(power.getStamina() < stamina, "UC-D41 the hit was stopped without the user's Return to Zero");
            helper.assertTrue(!hit(player, blow, 5) && !player.isDeadOrDying() && player.getHealth() == hurt,
                    "UC-D41 a lethal hit landed once the seal was lifted, health " + player.getHealth());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 160)
    public static void ucd41UnsealedRequiemUserStillAnswersHitsToZero(GameTestHelper helper) {
        if (withoutGer(helper)) {
            return;
        }
        var user = requiem(helper);
        helper.runAfterDelay(SPAWN_GRACE_WAIT, () -> {
            var player = user.player();
            var power = user.power();
            assertPastSpawnGrace(helper, player);
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 1, 1);
            TwohTestIsolation.of(helper).allow(cow);
            var blow = helper.getLevel().damageSources().mobAttack(cow);
            helper.assertTrue(!StandOverwrites.isZeroingSealed(player), "UC-D41 Return to Zero is sealed on a new user");

            power.setStamina(power.getMaxStamina());
            float stamina = power.getStamina();
            helper.assertTrue(!hit(player, blow, 1) && player.getHealth() == 2.0F,
                    "UC-D41 an ordinary hit landed on an unsealed user, health " + player.getHealth());
            helper.assertTrue(power.getStamina() < stamina, "UC-D41 the hit was stopped without the user's Return to Zero");
            helper.assertTrue(!hit(player, blow, 5) && !player.isDeadOrDying() && player.getHealth() == 2.0F,
                    "UC-D41 a lethal hit landed on an unsealed user, health " + player.getHealth());
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(!player.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0), cow)
                            && !player.hasEffect(MobEffects.POISON),
                    "UC-D41 the poison of a creature took hold of an unsealed user");
            helper.succeed();
        });
    }

    record Requiem(TwohMockPlayer player, StandPower power) {}

    static boolean withoutGer(GameTestHelper helper) {
        if (ModList.get().isLoaded(GER)) {
            return false;
        }
        helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requireGer"), "UC-D41 needs geraddon in this run");
        helper.succeed();
        return true;
    }

    private static TwohMockPlayer joined(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        helper.getLevel().addNewPlayer(player);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    static Requiem requiem(GameTestHelper helper) {
        var type = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath(GER, "ger_stand"));
        helper.assertTrue(type != null, "UC-D41 the GER Stand is not registered");
        var player = joined(helper);
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(2.0);
        player.setHealth(2.0F);
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        power.skipProgression();
        helper.assertTrue(type.summon(player, power), "UC-D41 could not summon GER");
        return new Requiem(player, power);
    }

    private static void assertPastSpawnGrace(GameTestHelper helper, ServerPlayer player) {
        helper.assertTrue(player.tickCount > 60, "UC-D41 the player is still in its spawn grace, tick " + player.tickCount);
    }

    private static void seal(GameTestHelper helper, ServerPlayer player) {
        var seal = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("seal_ability"));
        helper.assertTrue(seal != null && LivingOverwriteHandlers.apply(player, player, seal, ZEROING, 0, null, 600),
                "UC-D41 could not seal Return to Zero of the Requiem user");
    }

    private static void clear(LivingEntity user) {
        for (var record : List.copyOf(OverwriteStates.records(user))) {
            OverwriteStates.restore(user, record.id());
        }
    }

    private static boolean hit(ServerPlayer player, DamageSource source, float amount) {
        player.invulnerableTime = 0;
        return player.hurt(source, amount);
    }

    private static List<DamageSource> exempt(LivingEntity victim, List<DamageSource> blows) {
        return blows.stream().filter(blow -> HitAnswerExemptions.isExempt(victim, blow)).toList();
    }
}
