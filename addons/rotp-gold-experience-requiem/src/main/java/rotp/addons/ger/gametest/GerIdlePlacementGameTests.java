package rotp.addons.ger.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerIdlePlacementGameTests {
    private static final double EPS = 1.0E-4D;

    private GerIdlePlacementGameTests() {}

    /**
     * 1.16 GoldExprienceRequiemEntity: withYOffset(0.75, 0.2, -0.75), and the
     * core arms-only withYOffset(0, 0, 0.15), (left, up, forward) from the
     * user's feet, turned by the view yaw.
     */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "ger_idle_placement")
    public static void idleGerStandsWhereTheDonorPutIt(GameTestHelper helper) {
        Player user = new Player(helper.getLevel(), BlockPos.ZERO, 0.0F,
                new GameProfile(UUID.randomUUID(), "ger-idle")) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        StandType type = GoldExperienceRequiemAddon.GER_STAND.get();
        StandPower power = null;
        try {
            user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get())
                    .standSide = HumanoidArm.RIGHT;
            // In the middle of the cell's chunk, so that every idle place lies in the user's own chunk: the core
            // stands a Stand on its user when its place is in a chunk that does not tick entities, and a cell can
            // fall at a chunk's edge with a neighbour that is not ticking yet.
            ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
            Vec3 pos = new Vec3(chunk.getMiddleBlockX() + 0.5D,
                    helper.absoluteVec(new Vec3(0.0D, 12.0D, 0.0D)).y,
                    chunk.getMiddleBlockZ() + 0.5D);
            user.setNoGravity(true);
            user.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
            helper.assertTrue(helper.getLevel().addFreshEntity(user),
                    "Could not add the GER user");
            power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(type)).status()
                            == StandPowerTransitions.Status.APPLIED,
                    "Could not grant GER");
            helper.assertTrue(type.summon(user, power), "Could not summon GER");
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null && stand.isFollowingUser()
                            && !stand.isArmsOnlyMode()
                            && stand.offsetFromUser.isIdle(),
                    "setup: GER is not an idle full Stand following its user");

            turn(user, 0.0F, 50.0F);
            assertAt(helper, user, stand, 0.75D, 0.2D, -0.75D,
                    "view yaw 0, body yaw 50");
            turn(user, 90.0F, 0.0F);
            assertAt(helper, user, stand, 0.75D, 0.2D, 0.75D,
                    "view yaw 90, body yaw 0");

            turn(user, 0.0F, 50.0F);
            stand.setArmsOnlyMode();
            assertAt(helper, user, stand, 0.0D, 0.0D, 0.15D,
                    "arms-only, view yaw 0");
            helper.succeed();
        }
        finally {
            if (power != null && power.isSummoned()) {
                type.forceUnsummon(user, power);
            }
            user.discard();
        }
    }

    private static void turn(Player user, float viewYaw, float bodyYaw) {
        user.setYRot(viewYaw);
        user.yRotO = viewYaw;
        user.setYHeadRot(viewYaw);
        user.yHeadRotO = viewYaw;
        user.yBodyRot = bodyYaw;
        user.yBodyRotO = bodyYaw;
    }

    private static void assertAt(GameTestHelper helper, Player user,
            StandEntity stand, double dx, double dy, double dz, String when) {
        stand.updatePosition(user);
        Vec3 actual = stand.position().subtract(user.position());
        helper.assertTrue(Math.abs(actual.x - dx) < EPS
                        && Math.abs(actual.y - dy) < EPS
                        && Math.abs(actual.z - dz) < EPS,
                "1.16 put an idle GER at its user's feet + (" + dx + ", " + dy
                        + ", " + dz + ") with " + when + ", got " + actual
                        + " (offset " + stand.offsetFromUser.getRelativeOffset()
                        + " " + stand.offsetFromUser.getRotations() + ")");
    }
}
