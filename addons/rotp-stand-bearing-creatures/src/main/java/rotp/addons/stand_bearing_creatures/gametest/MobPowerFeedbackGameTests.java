package rotp.addons.stand_bearing_creatures.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobPowerFeedbackGameTests {
    private static final String PREFIX = "rotp_mwp.command.";

    @GameTest(template = "mob_skill_fixture", batch = "mob_power_feedback")
    public static void queryAndActionReportLocalizedResults(GameTestHelper helper)
            throws CommandSyntaxException {
        var mob = helper.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 2, 1));
        try {
            var server = helper.getLevel().getServer();
            var dispatcher = server.getCommands().getDispatcher();
            var output = new CommandOutput();
            var operator = server.createCommandSourceStack().withLevel(helper.getLevel())
                    .withPermission(2).withSource(output);
            String query = "rotp_mwp query " + mob.getUUID();
            helper.assertTrue(dispatcher.parse(query, operator.withPermission(1))
                    .getContext().getNodes().isEmpty(), "The command must still require permission level two");
            helper.assertTrue(dispatcher.execute(query, operator) == 1, "The query must list the selected mob");
            var entry = output.find("query.line");
            var count = output.find("result.query");
            helper.assertTrue(entry != null && mob.getName().equals(entry.getArgs()[0]),
                    "The query must keep the entity name as a translatable component argument");
            helper.assertTrue(count != null && Integer.valueOf(1).equals(count.getArgs()[0]),
                    "The query must report a translated count");

            var power = PowerClass.PLAYER_POWER.attachGet(mob);
            power.setPowerType(null);
            power.setPowerType(ModPlayerPowers.HAMON.get());
            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            output.messages.clear();
            dispatcher.execute(query, operator);
            Object powers = output.find("query.line").getArgs()[2];
            helper.assertTrue("jojo_ripples:hamon, jojo_ripples:vampirism".equals(powers),
                    "The query must name every power of the mob, said: " + powers);
            helper.assertTrue(dispatcher.execute("rotp_mwp random_power " + mob.getUUID(), operator) == 1
                    && power.heldTypes().size() == 1, "A random power must take the place of what the mob had: " + power.heldTypes());

            boolean noAi = mob.isNoAi();
            helper.assertTrue(dispatcher.execute("rotp_mwp no_ai " + mob.getUUID(), operator) == 1
                    && mob.isNoAi() != noAi, "The command must still toggle mob AI");
            var action = output.find("result.no_ai");
            helper.assertTrue(action != null && Integer.valueOf(1).equals(action.getArgs()[0]),
                    "The action must report a translated count");
        }
        finally {
            mob.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "mob_skill_fixture", batch = "mob_power_feedback")
    public static void aggroReportsSuccessAndInvalidEntities(GameTestHelper helper)
            throws CommandSyntaxException {
        var attacker = helper.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 2, 1));
        var target = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 2, 1));
        var item = helper.spawnItem(Items.STICK, 1.5F, 2.5F, 2.5F);
        try {
            var server = helper.getLevel().getServer();
            var dispatcher = server.getCommands().getDispatcher();
            var output = new CommandOutput();
            var operator = server.createCommandSourceStack().withLevel(helper.getLevel())
                    .withPermission(2).withSource(output);
            String command = "rotp_mwp aggro ";
            helper.assertTrue(dispatcher.execute(command + attacker.getUUID() + " " + target.getUUID(), operator) == 1
                    && attacker.getTarget() == target, "Aggro must still set a valid mob's target");
            var success = output.find("aggro");
            helper.assertTrue(success != null && attacker.getName().equals(success.getArgs()[0])
                    && target.getName().equals(success.getArgs()[1]),
                    "Aggro must report both names as component arguments");
            helper.assertTrue(dispatcher.execute(command + item.getUUID() + " " + target.getUUID(), operator) == 0
                    && output.find("aggro.failed") != null, "Aggro must explain an invalid attacker");
            output.messages.clear();
            helper.assertTrue(dispatcher.execute(command + attacker.getUUID() + " " + item.getUUID(), operator) == 0
                    && output.find("aggro.failed") != null && attacker.getTarget() == target,
                    "Aggro must explain an invalid target and preserve the previous target");
        }
        finally {
            attacker.discard();
            target.discard();
            item.discard();
        }
        helper.succeed();
    }

    private static final class CommandOutput implements CommandSource {
        private final List<Component> messages = new ArrayList<>();

        @Override
        public void sendSystemMessage(Component message) {
            messages.add(message);
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }

        private TranslatableContents find(String suffix) {
            String key = PREFIX + suffix;
            return messages.stream()
                    .flatMap(message -> Stream.concat(Stream.of(message), message.getSiblings().stream()))
                    .map(Component::getContents)
                    .filter(contents -> contents instanceof TranslatableContents text && key.equals(text.getKey()))
                    .map(TranslatableContents.class::cast)
                    .findFirst().orElse(null);
        }
    }

    private MobPowerFeedbackGameTests() {}
}
