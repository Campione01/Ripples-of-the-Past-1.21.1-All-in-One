package rotp.addons.ger.gametest;

import java.util.function.Consumer;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.network.GerAnswerPayloads;
import rotp.addons.ger.state.GerHitAnswerService;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.stand.StandHearersSoundEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.gametest.SimulatedKiller;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.resolve.ResolveCounter;

/**
 * The owner, R778: a death with the mark set calls the zero, before a totem and before Requiem's answer for stamina, and it
 * brings its user back to where they stood at the mark; what others command and other mods kill does not get that far.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzDeathZeroGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS;
    private static final int DEADLINE = 400;
    private static final float DEADLY = 1_000.0F;
    private static final float LITTLE_STAMINA = 50.0F;
    /** In their health: deadly without Resolve, not with half a bar. */
    private static final float RESOLVE_BLOW = 1.2F;
    /** Of 200 health still a heavy blow. */
    private static final float LESSENED = 20.0F;

    private GerRtzDeathZeroGameTests() {}

    @GameTest(template = "empty", batch = "ger_death_zero_blow", timeoutTicks = TIMEOUT)
    public static void aDeadlyBlowIsZeroedBeforeATotemIsSpent(GameTestHelper helper) {
        new Dying(helper, "death-zero-blow") {
            @Override
            void end(ServerPlayer user) {
                user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
                user.hurt(user.damageSources().generic(), DEADLY);
                helper.assertTrue(user.getHealth() == health, "The blow landed before the zero: " + user.getHealth());
                user.hurt(user.damageSources().generic(), DEADLY);
            }

            @Override
            void after(ServerPlayer user) {
                assertZeroed(user);
                helper.assertTrue(user.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "The totem was spent");
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_death_zero_die", timeoutTicks = TIMEOUT)
    public static void aDeathWithoutABlowIsZeroedToo(GameTestHelper helper) {
        new Dying(helper, "death-zero-die") {
            @Override
            void end(ServerPlayer user) {
                user.setHealth(0.0F);
                user.die(user.damageSources().generic());
            }

            @Override
            void after(ServerPlayer user) {
                assertZeroed(user);
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_death_zero_void", timeoutTicks = TIMEOUT)
    public static void theVoidsFirstHitLeadsBackToTheMark(GameTestHelper helper) {
        new Dying(helper, "death-zero-void") {
            @Override
            void end(ServerPlayer user) {
                user.setPos(user.getX(), scene.level.getMinBuildHeight() - 80, user.getZ());
                user.doTick();
            }

            @Override
            void after(ServerPlayer user) {
                assertZeroed(user);
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_death_zero_refused", timeoutTicks = TIMEOUT)
    public static void aZeroThatIsRefusedLetsTheDeathComeOnce(GameTestHelper helper) {
        new Dying(helper, "death-zero-refused") {
            private int deaths;

            @Override
            void prepare(ServerPlayer user) {
                MinecraftServer server = user.server;
                Difficulty before = server.getWorldData().getDifficulty();
                server.setDifficulty(Difficulty.EASY, true);
                scene.onClose(() -> server.setDifficulty(before, true));
                scene.listen(ZeroingStartEvent.class, event -> {
                    if (event.getUser() == user) {
                        event.setCanceled(true);
                    }
                });
                scene.listen(LivingDeathEvent.class, event -> {
                    if (event.getEntity() == user && !event.isCanceled()) {
                        deaths++;
                    }
                });
            }

            // On easy a creature's blow is about halved for a player: this one kills halved once, not halved twice.
            @Override
            void end(ServerPlayer user) {
                user.hurt(user.damageSources().mobAttack(scene.cow(marked)), 3 * health);
            }

            @Override
            void after(ServerPlayer user) {
                helper.assertTrue(user.isDeadOrDying() && deaths == 1,
                        "After a refused zero they have " + user.getHealth() + " and died " + deaths + " times");
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_death_zero_no_resolve", timeoutTicks = TIMEOUT)
    public static void withoutResolveTheBlowIsZeroed(GameTestHelper helper) {
        new Dying(helper, "death-zero-no-resolve") {
            @Override
            void end(ServerPlayer user) {
                actor.power().resolveCounter.setResolveValue(actor.power(), 0.0F);
                user.hurt(user.damageSources().generic(), RESOLVE_BLOW * health);
            }

            @Override
            void after(ServerPlayer user) {
                assertZeroed(user);
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_death_zero_half_resolve", timeoutTicks = TIMEOUT)
    public static void aHalfFullBarIsCountedBeforeTheMarkIsCalled(GameTestHelper helper) {
        new Resolved(helper, "death-zero-half-resolve", 0.5F) {
            @Override
            void resolve(ServerPlayer user, ResolveCounter counter) {
                counter.setResolveValue(actor.power(), counter.getMaxResolveValue(actor.power()) * 0.5F);
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_death_zero_resolve_mode", timeoutTicks = TIMEOUT)
    public static void resolveModeIsCountedBeforeTheMarkIsCalled(GameTestHelper helper) {
        new Resolved(helper, "death-zero-resolve-mode", 1.0F) {
            @Override
            void resolve(ServerPlayer user, ResolveCounter counter) {
                user.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200, 0));
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_death_zero_others", timeoutTicks = TIMEOUT)
    public static void whatOthersMakeOfTheBlowIsCountedBeforeTheMarkIsCalled(GameTestHelper helper) {
        new Dying(helper, "death-zero-others") {
            @Override
            void end(ServerPlayer user) {
                Consumer<LivingIncomingDamageEvent> lessens = event -> {
                    if (event.getEntity() == user) {
                        event.setAmount(LESSENED);
                    }
                };
                NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingIncomingDamageEvent.class, lessens);
                scene.onClose(() -> NeoForge.EVENT_BUS.unregister(lessens));
                float full = actor.power().getMaxStamina();
                actor.power().setStamina(full);
                user.hurt(user.damageSources().generic(), DEADLY);
                helper.assertTrue(user.getHealth() == health && actor.power().getStamina()
                                == full - LESSENED * GerHitAnswerService.STAMINA_PER_DAMAGE,
                        "The heavy blow it had become was not answered for stamina: " + user.getHealth() + " of " + health
                                + ", stamina " + actor.power().getStamina() + " of " + full);
            }

            @Override
            void after(ServerPlayer user) {
                helper.assertTrue(GerRtzRewindService.isRunning(user), "A blow that no longer killed used up the mark");
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_death_zero_own_kill", timeoutTicks = TIMEOUT)
    public static void theirOwnKillCommandKillsInSpiteOfTheMark(GameTestHelper helper) {
        new Dying(helper, "death-zero-own-kill") {
            @Override
            void end(ServerPlayer user) {
                user.server.getCommands().performPrefixedCommand(user.createCommandSourceStack().withPermission(4), "kill @s");
            }

            @Override
            void after(ServerPlayer user) {
                helper.assertTrue(user.isDeadOrDying(), "The mark took back what they wanted: " + user.getHealth());
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_outside_forces", timeoutTicks = TIMEOUT)
    public static void othersCommandsAndForcedKillsAreReturnedToZero(GameTestHelper helper) {
        new Dying(helper, "outside-forces") {
            private int sounds;

            @Override
            void prepare(ServerPlayer user) {
                scene.listen(StandHearersSoundEvent.class, event -> {
                    if (event.getLevel() == scene.level && event.getSound() != null
                            && event.getSound().value() == GoldExperienceRequiemAddon.GER_DISABLER_SOUND.value()
                            && event.getPosition().distanceTo(away) < GerMeleeGameTestScene.EPS) {
                        sounds++;
                    }
                });
            }

            @Override
            void end(ServerPlayer user) {
                actor.received().clear();
                CommandSourceStack server = user.server.createCommandSourceStack().withSuppressedOutput();
                String id = user.getStringUUID();
                for (String command : new String[] {"kill " + id, "damage " + id + " 50", "tp " + id + " ~ ~9 ~",
                        "execute as " + id + " run kill @s", "effect give " + id + " minecraft:poison 30"}) {
                    user.server.getCommands().performPrefixedCommand(server, command);
                }
                SimulatedKiller.another().kill(user);
                SimulatedKiller.another().emptyHealth(user);
                SimulatedKiller.another().die(user);
                SimulatedKiller.another().kill(actor.stand());
            }

            @Override
            void after(ServerPlayer user) {
                helper.assertTrue(user.isAlive() && user.getHealth() == health && user.getActiveEffects().isEmpty()
                                && user.position().distanceTo(away) < GerMeleeGameTestScene.EPS,
                        "Something reached them: " + user.getHealth() + ", " + user.getActiveEffects() + ", " + user.position());
                helper.assertTrue(GerRtzRewindService.isRunning(user), "It cost them the mark");
                long flashes = actor.received().stream().filter(GerAnswerPayloads.FlashPayload.class::isInstance).count();
                helper.assertTrue(flashes == 1 && sounds == 1,
                        "It was shown " + flashes + " times and sounded " + sounds + " times for those who hear Stands");
            }
        }.start();
    }

    /** They live through a blow by their Resolve alone, and the mark stands; one that kills in spite of it is zeroed. */
    private abstract static class Resolved extends Dying {
        private final float left;

        /** @param share of what Resolve can take off at most */
        Resolved(GameTestHelper helper, String id, float share) {
            super(helper, id);
            left = 1.0F - share * ResolveCounter.RESOLVE_DMG_REDUCTION;
        }

        abstract void resolve(ServerPlayer user, ResolveCounter counter);

        @Override
        void end(ServerPlayer user) {
            resolve(user, actor.power().resolveCounter);
            user.hurt(user.damageSources().generic(), RESOLVE_BLOW * health);
            helper.assertTrue(Math.abs(user.getHealth() - health * (1.0F - RESOLVE_BLOW * left)) < 0.1F
                            && GerRtzRewindService.isRunning(user),
                    "The blow left " + user.getHealth() + " of " + health + ", and the mark "
                            + (GerRtzRewindService.isRunning(user) ? "stands" : "is gone"));
            user.setHealth(health);
            user.invulnerableTime = 0;
            user.hurt(user.damageSources().generic(), RESOLVE_BLOW / left * health);
            helper.assertTrue(user.getHealth() == health, "The deadly blow landed: " + user.getHealth());
        }

        @Override
        void after(ServerPlayer user) {
            assertZeroed(user);
        }
    }

    /** A holder with the mark set, who has gone two blocks since and has little stamina left. */
    private abstract static class Dying extends Sequence {
        final Actor actor = scene.listedActor();
        final Vec3 marked = actor.user().position();
        final Vec3 away = marked.add(2, 0, 0);
        private final GerRtzUses uses = new GerRtzUses(scene, actor);
        float health;
        private long endedAt = -1L;

        Dying(GameTestHelper helper, String id) {
            super(helper, id, DEADLINE);
        }

        void prepare(ServerPlayer user) {}

        abstract void end(ServerPlayer user);

        abstract void after(ServerPlayer user);

        @Override
        final boolean step() {
            ServerPlayer user = actor.user();
            if (endedAt >= 0L) {
                if (scene.level.getGameTime() <= endedAt) {
                    return false;
                }
                after(user);
                return true;
            }
            if (!GerMeleeGameTestScene.pastSpawnGrace(user) || !uses.begun() || !uses.mayZero()) {
                return false;
            }
            prepare(user);
            user.teleportTo(away.x, away.y, away.z);
            actor.power().setStamina(LITTLE_STAMINA);
            health = user.getHealth();
            endedAt = scene.level.getGameTime();
            end(user);
            return false;
        }

        final void assertZeroed(ServerPlayer user) {
            helper.assertTrue(user.isAlive() && user.getHealth() == health,
                    "They were not saved whole: " + user.getHealth() + " of " + health);
            helper.assertTrue(user.position().distanceTo(marked) < GerMeleeGameTestScene.EPS,
                    "They are at " + user.position() + ", not at the mark, " + marked);
            helper.assertTrue(!GerRtzRewindService.isRunning(user), "The mark still stands: "
                    + GerRtzRewindService.lastRefusalForTests());
            // the zero gives back the stamina of the mark, which was full, and takes its price from that
            float left = actor.power().getStamina();
            float full = actor.power().getMaxStamina();
            helper.assertTrue(left > LITTLE_STAMINA && left < full - GerReturnToZeroAbility.STAMINA_COST / 2.0F,
                    "The price was not taken: " + left + " of " + full);
        }
    }
}
