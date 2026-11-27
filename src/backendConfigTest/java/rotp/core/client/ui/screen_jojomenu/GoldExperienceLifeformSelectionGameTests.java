package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceLifeformSelectionGameTests {
    private GoldExperienceLifeformSelectionGameTests() {}

    @GameTest(template = "empty")
    public static void geDoneChangesTheNextCreateRequestBeforeServerSync(GameTestHelper helper) {
        String rabbit = "minecraft:rabbit";
        String wolf = "minecraft:wolf";
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ge-selection-test"));
        try {
            var power = PowerClass.STAND.attachGet(player);
            var stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("gold_experience"));
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).status()
                    == StandPowerTransitions.Status.APPLIED, "Gold Experience was unavailable");
            var clientState = GoldExperienceLifeformState.get(player);
            clientState.setMetLifeformsFromSync(List.of(rabbit, wolf));
            clientState.setSelectedFromSync(rabbit);

            List<CustomPacketPayload> outgoing = new ArrayList<>();
            GoldExperienceLifeformSelection.done(false, wolf, true, null, false, clientState, outgoing::add);
            helper.assertTrue(outgoing.size() == 1 && outgoing.getFirst() instanceof ClGELifeformButtonPacket sent
                    && wolf.equals(sent.selectedLifeformId()), "Done did not request the newly chosen form");

            FriendlyByteBuf createInput = new FriendlyByteBuf(Unpooled.buffer());
            try {
                power.getAbility("create_lifeform").writeExtraInput(createInput, player, true);
                helper.assertTrue(createInput.readBoolean() && wolf.equals(createInput.readUtf(256)),
                        "Create sent the old form before the server replied to Done");
            }
            finally {
                createInput.release();
            }

            clientState.setSelectedFromSync(rabbit);
            helper.assertTrue(rabbit.equals(clientState.selectedLifeformId()), "The authoritative sync did not replace the choice");
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }
}
