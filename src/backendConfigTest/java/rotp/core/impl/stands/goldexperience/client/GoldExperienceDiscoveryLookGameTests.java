package rotp.core.impl.stands.goldexperience.client;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceDiscoveryLookGameTests {
    private GoldExperienceDiscoveryLookGameTests() {}

    @GameTest(template = "empty")
    public static void geDiscoveryToastsOnlyForAnUnmetSubtypeThatIsLearned(GameTestHelper helper) {
        String plain = "jojo_ripples:coco_jumbo_turtle";
        String stand = plain + "#stand";
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ge-discovery-test"));
        try {
            var state = GoldExperienceLifeformState.get(player);
            state.setMetLifeformsFromSync(List.of(plain));
            state.setNewUnseenLifeformsFromSync(List.of(plain));
            var look = new GoldExperienceDiscoveryLook();
            List<String> matches = List.of(plain, stand);
            helper.assertTrue(look.start(matches.stream(), state), "The unmet subtype did not start a request");
            helper.assertFalse(look.confirm(state), "An already-met subtype caused a discovery toast");

            String wolf = "minecraft:wolf";
            state.setMetLifeformsFromSync(List.of(plain, wolf));
            state.setNewUnseenLifeformsFromSync(List.of(plain, wolf));
            helper.assertFalse(look.confirm(state), "A different discovery caused the toast");

            helper.assertTrue(look.start(List.of("minecraft:rabbit").stream(), state), "An unmet rabbit did not start a request");
            state.setMetLifeformsFromSync(List.of(plain, wolf, "minecraft:rabbit"));
            state.setNewUnseenLifeformsFromSync(List.of(plain, wolf, "minecraft:rabbit"));
            helper.assertTrue(look.confirm(state), "A confirmed discovery had no toast");
            helper.assertFalse(look.confirm(state), "A confirmed discovery toasted twice");
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }
}
