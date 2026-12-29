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

/** The old one-in-ten roll must change neither an ordinary hit nor a Float.MAX_VALUE killing blow (UC-D28). */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseBonusGameTests {
    private D4CCorpseBonusGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_bonus_killing_blow")
    public static void theCorpseAddsNoDamageEvenOnTheOldBonusRoll(GameTestHelper helper) {
        ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "d4c-bonus-holder", new Vec3(1.5D, 2.0D, 1.5D));
        holder.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        holder.doTick();
        helper.assertTrue(holder.hasEffect(D4CAddon.SAINTS_CORPSE), "The attacker must hold the complete corpse");
        Cow struck = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 2, 1));
        Cow killed = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 2, 3));
        float before = struck.getHealth();
        primeOldBonusRoll(holder);
        struck.hurt(holder.damageSources().playerAttack(holder), 2.0F);
        float after = struck.getHealth();
        primeOldBonusRoll(holder);
        killed.hurt(holder.damageSources().playerAttack(holder), Float.MAX_VALUE);
        float health = killed.getHealth();
        boolean dead = killed.isDeadOrDying();
        holder.discard();
        helper.assertTrue(after == before - 2.0F,
                "The holder's hit of 2 changed on the old bonus roll: " + before + " to " + after);
        helper.assertTrue(Float.isFinite(health) && dead,
                "UC-D28: the holder's killing blow left health " + health + ", dead " + dead);
        helper.succeed();
    }

    private static void primeOldBonusRoll(ServerPlayer holder) {
        long seed = 0L;
        while (RandomSource.create(seed).nextFloat() >= 0.1F) {
            seed++;
        }
        holder.getRandom().setSeed(seed);
    }
}
