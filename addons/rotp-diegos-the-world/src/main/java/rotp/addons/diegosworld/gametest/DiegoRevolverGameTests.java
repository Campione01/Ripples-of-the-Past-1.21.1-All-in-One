package rotp.addons.diegosworld.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.diegosworld.DiegosTheWorldAddon;
import rotp.addons.diegosworld.entity.DiegoRevolverBulletEntity;
import rotp.addons.diegosworld.item.RevolverItem;
import rotp.core.init.ModStatusEffects;

@GameTestHolder("rotp_theworld_bleeding")
@PrefixGameTestTemplate(false)
public final class DiegoRevolverGameTests {
    private DiegoRevolverGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40, batch = "rotpDiegoRevolverStun")
    public static void aStunEndsTheRevolversFire(GameTestHelper helper) {
        var level = helper.getLevel();
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "diego-revolver"));
        user.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        user.setXRot(-90.0F);
        ItemStack gun = new ItemStack(DiegosTheWorldAddon.REVOLVER.get());
        RevolverItem.setAmmo(gun, 6);
        user.setItemInHand(InteractionHand.MAIN_HAND, gun);
        try {
            gun.use(level, user, InteractionHand.MAIN_HAND);
            gun.onUseTick(level, user, 85);
            helper.assertTrue(user.isUsingItem() && RevolverItem.getAmmo(gun) == 5, "Fixture: the revolver does not fire");
            helper.assertTrue(user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 100)), "Fixture: no stun");
            gun.onUseTick(level, user, 78);
            helper.assertTrue(!user.isUsingItem() && RevolverItem.getAmmo(gun) == 5,
                    "A stunned player went on firing: rounds " + RevolverItem.getAmmo(gun) + ", using " + user.isUsingItem());
        }
        finally {
            level.getEntitiesOfClass(DiegoRevolverBulletEntity.class, user.getBoundingBox().inflate(4.0D),
                    bullet -> bullet.getOwner() == user).forEach(Entity::discard);
        }
        helper.succeed();
    }
}
