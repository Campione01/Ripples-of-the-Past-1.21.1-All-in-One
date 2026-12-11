package rotp.addons.d4c;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** {@code /corpseadmin} (R773 corpse A5): operators only; teleport, info and reset on a player's finder target. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseAdminGameTests {
    private D4CCorpseAdminGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_admin")
    public static void corpseAdminTeleportsAndResetsForOperatorsOnly(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-corpse-admin", new Vec3(1.5D, 2.0D, 1.5D));
        BlockPos at = player.blockPosition();
        BlockPos target = at.offset(40, 3, 30);
        D4CCorpseFinderService.setTarget(player, D4CAddon.SAINT_CORPSE_HEART.get(), target);
        run(helper, player.createCommandSourceStack().withPermission(0), "corpseadmin teleport");
        helper.assertTrue(player.blockPosition().equals(at), "a non-operator was teleported: " + player.blockPosition());
        run(helper, player.createCommandSourceStack().withPermission(0), "corpseadmin reset");
        helper.assertTrue(D4CCorpseFinderService.targetPos(player) != null, "a non-operator reset the finder");

        CommandSourceStack operator = player.createCommandSourceStack().withPermission(2);
        run(helper, operator, "corpseadmin info");
        run(helper, operator, "corpseadmin teleport");
        helper.assertTrue(Math.abs(player.getX() - (target.getX() + 0.5D)) < 0.01D
                        && Math.abs(player.getY() - (target.getY() + 1)) < 0.01D
                        && Math.abs(player.getZ() - (target.getZ() + 0.5D)) < 0.01D,
                "the operator's teleport missed the target " + target + ": " + player.position());
        run(helper, operator, "corpseadmin reset");
        helper.assertTrue(D4CCorpseFinderService.targetPos(player) == null, "the operator's reset kept the target");
        player.discard();
        helper.succeed();
    }

    private static void run(GameTestHelper helper, CommandSourceStack source, String command) {
        helper.getLevel().getServer().getCommands().performPrefixedCommand(source.withSuppressedOutput(), command);
    }
}
