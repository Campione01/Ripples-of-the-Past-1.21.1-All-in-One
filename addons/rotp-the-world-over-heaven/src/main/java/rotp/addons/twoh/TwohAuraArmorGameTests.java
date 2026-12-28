package rotp.addons.twoh;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohAuraArmorGameTests {
    private TwohAuraArmorGameTests() {}

    @GameTest(template = "empty", batch = "twoh_aura")
    public static void o34AuraArmorBlocksAndScalesOnlyOnce(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(player, power), "TWOH fixture failed");
        var stand = power.getSummonedStandEntity();
        var generic = player.damageSources().generic();
        helper.assertTrue(reduce(player, generic, 34).isCanceled() && reduce(stand, generic, 34).isCanceled(),
                "Aura must fully block non-Stand damage on body and Stand below the threshold");
        var boundary = reduce(player, generic, 35);
        helper.assertTrue(!boundary.isCanceled() && boundary.getAmount() == 28,
                "Threshold must be strict and surviving hits multiply by 0.8");
        var standAttack = DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_ATTACK, stand, player);
        var standHit = reduce(stand, standAttack, 20);
        helper.assertTrue(!standHit.isCanceled() && standHit.getAmount() == 16,
                "Aura must reduce rather than block Stand damage outside the realm");
        var link = reduce(player, new StandLinkDamageSource(helper.getLevel(), stand, standAttack), standHit.getAmount());
        helper.assertTrue(!link.isCanceled() && link.getAmount() == 16, "The linked hit must not be resisted twice");
        var voidHit = reduce(player, player.damageSources().fellOutOfWorld(), 35);
        helper.assertTrue(!voidHit.isCanceled() && voidHit.getAmount() == 35, "Aura must never protect against the void");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_aura")
    public static void o34AuraArmorMultipliesWithResistance(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(player, power), "TWOH fixture failed");
        try {
            player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            for (int tick = 0; tick < 60; tick++) {
                player.tick();
            }
            player.setHealth(100);
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200));
            helper.assertTrue(player.hurt(player.damageSources().generic(), 40)
                    && Math.abs(player.getHealth() - 74.4F) < 1.0E-3,
                    "Aura Armor and Resistance I must multiply a 40 point hit to 25.6 damage");
        } finally {
            var stand = power.getSummonedStandEntity();
            if (stand != null) {
                stand.discard();
            }
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_midnight_exit", skyAccess = true)
    public static void sunlightBurnsAfterLeavingMidnightInTheSameSession(GameTestHelper helper) {
        var level = helper.getLevel();
        long day = level.getDayTime();
        float rain = level.getRainLevel(1), thunder = level.getThunderLevel(1);
        var author = new TwohMockPlayer(helper);
        var host = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(host);
        var center = helper.absolutePos(BlockPos.ZERO).above(20);
        var outside = center.east(21);
        level.getChunkAt(outside);
        try {
            level.setDayTime(6000);
            level.setRainLevel(0);
            level.setThunderLevel(0);
            level.updateSkyBrightness();
            for (int i = 0; i < 60; i++) host.tick();
            host.setGameMode(GameType.SURVIVAL);
            host.setPos(center.getCenter());
            author.setPos(center.getCenter());
            PowerClass.STAND.attachGet(author).setStand(type);
            TwohCorpsePartIdsGameTests.publishHeldParts(author, TwohCorpsePartIdsGameTests.FULL_CORPSE);
            TwohSoulEnergy.set(author, 5000);
            var midnight = TwohWorldRules.cast(author, new TwohWorldRules.Request(
                    TheWorldOverHeavenAddon.id("environment_time"), "midnight", Scope.AREA, Form.HELD, 16));
            helper.assertTrue(midnight.success() && midnight.zone() != null, "Could not establish local midnight");
            try {
                power.setStand(type);
                PowerClass.PLAYER_POWER.attachGet(host).setPowerType(ModPlayerPowers.VAMPIRISM.get());
                helper.assertTrue(SunWeakness.hasSunWeakness(host) && SunWeakness.isSunny(level)
                                && !SunWeakness.isSunny(level, host), "Local midnight must shield an exposed vampire");
                SunWeakness.tickSunBurn(host, level);
                helper.assertFalse(host.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN), "Burned inside midnight");
                host.setPos(outside.getCenter());
                helper.assertTrue(!power.isSummoned() && WorldRuleEnvironment.localTimeForSunburn(host) == null,
                        "Leaving the area must immediately restore native daylight");
                assertSunBurn(helper, host, "recalled");
                helper.assertTrue(type.summon(host, power), "Could not summon TWOH outside midnight");
                assertSunBurn(helper, host, "summoned");
            } finally {
                TwohWorldRules.stop(author, midnight.zone().id());
            }
        } finally {
            if (power.isSummoned()) type.forceUnsummon(host, power);
            level.setDayTime(day);
            level.setRainLevel(rain);
            level.setThunderLevel(thunder);
            level.updateSkyBrightness();
        }
        helper.succeed();
    }

    private static void assertSunBurn(GameTestHelper helper, TwohMockPlayer host, String phase) {
        host.invulnerableTime = 0;
        host.removeEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
        float health = host.getHealth();
        helper.assertTrue(SunWeakness.isSunny(host.level(), host), "Expected open sky with TWOH " + phase);
        SunWeakness.tickSunBurn(host, host.level());
        helper.assertTrue(host.getHealth() == health - SunWeakness.SUN_DAMAGE
                        && host.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
                "No natural UV hit and burn after leaving midnight with TWOH " + phase);
    }

    private static LivingIncomingDamageEvent reduce(LivingEntity target, DamageSource source, float amount) {
        var event = new LivingIncomingDamageEvent(target, new DamageContainer(source, amount));
        TwohAuraArmor.protect(event);
        return event;
    }
}
