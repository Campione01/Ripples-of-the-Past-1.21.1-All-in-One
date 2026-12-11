package rotp.addons.twoh.overwrite.conversion.abilities;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;

final class MorphAbilityFixtures {
    private MorphAbilityFixtures() {}

    static ServerPlayer morph(GameTestHelper helper, EntityType<?> species) {
        return morph(helper, species, new BlockPos(1, 2, 1));
    }

    static ServerPlayer morph(GameTestHelper helper, EntityType<?> species, BlockPos at) {
        var player = new TwohMockPlayer(helper);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(at)));
        helper.assertTrue(ConversionMorphs.apply(player, species, false), "M4 fixture could not apply " + species);
        player.setHealth(player.getMaxHealth());
        return player;
    }

    static void aim(ServerPlayer player, Vec3 point) {
        Vec3 direction = point.subtract(player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-direction.y, direction.horizontalDistance()));
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot(pitch);
    }
}
