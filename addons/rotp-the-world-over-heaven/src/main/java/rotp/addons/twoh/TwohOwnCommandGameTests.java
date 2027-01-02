package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.gametest.SimulatedKiller;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/**
 * What always reaches a user of The World Over Heaven, its Stand out: his own commands, the void, and losing the Stand; and
 * what does not: others' commands and other mods' forced kills.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOwnCommandGameTests {
    private static final int VOID_HITS = 40;

    private TwohOwnCommandGameTests() {}

    @GameTest(template = "empty", batch = "twoh_own_commands", timeoutTicks = 100)
    public static void hisOwnCommandsReachHim(GameTestHelper helper) {
        var player = user(helper);
        CommandSourceStack own = player.createCommandSourceStack().withPermission(4);
        List<String> wrong = new ArrayList<>();

        float whole = player.getHealth();
        if (run(own, "damage @s 1 minecraft:generic") != 1 || Math.abs(whole - 1 - player.getHealth()) > 1.0E-4) {
            wrong.add("damage @s: " + whole + " -> " + player.getHealth());
        }
        if (run(own, "effect give @s minecraft:poison 30") != 1 || !player.hasEffect(MobEffects.POISON)) {
            wrong.add("effect give @s");
        }
        if (run(own, "effect clear @s") != 1 || player.hasEffect(MobEffects.POISON)) {
            wrong.add("effect clear @s");
        }
        player.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 2));
        if (run(own, "clear @s minecraft:diamond") != 2 || player.getInventory().countItem(Items.DIAMOND) != 0) {
            wrong.add("clear @s");
        }
        Vec3 above = player.position().add(0, 2, 0);
        if (run(own, "tp @s ~ ~2 ~") != 1
                || player.position().distanceToSqr(above) > 1.0E-6) {
            wrong.add("tp @s: he is at " + player.position());
        }
        if (run(own, "kill @s") != 1 || !player.isDeadOrDying()) {
            wrong.add("kill @s: he has " + player.getHealth());
        }
        helper.assertTrue(wrong.isEmpty(), "His own commands that did not reach him: " + wrong);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_own_commands", timeoutTicks = 100)
    public static void theVoidEndsHim(GameTestHelper helper) {
        var player = user(helper);
        player.setPos(player.getX(), helper.getLevel().getMinBuildHeight() - 80, player.getZ());
        for (int hit = 0; hit < VOID_HITS && !player.isDeadOrDying(); hit++) {
            player.invulnerableTime = 0;
            player.doTick();
        }
        helper.assertTrue(player.isDeadOrDying(), "The void does not end him: he has " + player.getHealth());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_own_commands", timeoutTicks = 100)
    public static void anOperatorCanTakeTheStand(GameTestHelper helper) {
        var player = user(helper);
        var server = helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput();
        int answer = run(server, JojoMod.MOD_ID + " stand remove " + player.getStringUUID());
        helper.assertTrue(answer == 1 && !TheWorldOverHeavenAddon.isTwoh(player),
                "The console could not take the Stand, it was answered " + answer);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_outside_forces", timeoutTicks = 100)
    public static void othersCommandsAndForcedKillsAreNegated(GameTestHelper helper) {
        var player = user(helper);
        var stood = player.position();
        var viewer = new TwohOnlinePlayer(helper, new BlockPos(3, 2, 3));
        viewer.drain(OverwriteFxPayload.class);
        int[] heard = {0};
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getSound() != null && event.getSound().value() == TheWorldOverHeavenAddon.sound("overwrite_negate").get()
                    && event.getPosition().distanceTo(stood) < 1) {
                heard[0]++;
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, listener);
        try {
            var server = helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput();
            String id = player.getStringUUID();
            for (String command : List.of("kill " + id, "damage " + id + " 50", "tp " + id + " ~ ~9 ~",
                    "execute as " + id + " run kill @s", "effect give " + id + " minecraft:poison 30")) {
                run(server, command);
            }
            SimulatedKiller.another().kill(player);
            SimulatedKiller.another().emptyHealth(player);
            SimulatedKiller.another().die(player);
            var power = StandPower.get(player);
            SimulatedKiller.another().kill(power.getSummonedStandEntity());
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.assertTrue(player.isAlive() && player.getHealth() == player.getMaxHealth() && player.getActiveEffects().isEmpty()
                        && player.position().equals(stood),
                "Something reached him: " + player.getHealth() + ", " + player.getActiveEffects() + ", " + player.position());
        helper.assertTrue(heard[0] == 1, "The negation was heard " + heard[0] + " times in one tick");
        var shown = viewer.drain(OverwriteFxPayload.class);
        // named as his own writer, he would have nothing but a flame that looks like his aura
        helper.assertTrue(shown.size() == 1 && shown.getFirst().kind() == FxKind.SUCCESS
                        && shown.getFirst().casterEntityId() == -1
                        && shown.getFirst().targets().getFirst().entityId() == player.getId(),
                "What somebody beside him was shown: " + shown);
        helper.succeed();
    }

    /** Through the game's own execution, which the dispatcher alone goes past. */
    private static int run(CommandSourceStack sender, String command) {
        int[] answer = {-1};
        sender.getServer().getCommands().performPrefixedCommand(
                sender.withCallback((success, result) -> answer[0] = success ? result : 0), command);
        return answer[0];
    }

    private static ServerPlayer user(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        player.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        player.setNoGravity(true);
        helper.getLevel().addNewPlayer(player);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(player, power), "Setup: could not summon The World Over Heaven");
        // past the joining player's spawn invulnerability
        for (int tick = 0; tick < 60; tick++) player.tick();
        player.setHealth(player.getMaxHealth());
        return player;
    }
}
