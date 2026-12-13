package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.interplay.*;
import rotp.core.core.JojoMod;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InterplayFieldGameTests {
    @GameTest(template = "empty")
    public static void rainHasLocalBoundsAndLifetime(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(1, 1, 1));
        Vec3 base = Vec3.atBottomCenterOf(p);
        for (int i = 0; i < 50; i++) {
            var owner = EntityType.COW.create(level);
            Interplay.field(owner, base.add(32 * i, 0, 0), 3, Element.WATER, 3, 4);
        }
        h.assertTrue(Interplay.fieldAt(level, p.east(3).above(3), Element.WATER), "rain edge");
        h.assertTrue(!Interplay.fieldAt(level, p.east(4), Element.WATER)
                && !Interplay.fieldAt(level, p.below(), Element.WATER)
                && !Interplay.fieldAt(level, p.above(4), Element.WATER), "outside the cylinder");
        var second = EntityType.COW.create(level);
        Interplay.field(second, base, 2, Element.WATER, 20);
        Interplay.field(second, base.add(-20, 0, 0), 2, Element.WATER, 20);
        h.assertTrue(Interplay.fieldAt(level, p.west(20), Element.WATER), "moved source");
        Interplay.clearField(second, Element.WATER);
        h.assertTrue(!Interplay.fieldAt(level, p.west(20), Element.WATER)
                && Interplay.fieldAt(level, p, Element.WATER), "cleared the wrong source");
        h.runAfterDelay(4, () -> {
            h.assertTrue(!Interplay.fieldAt(level, p, Element.WATER), "expired rain");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "interplay_charge")
    public static void switchingOffStopsNewTriggersOnly(GameTestHelper h) {
        var entity = EntityType.COW.create(h.getLevel());
        var setting = InterplayConfig.switchFor("rapier_block");
        boolean original = setting.get();
        Interplay.charge(entity, Element.COLD, 2, 3, entity.getUUID());
        try {
            setting.set(false);
            h.assertTrue(!InterplayRules.trigger(JojoMod.resLoc("rapier_block"), Element.FIRE,
                    entity, null, entity.blockPosition(), () -> h.fail("disabled rule")), "rule still active");
            h.assertTrue(Interplay.strength(entity, Element.COLD) == 2
                    && Interplay.elementsOf(entity).contains(Element.COLD), "charge lost");
        }
        finally {
            setting.set(original);
        }
        h.runAfterDelay(4, () -> {
            h.assertTrue(!Interplay.elementsOf(entity).contains(Element.COLD), "charge outlived duration");
            h.succeed();
        });
    }
}
