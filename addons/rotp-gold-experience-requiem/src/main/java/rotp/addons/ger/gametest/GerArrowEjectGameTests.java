package rotp.addons.ger.gametest;

import java.util.Optional;

import com.electronwill.nightconfig.core.CommentedConfig;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerClientConfig;
import rotp.addons.ger.client.GerRtzVfxSettings;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandProgression;
import rotp.core.client.input.controlscheme.ClientControlScheme.HotbarSlot;
import rotp.core.event.RipplesAbilityKeyPressEvent;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId.AbilityInputNetwork;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerArrowEjectGameTests {
    private static final String EJECT = "ger_eject_arrow";
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 350;
    private static final Optional<ResourceLocation> GOLD_EXPERIENCE_LOOK =
            Optional.of(GoldExperienceRequiemAddon.id("test_gold_experience_look"));
    private static final Optional<ResourceLocation> REQUIEM_LOOK =
            Optional.of(GoldExperienceRequiemAddon.id("test_requiem_look"));

    private GerArrowEjectGameTests() {}

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_arrow_eject_first")
    public static void firstEvolutionEjectRestoresBothProgressions(GameTestHelper helper) {
        new Cycle(helper, "eject/first") {
            @Override
            boolean step() {
                if (tick == 1) {
                    prepare();
                    power.setResolveLevel(power.getMaxResolveLevel() - 1);
                    var use = new PlayerInteractEvent.RightClickItem(user, InteractionHand.MAIN_HAND);
                    NeoForge.EVENT_BUS.post(use);
                    require(use.isCanceled() && use.getCancellationResult() == InteractionResult.FAIL
                            && !state().isEvolving() && ItemStack.matches(user.getMainHandItem(), arrow),
                            "first evolution below max Resolve must refuse and leave the Arrow in hand");
                    power.setResolveLevel(power.getMaxResolveLevel());
                    train(37, 13);
                    GerFlightGameTests.useArrow(helper, scene, actor);
                    require(state().evolutionRemaining() == 300 && !user.hasEffect(MobEffects.LEVITATION),
                            "first evolution must start with 300 ticks and leave its user on the ground");
                    return false;
                }
                user.doTick();
                if (tick <= 300) {
                    require(state().isEvolving() && power.getPowerType() == ModStands.GOLD_EXPERIENCE.get(),
                            "first evolution completed early at tick " + (tick - 1));
                    return false;
                }
                firstCompleted();
                var group = power.getPowerType().makeDefaultControlSchemeTemplate().defaultGroup;
                require(group.hotbars.getFirst().slots.stream()
                                .anyMatch(slot -> EJECT.equals(slot.get(null).get(InputMethod.CLICK))),
                        "GER must expose Eject the Arrow on its hotbar");
                Ability stale = ejectWithHiddenSlot();
                var ge = power.getCurTypeData();
                require(ge.getExp() == 37 && ge.isSkillUnlocked("heal")
                                && power.getResolveLevel() == power.getMaxResolveLevel()
                                && ge.getAbilityLearningProgressPoints("heal") == 13,
                        "ejection must restore GE exp, skills, Resolve level and training");
                require(power.getMoveset().getAbility(EJECT) == null, "GE must not offer ejection");
                refused(stale, null);
                require(power.getPowerType() == ModStands.GOLD_EXPERIENCE.get(), "stale input changed GE");
                arrows(1);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_arrow_eject_repeat")
    public static void savedArrowEjectsUnsummonedAndEvolvesAgainInFortyTicks(GameTestHelper helper) {
        new Cycle(helper, "eject/repeat") {
            @Override
            boolean step() {
                if (tick == 1) {
                    evolveToLastTick();
                    power.setSelectedSkin(GOLD_EXPERIENCE_LOOK);
                    return false;
                }
                user.doTick();
                if (tick == 2) {
                    firstCompleted();
                    look(Optional.empty(), "the first evolution");
                    power.setSelectedSkin(REQUIEM_LOOK);
                    reload();
                    power.getPowerType().forceUnsummon(user, power);
                    Ability stale = eject(false);
                    look(GOLD_EXPERIENCE_LOOK, "the first ejection");
                    reload();
                    user.removeEffect(ModStatusEffects.RESOLVE);
                    power.setResolveLevel(1);
                    require(power.getResolveLevel() < power.getMaxResolveLevel(), "GE must be below max Resolve");
                    GerFlightGameTests.useArrow(helper, scene, actor);
                    require(state().evolutionRemaining() == 40, "repeat evolution must start at 40 ticks");
                    refused(stale, "geraddon.evolution.in_progress");
                    require(ItemStack.matches(state().peekEvolutionArrow(), arrow),
                            "ejection during evolution must leave its Arrow in escrow");
                }
                require(!user.hasEffect(MobEffects.LEVITATION) && !user.hasEffect(ModStatusEffects.RESOLVE),
                        "repeat evolution gave levitation or another Resolve effect at tick " + (tick - 2));
                if (tick < 42) {
                    require(state().isEvolving() && power.getPowerType() == ModStands.GOLD_EXPERIENCE.get(),
                            "repeat evolution ended early");
                    return false;
                }
                require(!state().isEvolving() && power.getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get()
                                && growth().equals(gerGrowth),
                        "GER must return at tick 40 with its own growth intact");
                look(REQUIEM_LOOK, "the second evolution");
                arrows(0);
                eject(true);
                look(GOLD_EXPERIENCE_LOOK, "the second ejection");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_arrow_eject_empty")
    public static void grantedRequiemCannotEjectWithoutAnEmbeddedArrow(GameTestHelper helper) {
        new Cycle(helper, "eject/empty") {
            @Override
            boolean step() {
                actor = scene.actor();
                user = actor.user();
                power = actor.power();
                reload();
                login();
                refused(power.getMoveset().getAbility(EJECT), "geraddon.evolution.no_arrow");
                require(power.getPowerType() == actor.type() && power.getSummonedStandEntity() == actor.stand(),
                        "ejection without an Arrow changed the granted GER");
                arrows(0);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_arrow_eject_loan")
    public static void temporaryLoanBlocksEjectionUntilRestored(GameTestHelper helper) {
        new Cycle(helper, "eject/loan") {
            @Override
            boolean step() {
                if (tick == 1) {
                    evolveToLastTick();
                    return false;
                }
                user.doTick();
                firstCompleted();
                var context = new StandPowerTransitions.TransitionContext(GoldExperienceRequiemAddon.id("test"), user);
                var loan = StandPowerTransitions.beginTemporaryLoan(power, new StandInstance(ModStands.THE_WORLD.get()), context);
                scene.premise(loan.applied(), "temporary loan started");
                // A direct form change during a loan changes the borrowed Stand, not the reserved one.
                power.setStand(GoldExperienceRequiemAddon.GER_STAND.get());
                refused(power.getMoveset().getAbility(EJECT), "geraddon.evolution.loan");
                require(StandPowerTransitions.isTemporaryLoanActive(power, loan.token())
                                && power.getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get(),
                        "ejection changed the loan or its borrowed form");
                arrows(0);
                require(StandPowerTransitions.restoreTemporaryLoan(power, loan.token(), context).applied(),
                        "the reserved GER could not be restored");
                eject(false);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_arrow_eject_fallen")
    public static void ejectionPressedAsThePlayerFallsIsDropped(GameTestHelper helper) {
        new Cycle(helper, "eject/fallen") {
            @Override
            boolean step() {
                if (tick == 1) {
                    evolveToLastTick();
                    return false;
                }
                user.doTick();
                firstCompleted();
                scene.press(actor, null, EJECT, EJECT, InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, user);
                // Killed after the press, before the tick that carries it out.
                user.setHealth(0.0F);
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(user));
                user.setHealth(user.getMaxHealth());
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(user));
                require(power.getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get() && state().hasEmbeddedArrow(),
                        "an ejection pressed before the player fell was carried out on his body");
                arrows(0);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_arrow_eject_r774")
    public static void aRequiemSavedByR774GivesItsArrowBackOnce(GameTestHelper helper) {
        new Cycle(helper, "eject/r774") {
            @Override
            boolean step() {
                use(scene.standUser(scene.origin, 0, GoldExperienceRequiemAddon.GER_STAND.get(), false));
                loadR774Data();
                login();
                require(state().hasEvolved() && state().hasEmbeddedArrow() && state().embeddedArrowMoves() == 1,
                        "a Requiem saved by R774 must hold its Arrow after the login");
                reload();
                login();
                require(state().embeddedArrowMoves() == 1, "a second login put another Arrow into the Requiem");
                arrows(0);
                eject(false);
                reload();
                login();
                require(!state().hasEmbeddedArrow() && state().hasEvolved(), "a login after the ejection made a new Arrow");
                arrows(1);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_arrow_eject_r774_ge")
    public static void aGoldExperienceSavedByR774GetsNoArrowEvenAsARequiemLater(GameTestHelper helper) {
        new Cycle(helper, "eject/r774-ge") {
            @Override
            boolean step() {
                use(scene.standUser(scene.origin, 0, ModStands.GOLD_EXPERIENCE.get(), false));
                loadR774Data();
                login();
                require(!state().hasEvolved() && !state().hasEmbeddedArrow(), "a Gold Experience user got an Arrow");
                power.setStand(GoldExperienceRequiemAddon.GER_STAND.get());
                login();
                refused(power.getMoveset().getAbility(EJECT), "geraddon.evolution.no_arrow");
                reload();
                login();
                refused(power.getMoveset().getAbility(EJECT), "geraddon.evolution.no_arrow");
                arrows(0);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_arrow_eject_r774_loan")
    public static void aRequiemKeptDuringALoanGetsItsArrowAndABorrowedOneNone(GameTestHelper helper) {
        new Cycle(helper, "eject/r774-loan") {
            @Override
            boolean step() {
                use(scene.standUser(scene.origin, 0, GoldExperienceRequiemAddon.GER_STAND.get(), false));
                var context = new StandPowerTransitions.TransitionContext(GoldExperienceRequiemAddon.id("test"), user);
                var loan = StandPowerTransitions.beginTemporaryLoan(power, new StandInstance(ModStands.THE_WORLD.get()), context);
                scene.premise(loan.applied(), "The World lent to the Requiem's user");
                loadR774Data();
                login();
                require(StandPowerTransitions.restoreTemporaryLoan(power, loan.token(), context).applied(),
                        "the reserved GER could not be restored");
                require(state().hasEmbeddedArrow(), "the Requiem kept during the loan has no Arrow");
                eject(false);

                use(scene.standUser(scene.origin.add(3, 0, 0), 0, ModStands.THE_WORLD.get(), false));
                context = new StandPowerTransitions.TransitionContext(GoldExperienceRequiemAddon.id("test"), user);
                loan = StandPowerTransitions.beginTemporaryLoan(power,
                        new StandInstance(GoldExperienceRequiemAddon.GER_STAND.get()), context);
                scene.premise(loan.applied(), "the Requiem lent to The World's user");
                loadR774Data();
                login();
                require(!state().hasEvolved() && !state().hasEmbeddedArrow(), "a borrowed Requiem got an Arrow");
                scene.premise(StandPowerTransitions.restoreTemporaryLoan(power, loan.token(), context).applied(),
                        "the loan ended");
                return true;
            }
        }.start();
    }

    // The offline server has no client config file. Use the registered spec and the same live supplier path.
    private static final class Display {
        static final ModConfigSpec.BooleanValue setting = GerClientConfig.SHOW_EJECT_ARROW_ABILITY;
        static final CommentedConfig config = CommentedConfig.inMemory();

        static {
            GerRtzVfxSettings.SPEC.correct(config);
            GerClientConfig.registerHotbarVisibility(Display::shown);
        }

        static boolean shown() {
            return config.get(setting.getPath());
        }
    }

    private abstract static class Cycle extends Sequence {
        Actor actor;
        ServerPlayer user;
        StandPower power;
        ItemStack arrow;
        CompoundTag gerGrowth;

        Cycle(GameTestHelper helper, String id) {
            super(helper, id, 345);
        }

        void prepare() {
            actor = GerFlightGameTests.evolver(scene);
            user = actor.user();
            power = actor.power();
            user.getMainHandItem().set(DataComponents.DAMAGE, 7);
            user.getMainHandItem().set(DataComponents.CUSTOM_NAME, Component.literal("Giorno"));
            arrow = user.getMainHandItem().copy();
        }

        GerPlayerState state() {
            return GoldExperienceRequiemAddon.playerState(user);
        }

        /** A user nobody has evolved in this test, with the plain Arrow an ejection of theirs would have to give. */
        void use(Actor other) {
            actor = other;
            user = other.user();
            power = other.power();
            arrow = new ItemStack(ModItems.STAND_ARROW_BEETLE.get());
            gerGrowth = StandProgression.peek(power, GoldExperienceRequiemAddon.GER_STAND.getId()).orElse(null);
        }

        void reload() {
            load(state().serializeNBT(user.registryAccess()));
        }

        /** What R774 saved of a player: these keys, EvolutionArrow only during an evolution, none of today's others. */
        void loadR774Data() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("EvolutionRemaining", 0);
            tag.putInt("EvolutionElapsed", 0);
            tag.putInt("EvolutionSequence", 1);
            tag.putLong("EvolutionStart", 1200);
            tag.putBoolean("FlightGranted", false);
            load(tag);
        }

        private void load(CompoundTag saved) {
            GerPlayerState loaded = new GerPlayerState();
            loaded.deserializeNBT(user.registryAccess(), saved);
            user.setData(GoldExperienceRequiemAddon.PLAYER_STATE.get(), loaded);
        }

        void login() {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(user));
        }

        /** The look of the Stand the player has now, and of its body when it is out. */
        void look(Optional<ResourceLocation> chosen, String when) {
            var body = power.getSummonedStandEntity();
            require(power.getSelectedSkin().equals(chosen) && (body == null || body.getStandSkin().equals(chosen)),
                    "after " + when + " the Stand must have the look " + chosen + ", not " + power.getSelectedSkin());
        }

        void evolveToLastTick() {
            prepare();
            GerFlightGameTests.useArrow(helper, scene, actor);
            state().skipEvolutionTo(299);
        }

        void firstCompleted() {
            require(!state().isEvolving() && power.getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get()
                            && power.isSummoned() && user.hasEffect(ModStatusEffects.RESOLVE),
                    "first evolution must summon GER and grant Resolve on tick 300");
            arrows(0);
            power.setResolveLevel(2);
            train(83, 29);
            gerGrowth = growth();
        }

        void train(int exp, int points) {
            var data = power.getCurTypeData();
            data.setExp(exp, power);
            data._setSkillUnlocked("heal", true, false);
            data.setAbilityLearningProgressPoints("heal", points, 100, power);
            scene.premise(data.getAbilityLearningProgressPoints("heal") == points, "Heal training recorded");
        }

        CompoundTag growth() {
            return StandProgression.peek(power, GoldExperienceRequiemAddon.GER_STAND.getId()).orElseThrow();
        }

        Ability ejectWithHiddenSlot() {
            var entry = scene.resolve(actor, EJECT);
            require(Display.setting.getDefault() && Display.shown() && entry != null && HotbarSlot.visibleOnBar(entry),
                    "Eject the Arrow must be shown by default");
            Display.config.set(Display.setting.getPath(), false);
            try {
                // The bar, wheel sectors and slot selection share this predicate.
                require(!HotbarSlot.visibleOnBar(entry) && power.getMoveset().getAbility(EJECT) == entry.ability,
                        "hiding Eject the Arrow must exclude it from display and selection only");
                return eject(true, (short) 405);
            }
            finally {
                Display.config.set(Display.setting.getPath(), true);
            }
        }

        Ability eject(boolean summoned) {
            return eject(summoned, GerMeleeGameTestScene.SPECIAL);
        }

        Ability eject(boolean summoned, short key) {
            Ability ability = power.getMoveset().getAbility(EJECT);
            require(ability != null && power.isSummoned() == summoned, "expected GER ejection with summoned=" + summoned);
            scene.press(actor, null, EJECT, EJECT, InputMethod.CLICK, key);
            AbilityInput.keyRelease(key, user);
            // The press has gone to the players tracking the user, who find the ability in the Stand they hold when it
            // arrives: the change back must not have been made yet, and must follow on the player's next tick.
            require(power.getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get()
                            && replayFinds(ability) == ability,
                    "the ejection changed the Stand before the press reached the players tracking the user");
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(user));
            require(replayFinds(ability) == null,
                    "the premise of the ordering: once GE is back, a replay of the GER ability finds nothing");
            require(power.getPowerType() == ModStands.GOLD_EXPERIENCE.get() && power.isSummoned() == summoned,
                    "ejection must restore GE with summoned=" + summoned);
            require(growth().equals(gerGrowth), "ejection changed GER's recorded growth");
            arrows(1);
            return ability;
        }

        /** What a player tracking the user finds for the press as the packet names it (AbilityInputNetwork), or null. */
        Ability replayFinds(Ability pressed) {
            FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
            AbilityInputNetwork.encodeInput(wire, user, pressed);
            try {
                return AbilityInputNetwork.decodeInput(wire).getAbility(user, scene.level);
            }
            catch (IllegalStateException notInTheMoveset) {
                return null;
            }
            finally {
                wire.release();
            }
        }

        void refused(Ability ability, String reason) {
            require(ability != null, "GER has no registered Eject the Arrow input");
            int before = actor.received().size();
            int[] seen = {0};
            scene.listen(RipplesAbilityKeyPressEvent.class, event -> {
                if (event.getEntity() == user && event.getAbility() == ability) {
                    seen[0]++;
                }
            });
            var input = BufferingState.clickOnly();
            AbilityInput.keyPress(GerMeleeGameTestScene.SPECIAL, ability, user, null, InputMethod.CLICK,
                    0, input, ability.getAbilityId());
            AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, user);
            require(seen[0] == 1 && !input.isActionSuccess, "the server must receive and reject the ejection press");
            if (reason != null) {
                var lines = actor.received().stream().skip(before)
                        .filter(packet -> packet instanceof ClientboundSystemChatPacket chat && chat.overlay())
                        .map(packet -> ((ClientboundSystemChatPacket) packet).content()).toList();
                require(lines.size() == 1 && lines.getFirst().equals(Component.translatable(reason)),
                        "expected one refusal for " + reason + ", got " + lines);
            }
        }

        void arrows(int count) {
            var item = ModItems.STAND_ARROW_BEETLE.get();
            require(user.getInventory().countItem(item) == count
                            && (count == 0 || ItemStack.matches(user.getMainHandItem(), arrow))
                            && scene.level.getEntitiesOfClass(ItemEntity.class, user.getBoundingBox().inflate(8),
                                    drop -> drop.getItem().is(item)).isEmpty(),
                    "expected " + count + " original Beetle Arrow(s) in inventory and no drops");
        }

        void require(boolean condition, String message) {
            helper.assertTrue(condition, scene.id + ": " + message);
        }
    }
}
