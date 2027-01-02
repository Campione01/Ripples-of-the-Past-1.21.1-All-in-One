package rotp.addons.scarymonsters.gametest;

import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ChoosePartPayload;
import rotp.addons.scarymonsters.DinosaurParts;
import rotp.addons.scarymonsters.DinosaurParts.Part;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.history.ProofItems;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder("scary_monsters_owner_death")
@PrefixGameTestTemplate(false)
public final class ScaryPartFormGameTests {
    private ScaryPartFormGameTests() {}

    // R775: a user an absolute time stop holds cannot change his live form; in a batch of its own, as the stop covers chunks
    @GameTest(template = "empty", batch = "scary_part_form_absolute_stop", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 100)
    public static void anAbsoluteStopHoldsThePartChoice(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var player = ScaryOwnerDeathGameTests.onlinePlayer(h, "ScaryPartsStop",
                    ScaryOwnerDeathGameTests.frame(h).origin, GameType.SURVIVAL);
            TimeStopState state = h.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
            // a stop with an owner, so it can really end: one held without a user outlives its test
            var stopper = net.minecraft.world.entity.EntityType.ZOMBIE.create(h.getLevel());
            stopper.moveTo(player.getX(), player.getY(), player.getZ(), 0.0F, 0.0F);
            stopper.setNoAi(true);
            h.assertTrue(h.getLevel().addFreshEntity(stopper), "Fixture: the stopper did not join");
            try {
                h.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player),
                        new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).status()
                        == StandPowerTransitions.Status.APPLIED, "Could not grant Scary Monsters");
                ScaryMonstersService.enableDinosaurForm(player);
                var before = player.getData(ScaryMonstersAddon.PARTS);
                h.assertTrue(state.tryPutInstance(TimeStopState.Instance.of(stopper.getId(), 200, 200,
                                new ChunkPos(player.blockPosition()), 1, stopper, "scary_part_form_test").withAbsolute(true))
                                && TimeStopRestrictions.isHeldByAbsoluteStop(player),
                        "Fixture: the absolute stop does not hold the user");
                h.assertTrue(!new ChoosePartPayload(Part.TORSO, Body.FLYING).apply(player)
                                && player.getData(ScaryMonstersAddon.PARTS).equals(before) && !player.mayFly(),
                        "A user an absolute time stop holds changed his form");
                state.endAbsoluteStopForDepartingOwner(stopper);
                h.assertTrue(!TimeStopRestrictions.isHeldByAbsoluteStop(player), "Fixture: the stop did not end");
                h.assertTrue(new ChoosePartPayload(Part.TORSO, Body.FLYING).apply(player) && player.mayFly(),
                        "The part choice did not come back once the stop ended");
            } finally {
                state.endAbsoluteStopForDepartingOwner(stopper);
                stopper.discard();
                ScaryMonstersService.cleanupAll(player);
                player.close();
            }
            h.succeed();
        });
    }

    // King Crimson puts the living body back without a word to the form: out of it, and back into it
    @GameTest(template = "empty", batch = "scary_part_form_put_back", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 100)
    public static void aBodyPutBackHasTheWingsOfThatMomentAlone(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var player = ScaryOwnerDeathGameTests.onlinePlayer(h, "ScaryPutBack",
                    ScaryOwnerDeathGameTests.frame(h).origin, GameType.SURVIVAL);
            try {
                h.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player),
                        new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).applied(), "Could not grant Scary Monsters");
                h.assertTrue(new ChoosePartPayload(Part.TORSO, Body.FLYING).apply(player) && !player.mayFly(),
                        "Fixture: the preset changed the player outside Dinosaur Form");
                var asHuman = EntityStateRestore.capture(player);
                ScaryMonstersService.enableDinosaurForm(player);
                h.assertTrue(player.mayFly(), "Fixture: the form has no wings");
                var asDinosaur = EntityStateRestore.capture(player);

                EntityStateRestore.restore(player, asHuman, ProofItems.STAY);
                EventHooks.firePlayerTickPre(player);
                h.assertTrue(!ScaryMonstersAddon.state(player).dinosaurForm() && !player.mayFly()
                                && DinosaurParts.effective(player).equals(DinosaurParts.RAPTOR),
                        "Put back to before his form the user still has its wings");
                EntityStateRestore.restore(player, asDinosaur, ProofItems.STAY);
                EventHooks.firePlayerTickPre(player);
                h.assertTrue(ScaryMonstersAddon.state(player).dinosaurForm() && player.mayFly(),
                        "Put back into his form the user has no wings");
            } finally {
                ScaryMonstersService.cleanupAll(player);
                player.close();
            }
            h.succeed();
        });
    }

    // R775: a player that is not a ServerPlayer (the own client's) breathes with an aquatic head too
    @GameTest(template = "empty", batch = "scary_part_form_client_breath", timeoutTicks = 40)
    public static void anAquaticHeadBreathesOnTheClientToo(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var feet = helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5D, 2.0D, 1.5D));
        player.setPos(feet);
        var eyes = net.minecraft.core.BlockPos.containing(player.getEyePosition());
        var level = helper.getLevel();
        var previous = level.getBlockState(eyes);
        try {
            level.setBlockAndUpdate(eyes, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
            player.setData(ScaryMonstersAddon.EFFECTIVE_PARTS, new DinosaurParts(Body.AQUATIC, Body.GROUND, Body.GROUND));
            player.baseTick();
            helper.assertTrue(player.isEyeInFluidType(NeoForgeMod.WATER_TYPE.value()), "Fixture missed the water");
            var event = new net.neoforged.neoforge.event.entity.living.LivingBreatheEvent(player, false, 1, 0);
            DinosaurParts.breathe(event);
            helper.assertTrue(event.canBreathe(), "An aquatic head drowned on the client side");
        }
        finally {
            level.setBlockAndUpdate(eyes, previous);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "scary_part_form", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 100)
    public static void mixedPartsStayWithTheRaptorAndNeverTakeOverAVessel(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var player = ScaryOwnerDeathGameTests.onlinePlayer(h, "ScaryParts",
                    ScaryOwnerDeathGameTests.frame(h).origin, GameType.SURVIVAL);
            ScaryDinosaurEntity host = null;
            try {
                var wings = new ChoosePartPayload(Part.TORSO, Body.FLYING);
                h.assertTrue(!wings.apply(player), "A non-user could select a form");
                h.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player),
                        new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).status()
                        == StandPowerTransitions.Status.APPLIED, "Could not grant Scary Monsters");
                double swim = player.getAttributeValue(NeoForgeMod.SWIM_SPEED);
                var parts = ScaryMonstersAddon.PARTS;
                h.assertTrue(player.getData(parts).equals(DinosaurParts.RAPTOR) && wings.apply(player)
                        && new ChoosePartPayload(Part.HEAD, null).apply(player) && !player.mayFly(),
                        "The preset changed the player outside Dinosaur Form");
                ScaryMonstersService.enableDinosaurForm(player);
                player.setHealth(10);
                new ChoosePartPayload(Part.TAIL, Body.AQUATIC).apply(player);
                var mix = new DinosaurParts(Body.AQUATIC, Body.FLYING, Body.AQUATIC);
                var saved = DinosaurParts.CODEC.encodeStart(NbtOps.INSTANCE, player.getData(parts)).getOrThrow();
                h.assertTrue(DinosaurParts.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(mix)
                        && player.mayFly() && player.getAttributeValue(NeoForgeMod.SWIM_SPEED) == swim * 1.5
                        && player.getHealth() == 10, "Mixed choices were lost, inactive or healed the user again");
                new ChoosePartPayload(Part.TAIL, null).apply(player);
                h.assertTrue(player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) == 0
                        && player.getAttributeValue(NeoForgeMod.SWIM_SPEED) == swim && player.mayFly(),
                        "Changing the tail kept its old trait or cleared the wings");
                var selected = player.getData(parts);
                ScaryMonstersService.disableDinosaurForm(player, true);
                h.assertTrue(!player.mayFly() && player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) == 1
                        && selected.equals(player.getData(parts)), "Reverting must clear traits and retain the preset");

                ScaryMonstersService.convert(new UUID(775, 4), player, DinosaurKinds.get(false, DinosaurKinds.id("triceratops")));
                host = (ScaryDinosaurEntity) player.getVehicle();
                h.assertTrue(host != null && PlayerVessels.isBound(player)
                        && !new ChoosePartPayload(Part.TORSO, Body.GROUND).apply(player)
                        && player.getVehicle() == host && selected.equals(player.getData(parts)),
                        "A part choice changed a forced possession or the captive's preset");
            } finally {
                if (host != null) {
                    ScaryMonstersService.releasePossessedPlayer(player, host);
                    host.discard();
                }
                ScaryMonstersService.cleanupAll(player);
                player.close();
            }
            h.succeed();
        });
    }
}
