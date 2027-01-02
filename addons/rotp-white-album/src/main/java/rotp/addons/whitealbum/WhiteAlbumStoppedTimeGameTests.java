package rotp.addons.whitealbum;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** Owner, 2026-12-31: the suit freezes nobody back while a stop of time holds its wearer. */
@GameTestHolder(WhiteAlbumAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhiteAlbumStoppedTimeGameTests {
    private WhiteAlbumStoppedTimeGameTests() {}

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_still_suit")
    public static void aFrozenSuitFreezesNobodyBack(GameTestHelper helper) {
        Zombie wearer = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        Zombie striker = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 1);
        striker.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
        StandPower power = PowerClass.STAND.attachGet(wearer);
        GameTestTimeStops.Held stop = null;
        try {
            power.setStand(WhiteAlbumAddon.WHITE_ALBUM.get());
            helper.assertTrue(WhiteAlbumAddon.WHITE_ALBUM.get().summon(wearer, power) && WhiteAlbumAddon.controller(wearer) != null,
                    "Fixture: the suit is not on");
            stop = GameTestTimeStops.hold(helper, wearer.chunkPosition(), 3, 200);
            helper.assertTrue(StoppedTime.holds(wearer) && StoppedTime.movesIn(striker), "Fixture: the stop holds the wrong ones");

            striker.doHurtTarget(wearer);
            helper.assertFalse(striker.hasEffect(ModStatusEffects.FREEZE), "The frozen wearer's suit froze whoever struck it");

            stop.release();
            wearer.invulnerableTime = 0;
            striker.doHurtTarget(wearer);
            helper.assertTrue(striker.hasEffect(ModStatusEffects.FREEZE), "The suit froze nobody back as time resumed");
        }
        finally {
            if (stop != null) {
                stop.release();
            }
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(wearer, power);
            }
            striker.discard();
            wearer.discard();
        }
        helper.succeed();
    }
}
