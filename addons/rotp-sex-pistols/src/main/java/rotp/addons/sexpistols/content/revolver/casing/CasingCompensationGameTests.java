package rotp.addons.sexpistols.content.revolver.casing;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.sexpistols.SexPistolsIds;
import rotp.addons.sexpistols.registry.SexPistolsItems;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CasingCompensationGameTests {
    private CasingCompensationGameTests() {}

    // A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
    @GameTest(templateNamespace = "rotp_revolver_protection", template = "empty", timeoutTicks = 20)
    public static void owedCasingsGoToTheHostUnderAnotherName(GameTestHelper helper) {
        FakePlayer before = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "CasingHostBefore"));
        FakePlayer host = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "CasingHostNow"));
        CasingCompensationData data = CasingCompensationData.get(helper.getLevel().getServer());
        // as for casings still in the air when the world is left
        data.credit(before.getUUID(), 3L);
        StandUniqueness.hostGoesOn(host, before.saveWithoutId(new CompoundTag()));
        RevolverCasingServerEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(host));
        RevolverCasingServerEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(before));
        int given = host.getInventory().countItem(SexPistolsItems.REVOLVER_CASING.get());
        int left = before.getInventory().countItem(SexPistolsItems.REVOLVER_CASING.get());
        helper.assertTrue(given == 3 && left == 0,
                "The casings are owed to the name the host had before: " + given + " given, " + left + " left");
        helper.succeed();
    }
}
