package rotp.addons.kingcrimson.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

/** Owner #856: whoever erases time is out of the reach of every foreign power, not only of hits and effects. */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseWardGameTests {
    private static final int BEGIN_TICKS = 8;

    private KingCrimsonEraseWardGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ward_grab")
    public static void nothingTakesHoldOfAnEraser(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(13, 6);
        ServerPlayer player = fixture.player("kc-ward-grab", 1.5D, 2.0D, 1.5D);
        fixture.kingCrimson(player, 4);
        Husk husk = EntityType.HUSK.create(helper.getLevel());
        husk.setNoAi(true);
        husk.setPos(player.position().add(3.0D, 0.0D, 0.0D));
        fixture.onClose(husk::discard);
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            helper.assertTrue(helper.getLevel().addFreshEntity(husk) && grabs(husk, player),
                    "Setup: with no erase the grab takes");
            husk.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null);
            helper.assertTrue(fixture.startFullErase(player).isActionSuccess, "Setup: Time Erase did not start");
        }));
        helper.runAfterDelay(2 + BEGIN_TICKS, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(player), "Setup: the held key began no erase");
            helper.assertTrue(!grabs(husk, player), "A grab took hold of whoever erases time");
            fixture.succeed();
        }));
    }

    private static boolean grabs(Husk grabber, LivingEntity target) {
        grabber.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(target);
        return LivingComponentGrab.getEntityGrabbing(target) == grabber;
    }
}
