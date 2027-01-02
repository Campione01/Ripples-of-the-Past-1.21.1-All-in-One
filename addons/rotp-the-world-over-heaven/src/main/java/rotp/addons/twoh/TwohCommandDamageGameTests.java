package rotp.addons.twoh;

import java.io.IOException;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/**
 * H1-D33 (12-03, first filed as H1-D32): with The World Over Heaven summoned the aura armor blocked
 * `/damage @s 1 minecraft:generic`, which looked like an immunity left by the realm (the cast realm brings the Stand back
 * summoned; a vanilla dimension change puts it away). Design 9.6: the aura cannot stop the void, commands, or what the
 * core marks as ignoring defence. The command's damage now passes outside the realm, after a return from it, and inside
 * it, where an ordinary hit below 35 is still blocked. Since R778 that is so for his own commands alone: those of others do
 * not reach him at all (TwohOwnCommandGameTests).
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCommandDamageGameTests {
    private TwohCommandDamageGameTests() {}

    @GameTest(template = "empty", batch = "twoh_d32_command_damage", timeoutTicks = 100)
    public static void d32DamageCommandHurtsATwohUserWithItsStandOut(GameTestHelper helper) {
        var player = twohUser(helper);
        helper.assertTrue(!player.hurt(player.damageSources().generic(), 1), "D32_AURA_NO_LONGER_BLOCKS_A_SMALL_HIT");
        damageCommand(helper, player, 1, "D32_OUTSIDE");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_d32_command_damage", timeoutTicks = 100)
    public static void d32DamageCommandHurtsAfterTheRealmAndInsideIt(GameTestHelper helper) throws IOException {
        var heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var player = twohUser(helper);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 60) && player.level() == heaven, "D32_SEND");
        helper.runAfterDelay(2, () -> {
            // a real client acknowledges the transfer's teleport at once; the mock never does (vanilla's
            // changing-dimension invulnerability would answer for the aura otherwise)
            player.hasChangedDimension();
            damageCommand(helper, player, 1, "D32_IN_THE_REALM");
            var hit = new LivingIncomingDamageEvent(player, new DamageContainer(player.damageSources().generic(), 10));
            TwohAuraArmor.protect(hit);
            helper.assertTrue(hit.isCanceled(), "D32_REALM_AURA_STOPPED_BLOCKING");
            helper.assertTrue(RealmService.back(player) && player.level() == helper.getLevel(), "D32_BACK");
            player.hasChangedDimension();
            damageCommand(helper, player, 1, "D32_AFTER_THE_REALM");
            helper.succeed();
        });
    }

    private static TwohMockPlayer twohUser(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        player.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        player.setNoGravity(true);
        helper.getLevel().addNewPlayer(player);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(player, power), "D32 could not summon TWOH");
        // past the joining player's spawn invulnerability
        for (int tick = 0; tick < 60; tick++) player.tick();
        player.setHealth(player.getMaxHealth());
        return player;
    }

    /** `/damage @s <amount> minecraft:generic`, sent by the player himself; he loses exactly that much. */
    private static void damageCommand(GameTestHelper helper, ServerPlayer player, int amount, String where) {
        player.invulnerableTime = 0;
        float before = player.getHealth();
        player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4),
                "damage @s " + amount + " minecraft:generic");
        helper.assertTrue(Math.abs(before - amount - player.getHealth()) < 1.0E-4,
                where + "_COMMAND_DAMAGE_BLOCKED " + before + " -> " + player.getHealth());
    }
}
