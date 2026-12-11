package rotp.addons.twoh;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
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

    private static LivingIncomingDamageEvent reduce(LivingEntity target, DamageSource source, float amount) {
        var event = new LivingIncomingDamageEvent(target, new DamageContainer(source, amount));
        TwohAuraArmor.protect(event);
        return event;
    }
}
