package rotp.addons.twoh.overwrite;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohCorpsePartIdsGameTests;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.stand.StandOverwrites.Operation;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DeadBearersGameTests {
    private DeadBearersGameTests() {}

    @GameTest(template = "empty", batch = "twoh_dead_bearers")
    public static void onlyWhatWasWrittenOnADeadCreatureEndsWithTheServer(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var author = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        if (TwohCorpseLimits.restrictionsEnabled()) {
            TwohCorpsePartIdsGameTests.publishHeldParts(author, TwohCorpsePartIdsGameTests.FULL_CORPSE);
        }
        var dead = sealed(helper, author, 1);
        var away = sealed(helper, author, 3);
        dead.remove(Entity.RemovalReason.KILLED);
        away.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        try {
            helper.assertTrue(StandOverwrites.knows(server, dead.getUUID()), "A death within the session ended its record already");
            DeadBearers.endAll(server);
            helper.assertTrue(!StandOverwrites.knows(server, dead.getUUID()), "The dead creature's record stays for good");
            helper.assertTrue(StandOverwrites.knows(server, away.getUUID()), "The record of a creature that is only away has ended");
        } finally {
            StandOverwrites.forget(server, away.getUUID());
        }
        helper.succeed();
    }

    private static LivingEntity sealed(GameTestHelper helper, TwohMockPlayer author, int x) {
        var pig = helper.spawn(EntityType.PIG, new BlockPos(x, 1, 1));
        PowerClass.STAND.attachGet(pig).setStand(ModStands.THE_WORLD.get());
        var target = StandOverwrites.target(pig, ModStands.THE_WORLD.getId());
        helper.assertTrue(target != null && StandOverwrites.apply(author, target, Operation.SEAL_ALL, 0, 0, 1, Optional.empty()),
                "Could not seal the Stand of a pig");
        return pig;
    }
}
