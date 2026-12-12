package rotp.addons.stand_bearing_creatures.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;

import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.debug.DebugStandAbilities.UseRandomAction;
import rotp.addons.stand_bearing_creatures.debug.DebugStandRegistry;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DebugStandPresentationGameTests {
    @GameTest(template = "mob_skill_fixture", batch = "mob_power_feedback")
    public static void debugLabelsUseReadableTranslations(GameTestHelper helper) {
        var user = helper.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 2, 1));
        var attacker = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 2, 1));
        try {
            var context = PowerClass.STAND.attachGet(user);
            for (var type : List.<AbilityType<?>>of(DebugStandRegistry.GIVE_RANDOM_STAND.get(), DebugStandRegistry.GIVE_RANDOM_POWER.get(),
                    DebugStandRegistry.REMOVE_STAND.get(), DebugStandRegistry.REMOVE_POWER.get(),
                    DebugStandRegistry.NO_AI.get(), DebugStandRegistry.USE_RANDOM_ACTION.get(),
                    DebugStandRegistry.TOGGLE_SUMMON.get(), DebugStandRegistry.AGGRO_ONE_TO_TWO.get())) {
                String path = type.registryKey.getPath();
                assertLabel(helper, type._defaultAbilityInstance.getName(context),
                        path.equals("aggro_one_to_two") ? "aggro" : path);
            }

            var discStand = new StandInstance(ModStands.THE_WORLD.get());
            user.setItemSlot(EquipmentSlot.MAINHAND, StandDiscItem.withStand(discStand));
            AbilityType<?> giveRandomStand = DebugStandRegistry.GIVE_RANDOM_STAND.get();
            var disc = giveRandomStand._defaultAbilityInstance.getName(context);
            var discLabel = assertLabel(helper, disc, "give_stand");
            helper.assertTrue(discStand.getStandName(false).equals(discLabel.getArgs()[0]),
                    "The held disc must keep its Stand name as a component argument");

            MobPowerUtil.setDebugAggroFirst(user, attacker);
            AbilityType<?> aggroOneToTwo = DebugStandRegistry.AGGRO_ONE_TO_TWO.get();
            var aggro = aggroOneToTwo._defaultAbilityInstance.getName(context);
            var aggroLabel = assertLabel(helper, aggro, "aggro_from");
            helper.assertTrue(attacker.getName().equals(aggroLabel.getArgs()[0]),
                    "The second prompt must keep the selected mob name as a component argument");
        }
        finally {
            user.discard();
            attacker.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "mob_power_feedback")
    public static void randomActionSpriteQueryDoesNotReadTheRegistry(GameTestHelper helper) throws IOException {
        var node = new ClassNode();
        try (InputStream bytes = UseRandomAction.class.getResourceAsStream("DebugStandAbilities$UseRandomAction.class")) {
            if (bytes == null) {
                throw new IOException("Missing random-action ability bytecode");
            }
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var query = node.methods.stream().filter(method -> method.name.equals("getSpriteId")).findFirst().orElseThrow();
        for (var instruction : query.instructions) {
            helper.assertFalse(instruction instanceof FieldInsnNode field
                            && field.owner.equals(Type.getInternalName(JojoRegistries.class))
                            && field.name.equals("ABILITY_TYPES_REG"),
                    "Each HUD sprite query reads the entire ability registry");
        }
        helper.succeed();
    }

    private static TranslatableContents assertLabel(GameTestHelper helper, Component label, String suffix) {
        String key = "rotp_mwp.debug." + suffix;
        helper.assertTrue(label.getContents() instanceof TranslatableContents text && text.getKey().equals(key),
                "Missing Debug Stand label translation: " + key);
        helper.assertFalse(label.getStyle().isObfuscated(), "Debug Stand labels must stay readable");
        return (TranslatableContents) label.getContents();
    }

    private DebugStandPresentationGameTests() {}
}
