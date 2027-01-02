package rotp.addons.ger.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandPower;

/** Somebody else turns time back past a mark: it goes on, also for a user whom that has carried out of its square. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzOthersRewindGameTests {
    static final ResourceLocation MANDOM = ResourceLocation.parse("rotp_mandom:mandom");
    static final String TIME_REWIND = "time_rewind";
    /** Mandom takes back six seconds, and refuses while it has not noted that much. */
    static final int NOTED_TICKS = 6 * 20 + 10;
    static final int PATIENCE_TICKS = 20;
    private static final int CHUNK = 16;
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 400;

    private GerRtzOthersRewindGameTests() {}

    /**
     * The holder comes from somewhere, a block is placed, the mark is set, and Mandom's user presses their key: the holder is
     * back where they came from and the block is gone.
     */
    private abstract static class TakenBack extends Sequence {
        final Vec3 marked = scene.origin;
        final Vec3 outside = scene.origin.add(CHUNK * (GerReturnToZeroAbility.CHUNK_RADIUS + 1), 0, 0);
        final Vec3 comesFrom;
        private final BlockPos placed = BlockPos.containing(scene.origin).offset(0, 0, 5);
        Actor holder;
        GerRtzUses uses;
        boolean marksByHand = true;
        long setAt;
        private Actor mandom;
        private int comesAt;
        private int pressedAt;
        private int rewoundAt;

        TakenBack(GameTestHelper helper, String id, boolean fromOutside) {
            super(helper, "rtz/others-rewind-" + id, 500);
            comesFrom = fromOutside ? outside : scene.origin.add(0, 0, -6);
            scene.force(comesFrom);
        }

        /** At every tick from the one after the rewind on. */
        abstract boolean rewound(int ticks);

        void go(Vec3 to) {
            holder.user().teleportTo(scene.level, to.x, to.y, to.z, 0, 0);
        }

        void requirePlace(Vec3 place, String when) {
            helper.assertTrue(holder.user().position().distanceTo(place) < GerMeleeGameTestScene.EPS,
                    scene.id + ": " + when + " the holder is at " + holder.user().position() + ", not at " + place);
        }

        void requireMark(boolean stands, String when) {
            boolean open = WorldHistory.sessions(scene.level.getServer()).stream()
                    .anyMatch(session -> session.source().equals(GerRtzRewindService.RETURN_TO_ZERO_SOURCE)
                            && holder.user().getUUID().equals(session.owner()));
            long shown = GoldExperienceRequiemAddon.playerState(holder.user()).returnToZeroSetAt();
            helper.assertTrue(GerRtzRewindService.isRunning(holder.user()) == stands && open == stands
                            && shown == (stands ? setAt : 0L),
                    scene.id + ": " + when + " the mark of " + setAt + " stands: " + GerRtzRewindService.isRunning(holder.user())
                            + ", its session is open: " + open + ", shown is " + shown);
        }

        void requireBlock(boolean there, String when) {
            BlockState now = scene.level.getBlockState(placed);
            helper.assertTrue(now.is(Blocks.GOLD_BLOCK) == there, scene.id + ": " + when + " the block set before the mark is " + now);
        }

        private void prepare() {
            mandom = scene.listedStandUser(scene.origin.add(3, 0, 0), JojoRegistries.DEFAULT_STANDS_REG.get(MANDOM));
            holder = scene.listedActor(comesFrom);
            // the one that a press brings out follows its user
            holder.type().forceUnsummon(holder.user(), holder.power());
            uses = new GerRtzUses(scene, holder);
            scene.listen(RewindAppliedEvent.class, event -> {
                if (event.getRewinder() == mandom.user()) {
                    rewoundAt = tick;
                }
            });
            BlockState before = scene.level.getBlockState(placed);
            scene.onClose(() -> scene.level.setBlockAndUpdate(placed, before));
            comesAt = tick + NOTED_TICKS;
        }

        /** Mandom reads a player's saved data into the same player: their power is another object since. */
        private Actor meetAgain(Actor before) {
            Actor again = new Actor(before.user(), StandPower.get(before.user()), before.type(), before.stand(),
                    before.standSounds(), before.chunkBatches(), before.received());
            scene.actors.set(scene.actors.indexOf(before), again);
            return again;
        }

        void pressMandom() {
            AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, mandom.user());
            scene.press(mandom, null, TIME_REWIND, TIME_REWIND, InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
            pressedAt = tick;
        }

        @Override
        final boolean step() {
            if (holder == null) {
                prepare();
                return false;
            }
            if (tick <= comesAt) {
                if (tick == comesAt) {
                    go(marked);
                    scene.level.setBlockAndUpdate(placed, Blocks.GOLD_BLOCK.defaultBlockState());
                }
                return false;
            }
            if (setAt == 0L && marksByHand) {
                if (uses.begun()) {
                    setAt = GoldExperienceRequiemAddon.playerState(holder.user()).returnToZeroSetAt();
                    GerRtzTimeStatesGameTests.releaseReturnToZero(holder);
                }
                return false;
            }
            if (pressedAt == 0) {
                pressMandom();
                return false;
            }
            if (rewoundAt == 0) {
                helper.assertTrue(tick - pressedAt < PATIENCE_TICKS, scene.id + ": Mandom's rewind does not come");
                return false;
            }
            if (tick - rewoundAt == 1) {
                holder = meetAgain(holder);
                mandom = meetAgain(mandom);
                uses = new GerRtzUses(scene, holder);
                requirePlace(comesFrom, "after Mandom's rewind");
                requireBlock(false, "after Mandom's rewind");
            }
            return rewound(tick - rewoundAt);
        }
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_others_rewind_inside")
    public static void aMarkOutlivesAnothersRewindAndTheZeroStillGoesBackToIt(GameTestHelper helper) {
        new TakenBack(helper, "inside", false) {
            @Override
            boolean rewound(int ticks) {
                if (ticks < 5) {
                    if (ticks > 1) {
                        requireMark(true, "after somebody else's rewind");
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                requireBlock(true, "after the zero");
                requirePlace(comesFrom, "after a zero from inside the square");
                return true;
            }
        }.start();
    }

    /** Nobody has set a mark: the first rewind gives one of the moment before it, the second finds it and gives none. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_others_rewind_automatic")
    public static void anothersRewindGivesAMarkOfTheMomentBeforeItAndTheNextLeavesItAlone(GameTestHelper helper) {
        new TakenBack(helper, "automatic", false) {
            private int rewinds;
            {
                marksByHand = false;
            }

            @Override
            boolean rewound(int ticks) {
                if (ticks < 2) {
                    return false;
                }
                if (ticks == 2) {
                    if (++rewinds == 1) {
                        setAt = GoldExperienceRequiemAddon.playerState(holder.user()).returnToZeroSetAt();
                        helper.assertTrue(setAt > 0L, scene.id + ": somebody else's rewind gave no mark");
                    }
                    requireMark(true, "after rewind " + rewinds);
                }
                if (rewinds == 1) {
                    if (ticks == NOTED_TICKS) {
                        pressMandom();
                    }
                    helper.assertTrue(ticks < NOTED_TICKS + PATIENCE_TICKS, scene.id + ": Mandom's second rewind does not come");
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                requireBlock(true, "after the zero");
                return true;
            }
        }.start();
    }

    /** They need not walk back in. A zero that is refused leaves them where they were, one that happens puts them back too. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_others_rewind_outside")
    public static void whoeverAnothersRewindHasCarriedOutZeroesFromThere(GameTestHelper helper) {
        new TakenBack(helper, "outside", true) {
            private boolean refuses = true;
            private boolean refused;
            private Vec3 asked;
            {
                scene.listen(ZeroingStartEvent.class, event -> {
                    if (event.getUser() == holder.user()) {
                        asked = holder.user().position();
                        if (refuses) {
                            event.setCanceled(true);
                        }
                    }
                });
            }

            @Override
            boolean rewound(int ticks) {
                if (ticks < 5) {
                    if (ticks > 1) {
                        requireMark(true, "after somebody else's rewind has carried its user out");
                    }
                    return false;
                }
                if (!refused) {
                    if (!uses.over()) {
                        return false;
                    }
                    helper.assertTrue(asked != null && asked.distanceTo(marked) < GerMeleeGameTestScene.EPS,
                            scene.id + ": the others were asked with the user at " + asked);
                    requirePlace(outside, "after a zero that was refused");
                    requireBlock(false, "after a zero that was refused");
                    requireMark(true, "after a zero that was refused");
                    helper.assertTrue(!GerRtzRewindService.hasActivePresentation(holder.user()), scene.id + ": a refused zero has a show");
                    refused = true;
                    refuses = false;
                    uses.tryAgain();
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                requireBlock(true, "after the zero");
                requirePlace(marked, "after a zero from outside the square");
                helper.assertTrue(GerRtzRewindService.hasActivePresentation(holder.user()), scene.id + ": the zero has no show");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_others_rewind_back_in")
    public static void onceBackInsideLeavingEndsTheMarkAsBefore(GameTestHelper helper) {
        new TakenBack(helper, "back-in", true) {
            @Override
            boolean rewound(int ticks) {
                switch (ticks) {
                    case 3 -> go(marked);
                    case 6 -> {
                        requireMark(true, "once its user has come back in");
                        go(outside);
                    }
                    case 9 -> {
                        requireMark(false, "after its user has left by themselves");
                        return true;
                    }
                    default -> {}
                }
                return false;
            }
        }.start();
    }
}
