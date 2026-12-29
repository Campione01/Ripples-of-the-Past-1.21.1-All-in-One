package rotp.addons.gratefuldead.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.service.AgingDamage;

@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AgingDamageGameTests {
    private AgingDamageGameTests() {}

    @GameTest(template = "empty", batch = "gd_aging_damage")
    public static void oldAgeHurtsWithoutThrowingItsVictimAbout(GameTestHelper helper) {
        var victim = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 1));
        float before = victim.getHealth();
        AgingDamage.hurt(victim, 1, null);
        helper.assertTrue(victim.getHealth() < before, "Setup: the cow took no harm");
        helper.assertValueEqual(victim.getDeltaMovement().horizontalDistance(), 0.0,
                "The speed old age gave its victim: 1.16 knocked nobody back without an attacker");
        helper.succeed();
    }
}
