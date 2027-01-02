package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.network.DinosaurChoicesPayload;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.powersystem.PowerClass;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class DinosaurRewindGameTests {
    @GameTest(template = "empty", templateNamespace = "scary_monsters_part_two", batch = "scarymonsters_choices_rewind", timeoutTicks = 40)
    public static void onlyTheOwnerLearnsTheRestoredChoice(GameTestHelper helper) {
        var at = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
        List<DinosaurChoicesPayload> sent = new ArrayList<>();
        var owner = GameTestPlayers.addServerPlayer(helper, "DinosaurOwn", at, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof DinosaurChoicesPayload choice) {
                sent.add(choice);
            }
        });
        List<DinosaurChoicesPayload> seen = new ArrayList<>();
        var watcher = GameTestPlayers.addServerPlayer(helper, "DinosaurSee", at.add(1, 0, 0), packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof DinosaurChoicesPayload choice) {
                seen.add(choice);
            }
        });
        try {
            PowerClass.STAND.attachGet(owner).setStand(ScaryMonstersAddon.SCARY_MONSTERS.get());
            var choices = owner.getData(ScaryMonstersAddon.CHOICES);
            choices.set(KindList.LIVING, ScaryDinosaurType.SMALL, Body.FLYING, DinosaurKinds.id("compsognathus"));
            var saved = choices.serializeNBT(owner.registryAccess());
            var before = EntityStateRestore.capture(owner);
            choices.set(KindList.LIVING, ScaryDinosaurType.SMALL, Body.FLYING, null);
            helper.assertTrue(!saved.equals(choices.serializeNBT(owner.registryAccess())), "Choice never changed");
            sent.clear();
            seen.clear();
            EntityStateRestore.restore(owner, before, ProofItems.STAY);
            EventHooks.onStartEntityTracking(owner, owner);
            EventHooks.onStartEntityTracking(owner, watcher);
            helper.assertTrue(seen.isEmpty() && sent.size() == 1 && !sent.getFirst().opensPicker()
                            && saved.equals(sent.getFirst().choices()),
                    "Restored choices for owner " + sent + " and watcher " + seen);
        } finally {
            GameTestPlayers.discardAfterFailedSetup(watcher);
            GameTestPlayers.discardAfterFailedSetup(owner);
        }
        helper.succeed();
    }
}
