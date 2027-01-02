package rotp.addons.kingcrimson.gametest;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseLandingGameTests {
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private KingCrimsonEraseLandingGameTests() {}

    @GameTest(template = "empty", batch = "kc_erase_roof")
    public static void logoutDuringAnEraseKeepsThePlayerUnderTheNetherRoof(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "Setup: the Nether is missing");
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        KingCrimsonChunkTickets tickets = new KingCrimsonChunkTickets(nether);
        BlockPos feet = new BlockPos(8, 122, 8);
        BlockPos exit = feet.east(7);
        Vec3 start = Vec3.atBottomCenterOf(feet);
        Map<BlockPos, BlockState> previous = new LinkedHashMap<>();
        fixture.onClose(() -> previous.forEach((pos, state) -> nether.setBlock(pos, state, UPDATE)));
        fixture.onClose(tickets::release);
        try {
            tickets.force(start);
            tickets.force(Vec3.atBottomCenterOf(exit));
            // The top of the bedrock is six blocks away. The only dry floor below it is seven blocks east.
            for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-7, -7, -7), feet.offset(7, 7, 7))) {
                int dy = pos.getY() - feet.getY();
                boolean tunnel = pos.getX() >= feet.getX() - 1 && Math.abs(pos.getZ() - feet.getZ()) <= 1
                        && dy >= 0 && dy <= 2;
                Block block = dy > 5 || tunnel ? Blocks.AIR : dy == 5 ? Blocks.BEDROCK : Blocks.NETHERRACK;
                BlockState before = nether.getBlockState(pos);
                if (!before.is(block) || tunnel) {
                    previous.put(pos.immutable(), before);
                    nether.setBlock(pos, block.defaultBlockState(), UPDATE);
                }
            }
            ServerPlayer user = fixture.playerOnHeldGround(nether, "kc-erase-roof", start, false);
            user.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 200));
            float health = user.getHealth();
            var power = fixture.kingCrimson(user, 4);
            for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, 0, -1), exit.south())) {
                if (!pos.equals(exit)) {
                    nether.setBlock(pos, Blocks.FIRE.defaultBlockState(), UPDATE);
                }
            }
            helper.assertTrue(fixture.holdErase(user).isActionSuccess, "Time Erase was refused");
            LivingComponentAction action = LivingComponentAction.getComponent(power.getSummonedStandEntity());
            for (int tick = 0; tick < KingCrimsonTimeEraseAbility.CHARGE_TICKS; tick++) {
                action.tick();
            }
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user) && user.blockPosition().equals(feet)
                            && nether.getBlockState(feet).is(Blocks.FIRE) && user.hasEffect(MobEffects.FIRE_RESISTANCE),
                    "Setup: the player must disconnect in the burning dead end during Time Erase");
            EventHooks.firePlayerLoggedOut(user);
            helper.assertTrue(KingCrimsonEraseFixture.state(user).isIdle()
                            && user.position().distanceToSqr(Vec3.atBottomCenterOf(exit)) < 1.0E-6D
                            && user.getBoundingBox().maxY <= 128 && user.getHealth() == health
                            && nether.noCollision(user, user.getBoundingBox())
                            && nether.getBlockState(user.blockPosition().below()).is(Blocks.NETHERRACK),
                    "Logout missed the dry floor under the bedrock, got " + user.position());
        } finally {
            fixture.close();
        }
        helper.succeed();
    }
}
