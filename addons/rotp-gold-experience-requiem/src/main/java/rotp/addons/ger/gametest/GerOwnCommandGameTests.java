package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.core.JojoMod;

/** What always reaches a holder of Requiem, Requiem out and no mark set: their own commands, the void, and losing the Stand. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerOwnCommandGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS;
    private static final int DEADLINE = 400;

    private GerOwnCommandGameTests() {}

    @GameTest(template = "empty", batch = "ger_own_commands", timeoutTicks = TIMEOUT)
    public static void aHoldersOwnCommandsReachThem(GameTestHelper helper) {
        new Sequence(helper, "own-commands", DEADLINE) {
            private final Actor actor = scene.listedActor();

            @Override
            boolean step() {
                ServerPlayer user = actor.user();
                if (!GerMeleeGameTestScene.pastSpawnGrace(user)) {
                    return false;
                }
                CommandSourceStack own = user.createCommandSourceStack().withPermission(4);
                List<String> wrong = new ArrayList<>();

                float whole = user.getHealth();
                if (send(own,"damage @s 3") != 1 || user.getHealth() != whole - 3.0F) {
                    wrong.add("damage @s: " + whole + " -> " + user.getHealth());
                }
                if (send(own,"effect give @s minecraft:poison 30") != 1 || !user.hasEffect(MobEffects.POISON)) {
                    wrong.add("effect give @s");
                }
                if (send(own,"effect clear @s") != 1 || user.hasEffect(MobEffects.POISON)) {
                    wrong.add("effect clear @s");
                }
                user.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 2));
                if (send(own,"clear @s minecraft:diamond") != 2 || user.getInventory().countItem(Items.DIAMOND) != 0) {
                    wrong.add("clear @s");
                }
                Vec3 above = user.position().add(0, 1, 0);
                if (send(own,"tp @s ~ ~1 ~") != 1
                        || user.position().distanceTo(above) > GerMeleeGameTestScene.EPS) {
                    wrong.add("tp @s: they are at " + user.position());
                }
                if (send(own,"kill @s") != 1 || !user.isDeadOrDying()) {
                    wrong.add("kill @s: they have " + user.getHealth());
                }
                helper.assertTrue(wrong.isEmpty(), "A holder's own commands that did not reach them: " + wrong);
                return true;
            }
        }.start();
    }

    /** Requiem turns the void's hits back for stamina, and that comes to an end. */
    @GameTest(template = "empty", batch = "ger_own_commands", timeoutTicks = TIMEOUT)
    public static void theVoidEndsAHolderWithoutAMark(GameTestHelper helper) {
        new Sequence(helper, "void-no-mark", DEADLINE) {
            private final Actor actor = scene.listedActor();
            private boolean fallen;
            private int answered;

            @Override
            boolean step() {
                ServerPlayer user = actor.user();
                if (!GerMeleeGameTestScene.pastSpawnGrace(user)) {
                    return false;
                }
                if (!fallen) {
                    fallen = true;
                    user.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
                    user.setHealth(20);
                    actor.power().setStamina(100);
                    user.setPos(user.getX(), scene.level.getMinBuildHeight() - 80, user.getZ());
                }
                float health = user.getHealth();
                float stamina = actor.power().getStamina();
                user.invulnerableTime = 0;
                user.doTick();
                if (user.getHealth() == health && actor.power().getStamina() < stamina) {
                    answered++;
                }
                if (!user.isDeadOrDying()) {
                    return false;
                }
                helper.assertTrue(answered > 0, "Requiem turned none of the void's hits back while it had stamina");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_own_commands", timeoutTicks = TIMEOUT)
    public static void anOperatorCanTakeRequiem(GameTestHelper helper) {
        new Sequence(helper, "stand-remove", DEADLINE) {
            private final Actor actor = scene.listedActor();

            @Override
            boolean step() {
                CommandSourceStack server = scene.level.getServer().createCommandSourceStack().withSuppressedOutput();
                int answer = send(server,JojoMod.MOD_ID + " stand remove " + actor.user().getStringUUID());
                helper.assertTrue(answer == 1 && !GoldExperienceRequiemAddon.isGerUser(actor.user()),
                        "The console could not take Requiem, it was answered " + answer);
                return true;
            }
        }.start();
    }

    /** Through the game's own execution, which the dispatcher alone goes past. */
    private static int send(CommandSourceStack sender, String command) {
        int[] answer = {-1};
        sender.getServer().getCommands().performPrefixedCommand(
                sender.withCallback((success, result) -> answer[0] = success ? result : 0), command);
        return answer[0];
    }
}
