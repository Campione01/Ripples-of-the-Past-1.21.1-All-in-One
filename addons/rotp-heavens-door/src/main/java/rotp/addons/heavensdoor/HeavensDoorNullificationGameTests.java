package rotp.addons.heavensdoor;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.heavensdoor.network.BookCommand;
import rotp.addons.heavensdoor.state.BookCommandLeaseService;
import rotp.addons.heavensdoor.state.BookState;
import rotp.addons.heavensdoor.state.BookStateRules;
import rotp.addons.heavensdoor.state.BookStateService;
import rotp.addons.heavensdoor.state.WrittenCommandService;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * R773 HD1 and HD2 on the core's Stand nullification. Each test posts around the cell's own centre (radius 2), keeps the
 * writers out of the box, and runs in a batch of its own: the sweep clears the effects of the players in the box.
 */
@GameTestHolder(HeavensDoorAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeavensDoorNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private HeavensDoorNullificationGameTests() {}

    // R773 HD1: another writer's book and torn page on a creature in range end through the book's own clear; the caster's
    // own writer's book and a book out of the box stay.
    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40,
            batch = "rotp_hd_nullification_book")
    public static void nullificationEndsAnotherWritersBookAndPagesInRange(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper, () -> nullificationEndsAnotherWritersBookAndPagesInRangeInArea(helper));
    }

    private static void nullificationEndsAnotherWritersBookAndPagesInRangeInArea(GameTestHelper helper) {
        ServerPlayer other = HeavensDoorOwnerRulesGameTests.owner(helper, "HdNullOther");
        ServerPlayer caster = HeavensDoorOwnerRulesGameTests.owner(helper, "HdNullCaster");
        Cow inRange = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 2);
        Cow casters = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        Cow outside = helper.spawnWithNoFreeWill(EntityType.COW, 7, 2, 2);
        try {
            Vec3 centre = helper.absoluteVec(new Vec3(3.5D, 2.0D, 2.5D));
            float fullHealth = inRange.getMaxHealth();
            Vec3 post = inRange.position().add(-3.0D, 0.0D, 0.0D);
            other.setPos(post);
            caster.setPos(casters.position().add(0.0D, 0.0D, 3.0D));
            helper.assertTrue(BookStateService.markFromHit(HeavensDoorAddon.controller(other), inRange)
                            && BookStateService.tearPage(other, inRange)
                            && BookStateService.markFromHit(HeavensDoorAddon.controller(caster), casters)
                            && BookStateService.tearPage(caster, casters),
                    "Fixture: a book or a page was refused");
            other.setPos(outside.position().add(-3.0D, 0.0D, 0.0D));
            helper.assertTrue(BookStateService.markFromHit(HeavensDoorAddon.controller(other), outside)
                            && BookStateService.tearPage(other, outside),
                    "Fixture: the book or the page out of the box was refused");
            other.setPos(post);
            helper.assertTrue(HeavensDoorAddon.bookState(inRange).active() && HeavensDoorAddon.bookState(inRange).hasPages()
                            && inRange.hasEffect(HeavensDoorAddon.BOOK_EFFECT)
                            && inRange.hasEffect(HeavensDoorAddon.FORGOT_SECOND_HAND)
                            && inRange.getMaxHealth() < fullHealth,
                    "Fixture: the book and its page did not take hold on the creature in range");

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            BookState ended = HeavensDoorAddon.bookState(inRange);
            helper.assertTrue(!ended.active() && !inRange.hasEffect(HeavensDoorAddon.BOOK_EFFECT),
                    "Another writer's book on a creature in range did not close");
            helper.assertTrue(!ended.hasPages() && !inRange.hasEffect(HeavensDoorAddon.FORGOT_SECOND_HAND)
                            && inRange.getMaxHealth() == fullHealth,
                    "Another writer's torn page on a creature in range was not taken back: max health "
                            + inRange.getMaxHealth() + " of " + fullHealth);
            helper.assertTrue(HeavensDoorAddon.bookState(casters).active() && HeavensDoorAddon.bookState(casters).hasPages(),
                    "The caster's own book or page ended");
            helper.assertTrue(HeavensDoorAddon.bookState(outside).active() && HeavensDoorAddon.bookState(outside).hasPages(),
                    "A book or a page out of the box ended");
            helper.succeed();
        }
        finally {
            inRange.discard();
            casters.discard();
            outside.discard();
            HeavensDoorOwnerRulesGameTests.close(other);
            HeavensDoorOwnerRulesGameTests.close(caster);
        }
    }

    // Owner #856: nobody whom another power keeps safe becomes a book, and nobody writes into one who has become proof since.
    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40, batch = "rotp_hd_proof")
    public static void whoeverIsProofBecomesNoBook(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper, () -> whoeverIsProofBecomesNoBookInArea(helper));
    }

    private static void whoeverIsProofBecomesNoBookInArea(GameTestHelper helper) {
        ServerPlayer writer = HeavensDoorOwnerRulesGameTests.owner(helper, "HdProofWriter");
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 2);
        ResourceLocation id = HeavensDoorAddon.id("test_proof");
        boolean[] proof = {true};
        try (var registration = PowerEffectImmunity.register(id, 100, new PowerEffectImmunity.Provider() {
            @Override
            public PowerEffectImmunity.Mode mode() {
                return PowerEffectImmunity.Mode.VOID;
            }

            @Override
            public boolean protects(Entity entity) {
                return entity == target && proof[0];
            }

            @Override
            public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
                return PowerEffectImmunity.Verdict.VOID;
            }

            @Override
            public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
                return PowerEffectImmunity.Verdict.VOID;
            }
        })) {
            writer.setPos(target.position().add(-2.0D, 0.0D, 0.0D));
            PowerEffectImmunity.protect(id, target);
            helper.assertTrue(!BookStateService.markFromHit(HeavensDoorAddon.controller(writer), target)
                            && !target.hasEffect(HeavensDoorAddon.BOOK_EFFECT) && !HeavensDoorAddon.bookState(target).active(),
                    "Whoever is proof became a book");
            proof[0] = false;
            helper.assertTrue(BookStateService.markFromHit(HeavensDoorAddon.controller(writer), target)
                    && BookStateService.ownedBookTarget(writer, target) == target, "Control: an ordinary creature became no book");
            proof[0] = true;
            helper.assertTrue(BookStateService.ownedBookTarget(writer, target) == null && !BookStateService.tearPage(writer, target),
                    "The writer still writes into whoever has become proof");
            helper.succeed();
        }
        finally {
            target.discard();
            HeavensDoorOwnerRulesGameTests.close(writer);
        }
    }

    // The owner, R775: the tenth page, with which one forgets one's Stand, does not take it from a user who has the whole
    // Saint's Corpse; it does as soon as a part is gone.
    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40,
            batch = "rotp_hd_whole_corpse")
    public static void whoeverHasTheWholeCorpseForgetsNoStand(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper, () -> whoeverHasTheWholeCorpseForgetsNoStandInArea(helper));
    }

    private static void whoeverHasTheWholeCorpseForgetsNoStandInArea(GameTestHelper helper) {
        ServerPlayer writer = HeavensDoorOwnerRulesGameTests.owner(helper, "HdWholeWriter");
        ServerPlayer target = HeavensDoorOwnerRulesGameTests.owner(helper, "HdWholeTarget");
        try {
            target.setPos(helper.absoluteVec(new Vec3(3.5D, 2.0D, 2.5D)));
            writer.setPos(target.position().add(-2.0D, 0.0D, 0.0D));
            answerForTheCorpse();
            WITH_THE_WHOLE_CORPSE.add(target.getUUID());
            helper.assertTrue(BookStateService.markFromHit(HeavensDoorAddon.controller(writer), target),
                    "Fixture: the book was refused");
            for (int page = 1; page <= BookStateRules.MAX_PAGES; page++) {
                helper.assertTrue(BookStateService.tearPage(writer, target), "Fixture: page " + page + " was refused");
            }
            helper.assertTrue(target.hasEffect(HeavensDoorAddon.FORGOT_BREAK),
                    "Fixture: the ninth page made the target forget nothing");
            helper.assertTrue(!target.hasEffect(HeavensDoorAddon.FORGOT_STAND),
                    "The last page took the Stand from one who has the whole corpse");

            WITH_THE_WHOLE_CORPSE.remove(target.getUUID());
            // an open book renews what its pages do every 20 ticks
            target.tickCount = 20;
            BookStateService.tick(target);
            helper.assertTrue(target.hasEffect(HeavensDoorAddon.FORGOT_STAND),
                    "The last page does not take the Stand when the corpse is whole no longer");
            WITH_THE_WHOLE_CORPSE.add(target.getUUID());
            BookStateService.tick(target);
            helper.assertTrue(!target.hasEffect(HeavensDoorAddon.FORGOT_STAND),
                    "The Stand stayed forgotten when the corpse was whole again");
            helper.succeed();
        }
        finally {
            WITH_THE_WHOLE_CORPSE.clear();
            HeavensDoorOwnerRulesGameTests.close(target);
            HeavensDoorOwnerRulesGameTests.close(writer);
        }
    }

    private static final Set<UUID> WITH_THE_WHOLE_CORPSE = new HashSet<>();
    private static boolean answersForTheCorpse;

    // D4C, whose the corpse is, is not in this module's test server, and there can be only one to answer.
    private static void answerForTheCorpse() {
        if (answersForTheCorpse) {
            return;
        }
        answersForTheCorpse = true;
        SaintCorpseHolders.register(HeavensDoorAddon.id("gametest_corpse"), new SaintCorpseHolders.Corpse() {
            @Override
            public boolean isWholeWith(LivingEntity body) {
                return WITH_THE_WHOLE_CORPSE.contains(body.getUUID());
            }

            @Override
            public boolean dropOnePart(LivingEntity body) {
                return false;
            }
        });
    }

    // R773 HD2: another writer's written commands and command leases on a creature in range are released, and a creature that
    // is not a player loses Cannot Move and Self Harm no writer keeps; the caster's own and those out of the box stay.
    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40,
            batch = "rotp_hd_nullification_commands")
    public static void nullificationReleasesAnotherWritersCommandsInRange(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper, () -> nullificationReleasesAnotherWritersCommandsInRangeInArea(helper));
    }

    private static void nullificationReleasesAnotherWritersCommandsInRangeInArea(GameTestHelper helper) {
        ServerPlayer other = HeavensDoorOwnerRulesGameTests.owner(helper, "HdNullOther");
        ServerPlayer caster = HeavensDoorOwnerRulesGameTests.owner(helper, "HdNullCaster");
        Cow inRange = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 2);
        Cow casters = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        Cow outside = helper.spawnWithNoFreeWill(EntityType.COW, 7, 2, 2);
        Cow bare = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 3);
        try {
            Vec3 centre = helper.absoluteVec(new Vec3(3.5D, 2.0D, 2.5D));
            other.setPos(inRange.position().add(-3.0D, 0.0D, 0.0D));
            caster.setPos(casters.position().add(0.0D, 0.0D, 3.0D));
            for (BookCommand command : new BookCommand[]{BookCommand.FREEZE, BookCommand.BLINDNESS_TOGGLE,
                    BookCommand.SELF_HARM_TOGGLE}) {
                helper.assertTrue(WrittenCommandService.apply(other, inRange, command)
                                && WrittenCommandService.apply(other, outside, command),
                        "Fixture: " + command + " was refused");
            }
            helper.assertTrue(WrittenCommandService.apply(caster, casters, BookCommand.FREEZE)
                            && BookCommandLeaseService.toggleBehavior(inRange, other)
                            && BookCommandLeaseService.toggleCombat(inRange, caster, other)
                            && BookCommandLeaseService.toggleBehavior(outside, other)
                            && BookCommandLeaseService.toggleBehavior(casters, caster),
                    "Fixture: a written command or a lease was refused");
            bare.addEffect(new MobEffectInstance(HeavensDoorAddon.CANNOT_MOVE, 600));
            bare.addEffect(new MobEffectInstance(HeavensDoorAddon.KYS_EFFECT, 600));

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(!inRange.hasEffect(HeavensDoorAddon.CANNOT_MOVE)
                            && !inRange.hasEffect(HeavensDoorAddon.KYS_EFFECT)
                            && !inRange.hasEffect(HeavensDoorAddon.BLINDNESS_ENTITY_EFFECT)
                            && !inRange.getData(HeavensDoorAddon.WRITTEN_COMMAND_STATE).has(BookCommand.FREEZE),
                    "Another writer's written commands on a creature in range were not released");
            helper.assertTrue(!HeavensDoorAddon.bookCommandState(inRange).combatActive()
                            && !HeavensDoorAddon.bookCommandState(inRange).behaviorActive(),
                    "Another writer's combat or behavior lease on a creature in range was not released");
            helper.assertTrue(!bare.hasEffect(HeavensDoorAddon.CANNOT_MOVE) && !bare.hasEffect(HeavensDoorAddon.KYS_EFFECT),
                    "Cannot Move or Self Harm that no writer keeps stayed on a creature that is not a player");
            helper.assertTrue(casters.hasEffect(HeavensDoorAddon.CANNOT_MOVE)
                            && HeavensDoorAddon.bookCommandState(casters).behaviorActive(),
                    "The caster's own command or lease was released");
            helper.assertTrue(outside.hasEffect(HeavensDoorAddon.CANNOT_MOVE) && outside.hasEffect(HeavensDoorAddon.KYS_EFFECT)
                            && outside.hasEffect(HeavensDoorAddon.BLINDNESS_ENTITY_EFFECT)
                            && HeavensDoorAddon.bookCommandState(outside).behaviorActive(),
                    "A command or a lease out of the box was released");
            helper.succeed();
        }
        finally {
            inRange.discard();
            casters.discard();
            outside.discard();
            bare.discard();
            HeavensDoorOwnerRulesGameTests.close(other);
            HeavensDoorOwnerRulesGameTests.close(caster);
        }
    }
}
