package rotp.core.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModItems;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VariationKnifeGameTests {
    private VariationKnifeGameTests() {}

    @GameTest(template = "empty")
    public static void reportedVariationThrowsOneKnife(GameTestHelper helper) {
        checkThrow(helper, false, true, 1);
    }

    @GameTest(template = "empty")
    public static void reportedReleaseIgnoresPlainSneak(GameTestHelper helper) {
        checkThrow(helper, true, false, 5);
    }

    @GameTest(template = "empty")
    public static void absentReportFallsBackToSneak(GameTestHelper helper) {
        checkThrow(helper, true, null, 1);
    }

    private static void checkThrow(GameTestHelper helper, boolean sneaking, Boolean reported, int expected) {
        var level = helper.getLevel();
        var user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "KnifeVariation"));
        Vec3 pos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 1, 1)));
        user.moveTo(pos.x, pos.y, pos.z);
        user.getAbilities().instabuild = false;
        var hand = InteractionHand.MAIN_HAND;
        var stack = new ItemStack(ModItems.KNIFE.get(), 5);
        user.setItemInHand(hand, stack);
        user.setShiftKeyDown(sneaking);
        if (reported != null) {
            StandManualInput.setServerVariationKey(user, reported);
        }
        try {
            ModItems.KNIFE.get().use(level, user, hand);
            int thrown = 5 - stack.getCount();
            helper.assertTrue(thrown == expected, "Expected " + expected + " knives, threw " + thrown
                    + " with sneak=" + sneaking + " and Variation report=" + reported);
        }
        finally {
            StandManualInput.clear(user);
            for (var knife : level.getEntitiesOfClass(KnifeEntity.class, user.getBoundingBox().inflate(4),
                    knife -> knife.getOwner() == user)) {
                knife.discard();
            }
            user.discard();
        }
        helper.succeed();
    }
}
