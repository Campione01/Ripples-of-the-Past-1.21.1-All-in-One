package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.EpitaphTargeting;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClip;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipChooser;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.ClipEvent;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.Kind;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;
import rotp.addons.kingcrimson.epitaph.human.PlayerHostility;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.PacketBytes;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.addons.kingcrimson.network.EpitaphPhantomFramePayload;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Epitaph in the manga form with somebody under the crosshair (decided 2026-12-30): a creature or a player pointed at is
 * foreseen for its own sake, whatever happens to it and whatever it does; only a blow that lands on the one who foresees comes
 * first; and a clip about that one binds nobody. Each press is the key, with the one under the crosshair found along the look.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphAimedGameTests {
    private static final int PRESS_AT = 5;
    private static final short EPITAPH_KEY = 31;
    private static final String EPITAPH = "kingcrimson_epitaph";

    private KingCrimsonEpitaphAimedGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_cow")
    public static void aCowPointedAtIsForeseenForItsOwnSake(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-cow");
        var cow = scene.mob(EntityType.COW, 8.5D, 2.5D);
        var beside = scene.mob(EntityType.PIG, 9.5D, 5.5D);
        press(scene, cow, 0.5D, () -> {}, session -> {
            clipAbout(scene, session, cow);
            Set<Integer> shown = shown(scene.user);
            helper.assertTrue(shown.contains(cow.getId()) && !shown.contains(beside.getId()),
                    "The clip shows " + shown + ", the cow is " + cow.getId() + ", the pig beside it " + beside.getId());
            fixesNothing(scene);
            scene.finish("A cow pointed at is foreseen for its own sake");
        });
    }

    // His foreseen self goes for the zombie that is set on him, and the sweep of his sword strikes the sheep a little behind it.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_struck")
    public static void aSheepHisForeseenSelfStrikesIsShownAndNotBound(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-struck");
        var user = scene.user;
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        var zombie = scene.sturdy(scene.hunter(EntityType.ZOMBIE, 5.5D, 2.5D));
        zombie.setNoAi(true);
        var sheep = scene.sturdy(scene.mob(EntityType.SHEEP, 6.2D, 3.6D));
        sheep.setNoAi(true);
        press(scene, sheep, 0.6D, () -> {}, session -> {
            ClipEvent chosen = clipAbout(scene, session, sheep);
            helper.assertTrue(chosen.kind() == Kind.HIT && chosen.attacker().equals(ActorKey.of(user)),
                    "The sheep his foreseen self strikes is not shown struck by him: " + told(session));
            helper.assertTrue(sheep.getHealth() == sheep.getMaxHealth() && shown(user).contains(sheep.getId()),
                    "The real sheep has " + sheep.getHealth() + " health, or is not shown");
            fixesNothing(scene);
            scene.finish("A sheep his foreseen self strikes is shown and not bound");
        });
    }

    // Too far for his foreseen self to know of it at the press: it is after nobody. In some futures it wanders up to him, they
    // fight, and a blow of its that lands is what he is shown.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_enderman")
    public static void anEndermanNobodyLookedAtIsForeseen(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-enderman", 34, 8);
        var enderman = scene.mob(EntityType.ENDERMAN, 29.5D, 2.5D);
        // straight ahead he would look it in the face until the press
        look(scene.user, scene.spot(2.5D, 2.0D, 6.5D));
        press(scene, enderman, 0.8D, () -> {}, session -> {
            helper.assertTrue(enderman.getTarget() == null, "Setup: the enderman is after " + enderman.getTarget());
            ClipEvent chosen = EpitaphClipChooser.chosen(session.decision().events(), session.decision().clip());
            helper.assertTrue(chosen != null && (chosen.victim() == enderman.getId() || chosen.kind() == Kind.HIT
                    && chosen.attacker().equals(ActorKey.of(enderman))) && fated(scene, enderman) == 0,
                    "The enderman is not what is shown, or is bound: " + told(session));
            scene.finish("An enderman nobody looked at is foreseen");
        });
    }

    // Farther than a zombie sets on a player from: it is after the villager, and he is no part of it.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_zombie")
    public static void aZombieThatGoesForAVillagerIsShownAtIt(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-zombie", 48, 8);
        var zombie = scene.mob(EntityType.ZOMBIE, 41.5D, 2.5D);
        var villager = scene.sturdy(scene.mob(EntityType.VILLAGER, 43.5D, 2.5D));
        villager.setNoAi(true);
        zombie.setTarget(villager);
        press(scene, zombie, 1.0D, () -> {}, session -> {
            ClipEvent chosen = clipAbout(scene, session, zombie);
            helper.assertTrue(chosen.kind() == Kind.STRIKE && chosen.op() instanceof RecordedOp.Damage hit
                    && hit.victim().equals(ActorKey.of(villager)), "The zombie's blow at the villager is not what is shown: "
                            + session.clipSummary());
            helper.assertTrue(shown(scene.user).containsAll(Set.of(zombie.getId(), villager.getId())),
                    "The clip shows " + shown(scene.user) + " and not both the zombie and the villager");
            fixesNothing(scene);
            scene.finish("A zombie that goes for a villager is shown at it");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_friend")
    public static void aPlayerWhoIsNoFoeIsForeseen(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-friend");
        ServerPlayer friend = scene.other("kc-aimed-him", 8.5D, 2.5D);
        press(scene, friend, 1.0D, () -> {}, session -> {
            helper.assertTrue(session.isFriend(friend) && !PlayerHostility.hostile(friend, scene.user), "Setup: the player is a foe");
            clipAbout(scene, session, friend);
            helper.assertTrue(shown(scene.user).contains(friend.getId()), "The player pointed at is not shown");
            fixesNothing(scene);
            scene.finish("A player who is no foe is foreseen");
        });
    }

    // A clip may now be about another player's death: what they carry stays theirs to know.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_bag")
    public static void anotherPlayersDeathDoesNotOpenTheirBag(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-bag");
        scene.steadyHealth();
        ServerPlayer friend = scene.other("kc-aimed-bearer", 8.5D, 2.5D);
        friend.getInventory().setItem(20, new ItemStack(Items.DIAMOND, 7));
        friend.setHealth(1.0F);
        var zombie = scene.sturdy(scene.mob(EntityType.ZOMBIE, 18.5D, 2.5D));
        zombie.setTarget(friend);
        List<Integer> dropped = new ArrayList<>();
        press(scene, friend, 1.0D, () -> {}, session -> {
            // whether the clip is about the death or about the zombie coming for him next, it holds what lay there by its end
            EpitaphClip clip = session.decision().clip();
            for (RecordedOp.Death death : KingCrimsonEpitaphFixture.ops(session, RecordedOp.Death.class)) {
                if (death.victim().equals(ActorKey.of(friend))
                        && KingCrimsonEpitaphFixture.tickOf(session, death) < clip.start() + clip.length()) {
                    death.drops().forEach(drop -> dropped.add(drop.child().id()));
                }
            }
            helper.assertTrue(!dropped.isEmpty(), "Setup: by the end of the clip the player has not died with things dropped: "
                    + session.clipSummary());
        });
        helper.onEachTick(() -> scene.guarded(() -> {
            // the clip's frames go out a few a tick: asked once the last of them has
            if (dropped.isEmpty() || EpitaphClipFates.pendingFrames(scene.user.getUUID()) > 0) {
                return;
            }
            Set<Integer> shown = shown(scene.user);
            helper.assertTrue(shown.contains(friend.getId()) && dropped.stream().noneMatch(shown::contains),
                    "The clip shows " + shown + ", the player is " + friend.getId() + ", what they carried " + dropped);
            dropped.clear();
            scene.finish("Another player's death does not open their bag");
        }));
    }

    // Two ledges with a pit of three blocks between: the pig comes for the carrot in his hand and walks over the edge.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_edge")
    public static void aCreatureThatWalksOverAnEdgeIsShownFalling(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-edge");
        var user = scene.user;
        for (int x = 0; x <= 16; x++) {
            for (int y = 2; y <= 4; y++) {
                for (int z = 0; z <= 5; z++) {
                    if (x <= 3 || x >= 7) {
                        scene.level.setBlockAndUpdate(scene.absolute(x, y, z), Blocks.STONE.defaultBlockState());
                    }
                }
            }
        }
        Vec3 ledge = scene.spot(2.5D, 5.0D, 2.5D);
        user.teleportTo(ledge.x, ledge.y, ledge.z);
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CARROT));
        Pig pig = scene.mob(EntityType.PIG, 12.0D, 2.5D);
        Vec3 far = scene.spot(12.0D, 5.0D, 2.5D);
        pig.moveTo(far.x, far.y, far.z, 90.0F, 0.0F);
        // slow enough to come to the edge after a clip can be cut
        pig.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.16D);
        press(scene, pig, 0.4D, () -> {}, session -> {
            var track = session.record().track(pig.getId());
            ClipEvent chosen = clipAbout(scene, session, pig);
            helper.assertTrue(chosen.kind() == Kind.FALL && track.frame(chosen.hit() - 1).y() - track.frame(chosen.effectEnd()).y() > 2.9D
                    && chosen.causeStart() == chosen.hit() - EpitaphClip.WIND_UP_TICKS, "The pig that walks off the ledge is not shown"
                            + " doing it: " + session.clipSummary() + ", its track " + KingCrimsonEpitaphClipGameTests.describe(track));
            fixesNothing(scene);
            scene.finish("A creature that walks over an edge is shown falling");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_sleeper")
    public static void aSleepingVillagerIsShownAsleep(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-sleeper");
        var villager = scene.mob(EntityType.VILLAGER, 6.5D, 2.5D);
        villager.setNoAi(true);
        BlockPos head = scene.absolute(6, 2, 2);
        var bed = Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        scene.level.setBlock(head.west(), bed.setValue(BedBlock.PART, BedPart.FOOT), 18);
        scene.level.setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), 18);
        villager.startSleeping(head);
        press(scene, villager, 0.1D, () -> {}, session -> {
            helper.assertTrue(villager.isSleeping(), "Setup: the villager is awake");
            ClipEvent chosen = clipAbout(scene, session, villager);
            helper.assertTrue(chosen.kind() == Kind.QUIET
                    && session.room().info(ActorKey.of(villager)).entity.getPose() == Pose.SLEEPING,
                    "A villager who sleeps on is shown as " + session.clipSummary());
            fixesNothing(scene);
            scene.finish("A sleeping villager is shown asleep");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_rides")
    public static void aTargetThatRidesIsShownInItsSeat(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-rides");
        var villager = scene.mob(EntityType.VILLAGER, 7.5D, 2.5D);
        Vec3 at = scene.spot(7.5D, 2.0D, 2.5D);
        Boat boat = scene.thing(new Boat(scene.level, at.x, at.y, at.z));
        helper.assertTrue(villager.startRiding(boat, true), "Setup: the villager is not in the boat");
        press(scene, villager, 1.5D, () -> {}, session -> {
            clipAbout(scene, session, villager);
            helper.assertTrue(shown(scene.user).containsAll(Set.of(villager.getId(), boat.getId())),
                    "The clip shows " + shown(scene.user) + " and not both the villager and the boat");
            fixesNothing(scene);
            scene.finish("A target that rides is shown in its seat");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_unloaded")
    public static void aTargetGoneFromTheWorldBeforeTheClipIsNotShown(GameTestHelper helper) {
        gone(helper, "kc-aimed-unloaded", pig -> pig.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK),
                "A target gone from the world before the clip is not shown");
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_dead")
    public static void aTargetThatDiesBeforeTheClipIsNotShown(GameTestHelper helper) {
        gone(helper, "kc-aimed-dead", Pig::kill, "A target that dies before the clip is not shown");
    }

    private static void gone(GameTestHelper helper, String name, Consumer<Pig> end, String title) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, name);
        Pig pig = scene.mob(EntityType.PIG, 8.5D, 2.5D);
        press(scene, pig, 0.4D, () -> end.accept(pig), session -> {
            helper.assertTrue(session.decision() != null && session.decision().events().isEmpty()
                    && session.decision().clip().equals(EpitaphClip.NONE), "Of a pig that is no more is shown " + session.clipSummary());
            fixesNothing(scene);
            scene.finish(title);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_nobody")
    public static void withNobodyUnderTheCrosshairACreatureNearIsNothing(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-nobody");
        var pig = scene.mob(EntityType.PIG, 5.5D, 6.5D);
        press(scene, null, 0.0D, () -> {}, session -> {
            helper.assertTrue(session.record().track(pig.getId()) == null && session.decision().events().isEmpty()
                    && session.decision().clip().equals(EpitaphClip.NONE), "A pig he did not point at is foreseen: "
                            + session.clipSummary());
            fixesNothing(scene);
            scene.finish("With nobody under the crosshair a creature near is nothing");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_threat")
    public static void aBlowThatLandsOnHimIsShownBeforeTheCreaturePointedAt(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-threat");
        scene.noReflexErase();
        var user = scene.user;
        endures(user);
        var zombie = scene.sturdy(scene.hunter(EntityType.ZOMBIE, 10.5D, 2.5D));
        var pig = scene.mob(EntityType.PIG, 6.5D, 5.5D);
        press(scene, pig, 0.4D, () -> {}, session -> {
            var decision = session.decision();
            ClipEvent chosen = EpitaphClipChooser.chosen(decision.events(), decision.clip());
            helper.assertTrue(chosen != null && chosen.victim() == user.getId() && chosen.kind() == Kind.HIT
                    && chosen.attacker().equals(ActorKey.of(zombie)), "The zombie's blow on him is not what is shown: " + session.clipSummary());
            int least = decision.events().stream().filter(event -> event.kind() == Kind.HIT && event.victim() == user.getId())
                    .mapToInt(ClipEvent::score).min().orElse(0);
            int most = decision.events().stream().filter(event -> event.victim() == pig.getId()).mapToInt(ClipEvent::score).max().orElse(0);
            helper.assertTrue(most > 0 && most < least, "The pig's own doings are worth up to " + most + ", a blow on him from " + least);
            helper.assertTrue(fated(scene, user) > 0 && fated(scene, pig) == 0 && shown(user).contains(pig.getId()),
                    "Of the blow " + fated(scene, user) + " nodes are fixed on him, on the pig " + fated(scene, pig)
                            + ", or the pig is not shown");
            scene.finish("A blow that lands on him is shown before the creature pointed at");
        });
    }

    // Six blocks of water stop every arrow of the skeleton behind him, and hide neither from the other.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_missing")
    public static void aFarSkeletonThatMissesHimDoesNotTakeTheClip(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-missing", 30, 8);
        var user = scene.user;
        Vec3 stand = scene.spot(17.5D, 2.0D, 2.5D);
        user.teleportTo(stand.x, stand.y, stand.z);
        // water in blocks that stop nothing, put there without an update: it does not flow while the test lasts
        var water = Blocks.GLOW_LICHEN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true)
                .setValue(BlockStateProperties.WATERLOGGED, true);
        for (int x = 9; x <= 14; x++) {
            for (int y = 2; y <= 6; y++) {
                for (int z = -1; z <= 8; z++) {
                    scene.level.setBlock(scene.absolute(x, y, z), water, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
        // a fence keeps it from coming into the water and through it
        for (int z = -1; z <= 8; z++) {
            scene.level.setBlockAndUpdate(scene.absolute(7, 2, z), Blocks.OAK_FENCE.defaultBlockState());
        }
        var skeleton = scene.hunter(EntityType.SKELETON, 4.5D, 2.5D);
        skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        var cow = scene.mob(EntityType.COW, 22.5D, 2.5D);
        press(scene, cow, 0.7D, () -> {}, session -> {
            var decision = session.decision();
            var misses = decision.events().stream().filter(event -> event.victim() == user.getId()).toList();
            helper.assertTrue(misses.stream().allMatch(event -> event.kind() == Kind.DODGE) && misses.stream().anyMatch(
                    event -> EpitaphClipChooser.placeable(event, decision.lived(), decision.decidedAt())),
                    "Setup: the skeleton does not miss him where a clip could show it: " + misses.stream().map(ClipEvent::kind).toList());
            clipAbout(scene, session, cow);
            scene.finish("A far skeleton that misses him does not take the clip");
        });
    }

    // Fenced in, so that he cannot run from it: it comes from behind and goes off beside him.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_creeper")
    public static void aCreeperThatWillHurtHimTakesTheClip(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-creeper");
        scene.noReflexErase();
        var user = scene.user;
        endures(user);
        Vec3 stand = scene.spot(10.5D, 2.0D, 2.5D);
        user.teleportTo(stand.x, stand.y, stand.z);
        for (int x = 9; x <= 11; x++) {
            for (int z = 1; z <= 3; z++) {
                if (x != 10 || z != 2) {
                    scene.level.setBlockAndUpdate(scene.absolute(x, 2, z), Blocks.OAK_FENCE.defaultBlockState());
                }
            }
        }
        var creeper = scene.sturdy(scene.hunter(EntityType.CREEPER, 2.5D, 2.5D));
        var cow = scene.mob(EntityType.COW, 15.5D, 2.5D);
        press(scene, cow, 1.35D, () -> {}, session -> {
            var decision = session.decision();
            ClipEvent chosen = EpitaphClipChooser.chosen(decision.events(), decision.clip());
            helper.assertTrue(chosen != null && chosen.victim() == user.getId() && chosen.kind() == Kind.HIT
                    && chosen.attacker().equals(ActorKey.of(creeper)), "The creeper that hurts him is not what is shown: "
                            + session.clipSummary());
            helper.assertTrue(fated(scene, user) > 0 && fated(scene, cow) == 0, "Of the blast " + fated(scene, user)
                    + " nodes are fixed on him, on the cow " + fated(scene, cow));
            scene.finish("A creeper that will hurt him takes the clip");
        });
    }

    // Struck in the room, a bystander fights back: with his fists, though a bow is in his hotbar and he has a Stand.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_unseen")
    public static void aBystanderShowsNothingThatCannotBeSeenOnThem(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-unseen");
        ServerPlayer friend = scene.other("kc-aimed-quiet", 8.5D, 2.5D);
        endures(friend);
        friend.getInventory().setItem(3, new ItemStack(Items.BOW));
        friend.getInventory().setItem(20, new ItemStack(Items.ARROW, 16));
        var stand = scene.base.kingCrimson(friend, 4);
        stand.getPowerType().forceUnsummon(friend, stand);
        look(friend, scene.spot(12.5D, 3.6D, 2.5D));
        var zombie = scene.sturdy(scene.mob(EntityType.ZOMBIE, 12.5D, 2.5D));
        zombie.setTarget(friend);
        press(scene, friend, 1.0D, () -> {}, session -> {
            helper.assertTrue(!stand.isSummoned(), "Setup: his Stand is out");
            ItemStack held = ((ServerPlayer) session.room().info(ActorKey.of(friend)).entity).getMainHandItem();
            boolean shot = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Spawn.class).stream()
                    .anyMatch(op -> op.actor().equals(ActorKey.of(friend)));
            boolean called = KingCrimsonEpitaphFixture.ops(session, RecordedOp.StandSummon.class).stream()
                    .anyMatch(op -> op.user().equals(ActorKey.of(friend)));
            helper.assertTrue(held.isEmpty() && !shot && !called, "Of the bystander is shown what nobody could know: in hand " + held
                    + ", a shot " + shot + ", his Stand " + called);
            helper.assertTrue(KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream().anyMatch(
                    hit -> hit.victim().equals(ActorKey.of(zombie)) && hit.actor().equals(ActorKey.of(friend))),
                    "Setup: in the room he did not strike the zombie that struck him");
            clipAbout(scene, session, friend);
            scene.finish("A bystander shows nothing that cannot be seen on them");
        });
    }

    private static void endures(LivingEntity body) {
        body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0D);
        body.setHealth(200.0F);
    }

    // Until 2026-12-31 one who rode was left out of the room, and saw nothing whatever came at them.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_rider_horse")
    public static void oneOnAHorseForeseesABlowAndIsFatedAsOnFoot(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-rider-horse");
        scene.noReflexErase();
        var user = scene.user;
        endures(user);
        var horse = scene.mob(EntityType.HORSE, 2.5D, 2.5D);
        horse.setTamed(true);
        horse.equipSaddle(new ItemStack(Items.SADDLE), null);
        helper.assertTrue(user.startRiding(horse, true), "Setup: the user is not on the horse");
        var zombie = scene.sturdy(scene.hunter(EntityType.ZOMBIE, 10.5D, 6.5D));
        press(scene, null, 0.0D, () -> {}, session -> {
            ClipEvent chosen = clipAbout(scene, session, user);
            helper.assertTrue(chosen.attacker().equals(ActorKey.of(zombie)) && fated(scene, user) > 0 && fated(scene, horse) == 0,
                    "Of " + told(session) + " " + fated(scene, user) + " nodes are fixed on the user, on the horse " + fated(scene, horse));
            stillRides(scene, horse, zombie);
            scene.finish("One on a horse foresees a blow and is fated as on foot");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_rider_boat")
    public static void oneInAnotherPlayersBoatForeseesTheirDeath(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-rider-boat");
        scene.noReflexErase();
        var user = scene.user;
        Vec3 at = scene.spot(2.5D, 2.0D, 2.5D);
        Boat boat = scene.thing(new Boat(scene.level, at.x, at.y, at.z));
        ServerPlayer friend = scene.other("kc-rider-steers", 2.5D, 2.5D);
        helper.assertTrue(friend.startRiding(boat, true) && user.startRiding(boat, true) && boat.getControllingPassenger() == friend,
                "Setup: the user does not sit in the boat of the other player");
        var zombie = scene.sturdy(scene.hunter(EntityType.ZOMBIE, 10.5D, 6.5D));
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(100.0D);
        press(scene, null, 0.0D, () -> {}, session -> {
            helper.assertTrue(clipAbout(scene, session, user).kind() == Kind.DEATH, "The blow that kills him is not what is shown: "
                    + told(session));
            // a foreseen death fixes nothing, as on foot
            fixesNothing(scene);
            helper.assertTrue(session.record().track(friend.getId()) != null && EpitaphClipView.leftOut(user, friend),
                    "The player at the paddles is not lived, or is drawn beside the one who is there");
            stillRides(scene, boat, zombie);
            helper.assertTrue(seatedOn(user, boat).equals(List.of(friend.getId(), user.getId())), "In the clip sit in the boat "
                    + seatedOn(user, boat) + ", not " + friend.getId() + " before " + user.getId());
            scene.finish("One in another player's boat foresees their death");
        });
    }

    // A Stand is no root of a room: he is lived in the seat it gives him.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_rider_stand")
    public static void oneOnAStandForeseesABlowInTheirSeat(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-rider-stand");
        scene.noReflexErase();
        var user = scene.user;
        endures(user);
        var stand = scene.base.kingCrimson(scene.other("kc-rider-bearer", 4.5D, 2.5D), 4).getSummonedStandEntity();
        helper.assertTrue(user.startRiding(stand, true), "Setup: the user is not on the Stand");
        var zombie = scene.sturdy(scene.hunter(EntityType.ZOMBIE, 10.5D, 6.5D));
        press(scene, null, 0.0D, () -> {}, session -> {
            ClipEvent chosen = clipAbout(scene, session, user);
            var track = session.record().track(user.getId());
            helper.assertTrue(chosen.attacker().equals(ActorKey.of(zombie)) && fated(scene, user) > 0,
                    "Of " + told(session) + " " + fated(scene, user) + " nodes are fixed on the user");
            helper.assertTrue(track.frame(track.lastTick()).position().distanceTo(track.frame(0).position()) < 0.01D,
                    "In the room he left his seat: " + KingCrimsonEpitaphClipGameTests.describe(track));
            stillRides(scene, stand, zombie);
            scene.finish("One on a Stand foresees a blow in their seat");
        });
    }

    // Nobody is carried. The clip is seen from the saddle of the user's phantom, on what it rides (a Stand has no phantom: it
    // is where its seat is), and neither of the two is drawn over those who are really there.
    private static void stillRides(KingCrimsonEpitaphFixture scene, Entity vehicle, Entity attacker) {
        ServerPlayer user = scene.user;
        Set<Integer> shown = shown(user);
        scene.helper.assertTrue(user.getVehicle() == vehicle && !EpitaphSessions.isOnTrack(vehicle)
                && !EpitaphPredictions.isForcedWalking(user), "The user is off " + vehicle + ", or one of the two is carried");
        boolean lived = !(vehicle instanceof StandEntity);
        scene.helper.assertTrue(shown.contains(attacker.getId()) && shown.contains(user.getId()) && shown.contains(vehicle.getId()) == lived
                && seatedOn(user, vehicle).contains(user.getId()) == lived, "The client is told of " + shown + " and, on what the user rides, of "
                        + seatedOn(user, vehicle) + "; the attacker is " + attacker.getId() + ", the user " + user.getId()
                        + ", what they ride " + vehicle.getId());
        scene.helper.assertTrue(EpitaphClipView.leftOut(user, user) && EpitaphClipView.leftOut(user, vehicle)
                && !EpitaphClipView.leftOut(user, attacker), "The user or what they ride is drawn, or the attacker is not");
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_aimed_rider")
    public static void oneWhoRidesForeseesWhomTheyPointAt(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-aimed-rider");
        var cow = scene.mob(EntityType.COW, 9.5D, 2.5D);
        Vec3 at = scene.spot(2.5D, 2.0D, 2.5D);
        Minecart cart = scene.thing(new Minecart(scene.level, at.x, at.y, at.z));
        helper.assertTrue(scene.user.startRiding(cart, true), "Setup: the user is not in the minecart");
        press(scene, cow, 0.7D, () -> {}, session -> {
            clipAbout(scene, session, cow);
            stillRides(scene, cart, cow);
            fixesNothing(scene);
            scene.finish("One who rides foresees whom they point at");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_aimed_erased")
    public static void hisEraseCallsOffAClipAboutTheOnePointedAt(GameTestHelper helper) {
        callsOff(helper, "kc-aimed-erased", EpitaphClipPayload.Reason.ERASED, scene ->
                helper.assertTrue(scene.base.startFullErase(scene.user).isActionSuccess, "Setup: Time Erase was refused during the clip"),
                "His erase calls off a clip about the one pointed at");
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_aimed_disabled")
    public static void aDisablerCallsOffAClipAboutTheOnePointedAt(GameTestHelper helper) {
        callsOff(helper, "kc-aimed-disabled", EpitaphClipPayload.Reason.CANCELLED, scene ->
                StandNullificationEvent.post(scene.other("kc-aimed-disables", 4.5D, 5.5D), scene.user.position(), 16,
                        KingCrimsonAddon.id("mock_disabler")),
                "A Disabler calls off a clip about the one pointed at");
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_aimed_dies")
    public static void hisDeathCallsOffAClipAboutTheOnePointedAt(GameTestHelper helper) {
        callsOff(helper, "kc-aimed-dies", EpitaphClipPayload.Reason.CANCELLED, scene -> {
            scene.user.hurt(scene.user.damageSources().genericKill(), 1000.0F);
            helper.assertTrue(scene.user.isDeadOrDying(), "Setup: he lives on");
        }, "His death calls off a clip about the one pointed at");
    }

    // The endless death of Gold Experience Requiem: his health is gone, and the death of the game is called off.
    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_aimed_dies_untold")
    public static void aDeathNobodyIsToldOfCallsOffAClipAboutTheOnePointedAt(GameTestHelper helper) {
        callsOff(helper, "kc-aimed-untold", EpitaphClipPayload.Reason.CANCELLED, scene -> scene.user.setHealth(0.0F),
                "A death nobody is told of calls off a clip about the one pointed at");
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_aimed_standless")
    public static void theLossOfHisStandCallsOffAClipAboutTheOnePointedAt(GameTestHelper helper) {
        callsOff(helper, "kc-aimed-standless", EpitaphClipPayload.Reason.CANCELLED, scene -> {
            scene.power.setStand(null);
            helper.assertTrue(!KingCrimsonAddon.isKingCrimsonUser(scene.user), "Setup: he still has King Crimson");
        }, "The loss of his Stand calls off a clip about the one pointed at");
    }

    // A clip about a cow fixes nothing, so no fate runs for as long as it plays, 20 ticks at the least. What ends it comes after
    // five of them, and five later nothing is left of it: he is told, and the server is at its own pace again.
    private static void callsOff(GameTestHelper helper, String name, EpitaphClipPayload.Reason reason,
            Consumer<KingCrimsonEpitaphFixture> ends, String title) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, name);
        var cow = scene.mob(EntityType.COW, 8.5D, 2.5D);
        var rate = scene.level.getServer().tickRateManager();
        EpitaphSession[] decided = new EpitaphSession[1];
        long[] at = new long[1];
        press(scene, cow, 0.5D, () -> {}, session -> {
            clipAbout(scene, session, cow);
            fixesNothing(scene);
            helper.assertTrue(EpitaphClipFates.plays(scene.user) && rate.tickrate() == 10.0F, "Setup: the clip does not play, or slows no"
                    + " time: " + rate.tickrate());
            decided[0] = session;
            at[0] = helper.getTick();
        });
        helper.onEachTick(() -> scene.guarded(() -> {
            long since = decided[0] == null ? -1L : helper.getTick() - at[0];
            if (since == 5L) {
                ends.accept(scene);
            } else if (since == 10L) {
                helper.assertTrue(reason != EpitaphClipPayload.Reason.ERASED || KingCrimsonEraseFixture.erasing(scene.user),
                        "Setup: he does not erase");
                var told = KingCrimsonEraseFixture.listener(scene.user).payloads(EpitaphClipPayload.class);
                helper.assertTrue(told.stream().anyMatch(end -> end.session() == decided[0].id() && end.reason() == reason)
                        && rate.tickrate() == 20.0F && !EpitaphClipFates.plays(scene.user) && EpitaphClipFates.pendingFrames(scene.user.getUUID()) == 0,
                        "The clip goes on: he was told " + told + ", the server runs at " + rate.tickrate() + ", "
                                + EpitaphClipFates.pendingFrames(scene.user.getUUID()) + " frames are still to go out");
                scene.finish(title);
            }
        }));
    }

    // His key with this one under his crosshair, looked at so high above its feet (nobody: he looks along the floor); the room
    // is lived to its end at once, and what is asked runs in the tick the vision is decided in. After it he is as after any
    // press: where he was, as whole as he was, a plain wait before the next, and the plain price paid for a clip alone.
    private static void press(KingCrimsonEpitaphFixture scene, @Nullable Entity target, double height, Runnable meanwhile,
            Consumer<EpitaphSession> check) {
        GameTestHelper helper = scene.helper;
        ServerPlayer user = scene.user;
        EpitaphSession[] running = new EpitaphSession[1];
        Vec3[] stood = new Vec3[1];
        float[] had = new float[2];
        helper.runAfterDelay(PRESS_AT, () -> scene.guarded(() -> {
            look(user, target != null ? target.position().add(0.0D, height, 0.0D) : user.getEyePosition().add(5.0D, 0.0D, 0.0D));
            Entity under = EpitaphTargeting.crosshair(user, KingCrimsonConfig.epitaphRadius());
            helper.assertTrue(under == target, "Setup: under the crosshair is " + under + ", not " + target);
            stood[0] = user.position();
            had[0] = user.getHealth();
            had[1] = scene.power.getStamina();
            helper.assertTrue(scene.base.press(user, EPITAPH, EPITAPH_KEY, InputMethod.CLICK, false).isActionSuccess,
                    "Setup: the key began no prediction");
            EpitaphSession session = EpitaphSessions.of(user);
            helper.assertTrue(session != null, "Setup: no prediction runs");
            session.foreseeAll();
            meanwhile.run();
            running[0] = session;
        }));
        helper.onEachTick(() -> scene.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || !session.ended()) {
                return;
            }
            running[0] = null;
            helper.assertTrue(session.decision() != null, "Setup: the prediction ended undecided, as " + session.endedAs());
            boolean clip = !session.decision().clip().equals(EpitaphClip.NONE);
            var told = KingCrimsonEraseFixture.listener(user).payloads(EpitaphClipPayload.class);
            helper.assertTrue(clip ? told.stream().anyMatch(p -> p.kind() == EpitaphClipPayload.Kind.BEGIN
                    && p.lengthTicks() >= EpitaphClip.MIN_TICKS && p.lengthTicks() <= EpitaphClip.MAX_TICKS
                    && p.dueInTicks() >= p.lengthTicks() + EpitaphClip.GAP_TICKS)
                    : told.stream().anyMatch(p -> p.reason() == EpitaphClipPayload.Reason.NOTHING),
                    "He was told " + told + " of " + session.clipSummary());
            float paid = had[1] - scene.power.getStamina();
            int wait = scene.power.getAbilityCooldown(EPITAPH);
            helper.assertTrue(user.getHealth() == had[0] && user.position().distanceTo(stood[0]) < 0.1D
                    && !EpitaphPredictions.isForcedWalking(user) && wait > 0 && wait <= KingCrimsonConfig.epitaphCooldownTicks()
                    && Math.abs(paid - (clip ? KingCrimsonConfig.epitaphStamina() : 0.0F)) <= scene.power.getMaxStamina() * 0.02F,
                    "After the press he has " + user.getHealth() + " of " + had[0] + " health, stands " + user.position().distanceTo(stood[0])
                            + " blocks away, waits " + wait + " ticks and paid " + paid);
            helper.assertTrue(target == null || !EpitaphSessions.isOnTrack(target), "The one pointed at is held to a track");
            check.accept(session);
        }));
    }

    // The event the clip was cut around, which is about this one.
    private static ClipEvent clipAbout(KingCrimsonEpitaphFixture scene, EpitaphSession session, Entity target) {
        var decision = session.decision();
        ClipEvent chosen = EpitaphClipChooser.chosen(decision.events(), decision.clip());
        scene.helper.assertTrue(chosen != null && chosen.victim() == target.getId(), "The clip is not about the one pointed at: "
                + told(session));
        return chosen;
    }

    // The clip, and of what it was chosen.
    private static String told(EpitaphSession session) {
        return session.clipSummary() + " of " + session.decision().events().stream().map(event -> event.kind() + "@" + event.hit() + "["
                + event.causeStart() + ".." + event.effectEnd() + "]s" + event.score()).toList();
    }

    // Neither on him nor on anybody else of the scene: every fate of a clip names somebody who is in the level.
    private static void fixesNothing(KingCrimsonEpitaphFixture scene) {
        for (Entity body : scene.level.getEntities((Entity) null, scene.user.getBoundingBox().inflate(64.0D))) {
            scene.helper.assertTrue(fated(scene, body) == 0, "A clip about the one pointed at fixed something on " + body);
        }
    }

    private static int fated(KingCrimsonEpitaphFixture scene, Entity body) {
        int nodes = 0;
        for (LedgerSession fate : FateLedger.sessions(scene.level.getServer())) {
            if (fate.source().equals(KingCrimsonAddon.id("epitaph_clip"))) {
                nodes += (int) fate.ledger().nodes().stream().filter(node -> body.getUUID().equals(node.subject())).count();
            }
        }
        return nodes;
    }

    // Whose phantoms his client was told of.
    private static Set<Integer> shown(ServerPlayer user) {
        Set<Integer> ids = new HashSet<>();
        framesOf(user, packet -> {
            if (packet instanceof ClientboundAddEntityPacket added) {
                ids.add(added.getId());
            }
        });
        return ids;
    }

    // Who sat on the phantom of this one, in the order of the seats, as his client was first told.
    private static List<Integer> seatedOn(ServerPlayer user, Entity vehicle) {
        List<Integer> ids = new ArrayList<>();
        framesOf(user, packet -> {
            if (ids.isEmpty() && packet instanceof ClientboundSetPassengersPacket seats && seats.getVehicle() == vehicle.getId()) {
                for (int id : seats.getPassengers()) {
                    ids.add(id);
                }
            }
        });
        return ids;
    }

    private static void framesOf(ServerPlayer user, Consumer<Packet<?>> read) {
        for (EpitaphPhantomFramePayload frame : KingCrimsonEraseFixture.listener(user).payloads(EpitaphPhantomFramePayload.class)) {
            for (byte[] bytes : frame.packets()) {
                List<? extends Packet<?>> packets = PacketBytes.decode(bytes, user.registryAccess());
                packets.forEach(read);
            }
        }
    }

    private static void look(ServerPlayer player, Vec3 at) {
        Vec3 toward = at.subtract(player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(toward.z, toward.x)) - 90.0F;
        float pitch = (float) -Math.toDegrees(Math.atan2(toward.y, toward.horizontalDistance()));
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.yHeadRotO = yaw;
        player.xRotO = pitch;
    }
}
