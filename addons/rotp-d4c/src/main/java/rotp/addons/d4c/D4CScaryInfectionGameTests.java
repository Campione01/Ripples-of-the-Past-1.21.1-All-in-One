package rotp.addons.d4c;

import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CScaryInfectionGameTests {
    private D4CScaryInfectionGameTests() {}

    @GameTest(template = "empty", batch = "d4c_scary_infection")
    public static void carriedAndAbsorbedPartsExtendInfectionTime(GameTestHelper helper) {
        if (!ModList.get().isLoaded("scary_monsters")) {
            helper.succeed();
            return;
        }
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "ScaryBody", new Vec3(1.5D, 2, 1.5D));
            var spine = D4CAddon.SAINT_CORPSE_SPINE.get();
            var id = D4CSaintCorpse.id(spine);
            player.getInventory().setItem(0, new ItemStack(spine));
            helper.assertTrue(player.getExistingDataOrNull(D4CSaintCorpse.HELD) == null && duration(player) == 3600,
                    "An inventory part must extend infection before the first publication");
            helper.assertTrue(D4CCorpseEvents.absorb(player, player.getMainHandItem()).isEmpty(),
                    "The carried spine must be absorbed");
            D4CCorpseEvents.scan(player);
            helper.assertTrue(player.getInventory().isEmpty() && D4CSaintCorpse.hasAbsorbed(player, spine)
                            && Set.of(id).equals(player.getExistingDataOrNull(D4CSaintCorpse.HELD)),
                    "The absorbed spine must be published once");
            helper.assertTrue(duration(player) == 3600, "Absorbing the spine lost the two-minute bonus");
            var ears = D4CAddon.SAINT_CORPSE_EARS.get();
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ears));
            helper.assertTrue(duration(player) == 3600, "An unverified item must not augment D4C's published set");
            D4CCorpseEvents.scan(player);
            helper.assertTrue(registry.activeStack(player.getOffhandItem())
                            && Set.of(id, D4CSaintCorpse.id(ears)).equals(player.getExistingDataOrNull(D4CSaintCorpse.HELD))
                            && duration(player) == 6000,
                    "Both published parts must extend infection once each");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_scary_fallback")
    public static void unpublishedAbsorbedPartStillExtendsInfection(GameTestHelper helper) {
        if (ModList.get().isLoaded("scary_monsters")) {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "ScaryFallback", new Vec3(1.5, 2, 1.5));
            try {
                D4CSaintCorpse.setAbsorbed(player, Set.of(D4CAddon.SAINT_CORPSE_SPINE.getId()), false);
                helper.assertTrue(player.getExistingDataOrNull(D4CSaintCorpse.HELD) == null && duration(player) == 3600,
                        "An absorbed part must count before the first publication");
            }
            finally {
                player.discard();
            }
        }
        helper.succeed();
    }

    private static int duration(ServerPlayer player) {
        try {
            var duration = Class.forName("rotp.addons.scarymonsters.ScaryInfections")
                    .getDeclaredMethod("duration", LivingEntity.class);
            duration.setAccessible(true);
            return (int) duration.invoke(null, player);
        }
        catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot read Scary Monsters infection duration", failure);
        }
    }
}
