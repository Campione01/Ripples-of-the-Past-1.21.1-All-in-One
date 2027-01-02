package rotp.addons.echoes.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.echoes.RotpEchoes;
import rotp.addons.echoes.init.EchoesEntities;
import rotp.addons.echoes.init.EchoesSounds;
import rotp.addons.echoes.stand.EchoesStandEntity;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.powersystem.PowerClass;

@GameTestHolder("rotp_echoes_pilot")
@PrefixGameTestTemplate(false)
public final class EchoesSimulatedCopyGameTests {
    private EchoesSimulatedCopyGameTests() {}

    // King Crimson's Epitaph room summons again, for the copy of a user (EntitySimulations), the Stand its body has had out
    // since long ago, and calls the copy Stand's onAddedToLevel outside its sandbox: the author's greeting would play in the
    // real level. A Stand that is no copy still greets.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", batch = "echoes_simulated_copy",
            timeoutTicks = 20)
    public static void aSimulatedCopyOfTheStandPlaysNoEasterEgg(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // The greeting is for a user named after the author near the origin of the world.
        Vec3 at = new Vec3(10.5D, 64.0D, 10.5D);
        List<Vec3> heard = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() == level && event.getSound() != null
                    && event.getSound().value() == EchoesSounds.EASTER_EGG_SUMMON.get()
                    && event.getPosition().distanceToSqr(at) < 1.0D) {
                heard.add(event.getPosition());
            }
        };
        ResourceLocation rule = RotpEchoes.id("gametest_simulated_stand");
        EchoesStandEntity copy = standOf(level, author(level, at));
        EchoesStandEntity plain = standOf(level, author(level, at));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayLevelSoundEvent.AtPosition.class, listener);
        try {
            EntitySimulations.register(rule, entity -> entity == copy);
            try {
                copy.onAddedToLevel();
            }
            finally {
                EntitySimulations.unregister(rule);
            }
            helper.assertTrue(heard.isEmpty(), "A copy of the Stand played the author's greeting in the real level");
            // R778 #992: nor do the arms that come for each blow of the arms' mode
            EchoesStandEntity arms = standOf(level, author(level, at));
            arms.setArmsOnlyMode();
            arms.markArmsOfMode();
            arms.onAddedToLevel();
            helper.assertTrue(arms.isArmsOfMode() && heard.isEmpty(), "The arms of the arms' mode played the author's greeting");
            plain.onAddedToLevel();
            helper.assertTrue(heard.size() == 1,
                    "Control: a Stand that is no copy played the author's greeting " + heard.size() + " times");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(listener);
            EntitySimulations.unregister(rule);
        }
        helper.succeed();
    }

    // As the room's copies: never in the level.
    private static Zombie author(ServerLevel level, Vec3 at) {
        Zombie user = EntityType.ZOMBIE.create(level);
        user.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        user.setCustomName(Component.literal("Kangshen"));
        return user;
    }

    private static EchoesStandEntity standOf(ServerLevel level, LivingEntity user) {
        EchoesStandEntity stand = EchoesEntities.ACT0.get().create(level);
        stand.moveTo(user.getX(), user.getY(), user.getZ(), 0.0F, 0.0F);
        stand.setUserAndPower(user, PowerClass.STAND.attachGet(user));
        return stand;
    }
}
