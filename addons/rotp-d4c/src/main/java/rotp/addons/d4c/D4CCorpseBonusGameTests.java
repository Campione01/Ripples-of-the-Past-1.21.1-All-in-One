package rotp.addons.d4c;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * UC-D28: the corpse holder's one hit in ten deals half as much again. A killing blow in his name is Float.MAX_VALUE
 * (the core's fated death, a held Bites the Dust death), and half as much again of that is Infinity, which the game's
 * armour step turns into NaN health: the struck one then neither lives nor dies.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseBonusGameTests {
    private D4CCorpseBonusGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_bonus_killing_blow")
    public static void theBonusLeavesAKillingBlowANumber(GameTestHelper helper) {
        ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "d4c-bonus-holder", new Vec3(1.5D, 2.0D, 1.5D));
        holder.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        Cow struck = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 2, 1));
        Cow killed = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 2, 3));
        float before = struck.getHealth();
        nextHitHasTheBonus(holder);
        struck.hurt(holder.damageSources().playerAttack(holder), 2.0F);
        float afterBonus = struck.getHealth();
        nextHitHasTheBonus(holder);
        killed.hurt(holder.damageSources().playerAttack(holder), Float.MAX_VALUE);
        float health = killed.getHealth();
        boolean dead = killed.isDeadOrDying();
        holder.discard();
        helper.assertTrue(afterBonus == before - 3.0F,
                "Setup: the holder's hit of 2 did not deal 3: " + before + " to " + afterBonus);
        helper.assertTrue(Float.isFinite(health) && dead,
                "UC-D28: the holder's killing blow left health " + health + ", dead " + dead);
        helper.succeed();
    }

    // the roll for the bonus is the holder's own next random float under 0.1
    private static void nextHitHasTheBonus(ServerPlayer holder) {
        long seed = 0L;
        while (RandomSource.create(seed).nextFloat() >= 0.1F) {
            seed++;
        }
        holder.getRandom().setSeed(seed);
    }
}
