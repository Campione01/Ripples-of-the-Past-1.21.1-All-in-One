package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.powersystem.PowerClass;

/** All eleven parts, absorbed or held or some of each, are the whole Corpse for everything that asks; with ten nothing is. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseElevenGameTests {
    private static final Vec3 HERE = new Vec3(1.5D, 2.0D, 1.5D);
    private static final String BATCH = "d4c_corpse_eleven";
    private static final String NO_NEED = "message.rotp_d4c.corpse_finder.complete_no_need";

    private D4CCorpseElevenGameTests() {}

    private enum How { ABSORBED, HELD, MIXED }

    @GameTest(template = "empty", batch = BATCH)
    public static void elevenAreTheWholeCorpseHoweverTheyAreHad(GameTestHelper helper) {
        for (How how : How.values()) check(helper, how, null);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void noTenAreTheWholeCorpse(GameTestHelper helper) {
        for (How how : How.values()) {
            for (Item missing : D4CSaintCorpse.parts()) check(helper, how, missing);
        }
        helper.succeed();
    }

    private static void check(GameTestHelper helper, How how, Item missing) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            try (var recording = new D4CRecordingServerPlayer(helper, "d4c-eleven", helper.absoluteVec(HERE))) {
                ServerPlayer player = recording.player;
                PowerClass.STAND.attachGet(player).setStand(D4CAddon.D4C.get());
                var parts = new ArrayList<>(D4CSaintCorpse.parts());
                parts.remove(missing);
                for (int i = 0; i < parts.size(); i++) {
                    ItemStack stack = new ItemStack(parts.get(i));
                    helper.assertTrue(registry.allocateForIssue(stack, false, player), "Fixture: no original of " + parts.get(i));
                    if (how == How.ABSORBED || how == How.MIXED && i % 2 == 0) {
                        helper.assertTrue(D4CCorpseEvents.absorb(player, stack).isEmpty(), "Fixture: not taken in: " + parts.get(i));
                    }
                    else player.getInventory().setItem(i, stack);
                }
                D4CCorpseEvents.scan(player);
                boolean whole = missing == null;
                String what = how + (whole ? "" : " without " + missing);
                expect(helper, D4CSaintCorpse.hasWhole(player), whole, what + ": the whole Corpse");
                expect(helper, SaintCorpseHolders.isStandUserWithAll(player), whole, what + ": a Stand user nobody takes the Stand of");
                expect(helper, D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, player), whole, what + ": Love Train");
                expect(helper, D4CSaintCorpseAwakeningService.receivedBefore(player, D4CSaintCorpseAwakeningService.WHOLE_RECORD_ID),
                        whole, what + ": the awakening for all parts together");
                expect(helper, parts.stream().map(D4CSaintCorpse::id).collect(Collectors.toSet())
                        .equals(player.getExistingDataOrNull(D4CSaintCorpse.HELD)), true, what + ": the parts other add-ons are told of");
                expect(helper, D4CCorpseService.staminaCapacityMultiplier(player) == 4.0F, whole, what + ": 4 times the stamina");
                expect(helper, D4CCorpseService.staminaRegenerationMultiplier(player) == 2.5F, whole, what + ": 2.5 times its recovery");
                helper.assertTrue(D4CCorpseLight.pulse(player, (actor, target) -> target == actor), what + ": no holy light");
                long wait = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(D4CCorpseLight.READY_AT)
                        - player.serverLevel().getGameTime();
                helper.assertTrue(wait == (whole ? 600 : 1200), what + ": the holy light is ready again in " + wait);
                recording.clear();
                D4CCorpseFinderGameTests.request(player);
                expect(helper, D4CCorpseFinderGameTests.received(recording, NO_NEED), whole, what + ": the finder has nothing to look for");
            }
        });
    }

    private static void expect(GameTestHelper helper, boolean is, boolean ought, String what) {
        helper.assertTrue(is == ought, what + ": " + is);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theTwoLegsGiveTheStaminaOfOneOtherPart(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-legs-stamina", HERE);
        var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, HERE.add(2.0D, 0.0D, 0.0D));
        try {
            Item left = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
            Item right = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            for (List<Item> legs : List.of(List.of(left), List.of(right), List.of(left, right))) {
                player.getInventory().clearContent();
                legs.forEach(leg -> player.getInventory().add(new ItemStack(leg)));
                assertStamina(helper, D4CCorpseService.staminaCapacityMultiplier(player), 1.0F + 0.15F * legs.size(), legs);
                assertStamina(helper, D4CCorpseService.staminaRegenerationMultiplier(player), 1.0F + 0.075F * legs.size(), legs);
            }
            player.getInventory().clearContent();
            player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEAD.get()));
            assertStamina(helper, D4CCorpseService.staminaCapacityMultiplier(player), 1.3F, "the head");
            assertStamina(helper, D4CCorpseService.staminaRegenerationMultiplier(player), 1.15F, "the head");

            D4CCorpseTestPlayers.giveWhole(helper, husk, null);
            helper.assertTrue(D4CCorpseService.staminaCapacityMultiplier(husk) == 4.0F
                            && D4CCorpseService.staminaRegenerationMultiplier(husk) == 2.5F,
                    "A creature with every part has " + D4CCorpseService.staminaCapacityMultiplier(husk) + " and "
                            + D4CCorpseService.staminaRegenerationMultiplier(husk));
        }
        finally {
            D4CSaintCorpse.setAbsorbed(husk, Set.of());
            husk.discard();
            D4CCorpseTestPlayers.discardCreated();
        }
        helper.succeed();
    }

    private static void assertStamina(GameTestHelper helper, float is, float ought, Object what) {
        helper.assertTrue(Math.abs(is - ought) < 1.0E-5F, what + " give " + is + ", not " + ought);
    }
}
