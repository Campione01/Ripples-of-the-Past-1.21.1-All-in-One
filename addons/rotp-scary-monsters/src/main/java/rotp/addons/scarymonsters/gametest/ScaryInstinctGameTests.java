package rotp.addons.scarymonsters.gametest;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.goal.InstinctHuntGoal;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.DinosaurRelations;

/**
 * Owner 2026-11-25 (「保留物種本能」): a dinosaur keeps its kind's instincts. A pterosaur hunts small animals and attacks
 * nothing else unprompted; a small dinosaur leaves large aggressive creatures alone; herbivores hunt nothing and defend
 * their herd; no instinct turns on the owner, his tamed animals or his team.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryInstinctGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 260;
    private static final int HUNT_TICKS = 240;
    private static final long SEARCH_SEED = 0L;

    private ScaryInstinctGameTests() {}

    @GameTest(template = "empty", batch = "scary_p2_instinct_ptero", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aPterosaurHuntsSmallAnimalsOnly(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Ptero");
            ScaryDinosaurEntity pterosaur = made(f, EntityType.PARROT, "pteranodon", f.at(0.0D, 0.0D, 2.0D));
            Mob chicken = f.mob(EntityType.CHICKEN, f.at(4.0D, 0.0D, 2.0D));
            f.mob(EntityType.COW, f.at(-4.0D, 0.0D, 2.0D));
            f.mob(EntityType.HUSK, f.at(0.0D, 0.0D, 6.0D));
            f.mob(EntityType.SILVERFISH, f.at(0.0D, 0.0D, -2.0D));
            f.player("P2PteroS", f.at(3.0D, 0.0D, 4.0D));
            assertNoSearchResultWithoutPrey(h, pterosaur, chicken);
            awaitOnlyPrey(h, pterosaur, chicken, "R773_SCARY_P2_PTERO_PASS");
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_instinct_small", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aSmallDinosaurLeavesLargeAggressiveCreaturesAlone(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Small");
            ScaryDinosaurEntity small = made(f, EntityType.CHICKEN, "compsognathus", f.at(0.0D, 0.0D, 2.0D));
            Mob rabbit = f.mob(EntityType.RABBIT, f.at(4.0D, 0.0D, 2.0D));
            f.mob(EntityType.IRON_GOLEM, f.at(-4.0D, 0.0D, 2.0D));
            f.mob(EntityType.RAVAGER, f.at(0.0D, 0.0D, 7.0D));
            assertNoSearchResultWithoutPrey(h, small, rabbit);
            awaitOnlyPrey(h, small, rabbit, "R773_SCARY_P2_SMALL_PASS");
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_instinct_friends", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void instinctsSpareTheOwnerAndHisFriends(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Friend");
            var scoreboard = f.level.getScoreboard();
            var server = f.level.getServer();
            boolean previousPvp = server.isPvpAllowed();
            PlayerTeam team = scoreboard.addPlayerTeam("p2_scary_pack_" + Integer.toHexString(f.owner.getId()));
            h.testInfo.addListener(new Cleanup(() -> {
                server.setPvpAllowed(previousPvp);
                scoreboard.removePlayerTeam(team);
            }));

            server.setPvpAllowed(true);
            ScaryDinosaurEntity raptor = made(f, EntityType.COW, "utahraptor", f.at(1.5D, 0.0D, 0.0D));
            Wolf wolf = f.mob(EntityType.WOLF, f.at(-1.5D, 0.0D, 0.0D));
            wolf.tame(f.owner);
            OnlinePlayer teammate = f.player("P2FriendT", f.at(0.0D, 0.0D, 2.0D));
            h.assertTrue(DinosaurRelations.isFriend(raptor, f.owner), "The owner is no friend of his dinosaur");
            h.assertTrue(DinosaurRelations.isFriend(raptor, wolf), "The owner's tame wolf is no friend");
            h.assertTrue(DinosaurRelations.isFriend(raptor, f.stand), "The owner's Stand is no friend");
            ScaryDinosaurEntity sibling = made(f, EntityType.CHICKEN, "compsognathus", f.at(-3.0D, 0.0D, -3.0D));
            h.assertTrue(DinosaurRelations.isFriend(raptor, sibling), "The owner's other dinosaur is no friend");
            h.assertTrue(!DinosaurRelations.isFriend(raptor, teammate), "A player outside the team was a friend");
            scoreboard.addPlayerToTeam(f.owner.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(teammate.getScoreboardName(), team);
            h.assertTrue(DinosaurRelations.isFriend(raptor, teammate), "A teammate is no friend");
            Mob cow = f.mob(EntityType.COW, f.at(6.0D, 0.0D, 0.0D));
            h.assertTrue(f.owner.isAlliedTo(teammate) && wolf.isOwnedBy(f.owner), "fixture: no team or no tame wolf");
            OnlinePlayer stranger = f.player("P2FriendS", f.at(0.0D, 0.0D, -20.0D));
            h.assertTrue(!DinosaurRelations.isFriend(raptor, stranger), "A stranger was a friend with PvP on");
            server.setPvpAllowed(false);
            h.assertTrue(DinosaurRelations.isFriend(raptor, stranger), "A stranger was no friend with PvP off");
            server.setPvpAllowed(true);

            Set<Entity> picked = new LinkedHashSet<>();
            long startedWatching = h.getTick();
            long deadline = startedWatching + HUNT_TICKS;
            h.onEachTick(() -> {
                LivingEntity target = raptor.getTarget();
                if (target != null) picked.add(target);
                h.assertTrue(!picked.contains(f.owner) && !picked.contains(wolf) && !picked.contains(teammate),
                        "The raptor's instinct turned on its owner or his friends: " + picked);
                if (h.getTick() >= deadline && !picked.contains(cow)) {
                    h.fail("The raptor hunted nothing: its instinct did not run within " + HUNT_TICKS + " ticks: " + picked);
                }
            });
            h.succeedWhen(() -> {
                h.assertTrue(picked.contains(cow), "Waiting for the raptor to pick the cow");
                LOGGER.info("R773_SCARY_P2_FRIENDS_PASS acquisitionTicks={}", h.getTick() - startedWatching);
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_instinct_herd", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void herbivoresHuntNothingButDefendTheirHerd(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Herd");
            ScaryDinosaurEntity first = made(f, EntityType.COW, "triceratops", f.at(2.0D, 0.0D, 0.0D));
            ScaryDinosaurEntity second = made(f, EntityType.COW, "triceratops", f.at(-2.0D, 0.0D, 0.0D));
            Mob strangerSource = f.mob(EntityType.COW, f.at(0.0D, 0.0D, 4.0D));
            UUID stranger = UUID.randomUUID();
            DinosaurKind triceratops = DinosaurKinds.get(false, DinosaurKinds.id("triceratops"));
            ScaryMonstersService.convert(stranger, strangerSource, triceratops);
            ScaryDinosaurEntity other = f.level.getEntitiesOfClass(ScaryDinosaurEntity.class,
                    f.owner.getBoundingBox().inflate(16.0D), d -> stranger.equals(d.getOwnerUuid())).getFirst();
            h.testInfo.addListener(new Cleanup(other::discard));
            other.setNoGravity(true);
            f.mob(EntityType.COW, f.at(4.0D, 0.0D, 4.0D));
            f.mob(EntityType.CHICKEN, f.at(-4.0D, 0.0D, 4.0D));
            Husk husk = f.mob(EntityType.HUSK, f.at(0.0D, 0.0D, -4.0D));
            for (ScaryDinosaurEntity herbivore : List.of(first, second, other)) {
                herbivore.getRandom().setSeed(SEARCH_SEED);
                h.assertTrue(herbivore.getTarget() == null && !new InstinctHuntGoal(herbivore).canUse(),
                        "A herbivore accepted natural prey");
            }
            boolean[] struck = {false};
            h.onEachTick(() -> {
                h.assertTrue(other.getTarget() == null, "Another owner's herbivore joined the herd: " + other.getTarget());
                if (!struck[0]) {
                    h.assertTrue(first.getTarget() == null && second.getTarget() == null, "A herbivore hunted before being hurt");
                    // Vanilla retaliation compares the hurt tick against its initial timestamp of zero.
                    if (first.tickCount == 0 || second.tickCount == 0 || other.tickCount == 0) return;
                    h.assertTrue(first.hurt(f.level.damageSources().mobAttack(husk), 1.0F)
                                    && first.getLastHurtByMobTimestamp() > 0, "Fixture: the husk's hit was not recorded");
                    struck[0] = true;
                }
                for (ScaryDinosaurEntity member : List.of(first, second)) {
                    LivingEntity target = member.getTarget();
                    h.assertTrue(target == null || target == husk, "A herbivore hunted: " + target);
                }
            });
            h.succeedWhen(() -> {
                h.assertTrue(first.getTarget() == husk && second.getTarget() == husk,
                        "The herd did not defend its member: " + first.getTarget() + ", " + second.getTarget());
                LOGGER.info("R773_SCARY_P2_HERD_PASS");
            });
        });
    }

    private static void assertNoSearchResultWithoutPrey(GameTestHelper helper, ScaryDinosaurEntity hunter, LivingEntity prey) {
        InstinctHuntGoal search = new InstinctHuntGoal(hunter);
        hunter.getRandom().setSeed(SEARCH_SEED);
        helper.assertTrue(search.canUse(), "Fixture: the instinct could not find the available prey");

        Vec3 position = prey.position();
        try {
            prey.moveTo(position.add(0.0D, 16.0D, 0.0D));
            hunter.getRandom().setSeed(SEARCH_SEED);
            helper.assertTrue(!search.canUse(), "The instinct found a target with only forbidden prey present");
        }
        finally {
            prey.moveTo(position);
        }
    }

    private static void awaitOnlyPrey(GameTestHelper helper, ScaryDinosaurEntity hunter, LivingEntity prey, String passMarker) {
        long deadline = helper.getTick() + HUNT_TICKS;
        helper.onEachTick(() -> {
            LivingEntity target = hunter.getTarget();
            helper.assertTrue(target == null || target == prey, "The instinct attacked forbidden prey: " + target);
            if (helper.getTick() >= deadline && target != prey) {
                helper.fail("The instinct did not pick its prey within " + HUNT_TICKS + " ticks: " + prey);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hunter.getTarget() == prey, "Waiting for the instinct to choose " + prey);
            LOGGER.info(passMarker);
        });
    }

    private record Cleanup(Runnable action) implements GameTestListener {
        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { action.run(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { action.run(); }
        @Override public void testAddedForRerun(GameTestInfo old, GameTestInfo rerun, GameTestRunner runner) {}
    }

    static ScaryDinosaurEntity made(Fixture f, EntityType<? extends Mob> source, String kind, Vec3 at) {
        Mob mob = f.mob(source, at);
        DinosaurKind chosen = DinosaurKinds.get(false, DinosaurKinds.id(kind));
        f.helper.assertTrue(chosen != null, "fixture: no kind " + kind);
        ScaryMonstersService.convert(f.owner.getUUID(), mob, chosen);
        ScaryDinosaurEntity dinosaur = f.dinosaurFrom(mob);
        dinosaur.setNoGravity(true);
        return dinosaur;
    }
}
