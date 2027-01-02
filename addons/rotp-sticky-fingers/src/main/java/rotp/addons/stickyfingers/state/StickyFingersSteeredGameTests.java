package rotp.addons.stickyfingers.state;

import java.lang.reflect.Proxy;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.stickyfingers.StickyFingersAddon;
import rotp.addons.stickyfingers.ability.StickyFingersUnzipPunchAbility.UnzipPunchAction;
import rotp.addons.stickyfingers.menu.BlockZipperStorageMenu;
import rotp.addons.stickyfingers.menu.EntityZipperStorageMenu;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.ClStandManualMovementPacket;
import rotp.core.subsystems.target.ActionTarget;

/** The owner, 2026-12-31: a Stand steered from afar looks by its player alone, never by their body. */
@GameTestHolder(StickyFingersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StickyFingersSteeredGameTests {
    private static final short KEY = 72;
    private static final float WEST = 90.0F;

    private StickyFingersSteeredGameTests() {}

    // How far it reaches is measured from the Stand that looks: the cow is beside it and ten blocks from its user.
    @GameTest(template = "empty", batch = "rotp_stfn_steered", timeoutTicks = 40)
    public static void aSteeredStandZipsTheWoundsOfWhomItsPlayerSees(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, "SteersTheZip")) {
            Cow cow = scene.cowBeforeTheStand(0.7D);
            scene.press(StickyFingersAddon.ZIP_TARGET_WOUNDS_NAME, new ActionTarget(cow));
            helper.assertTrue(cow.hasEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT),
                    "The cow under the crosshair of the steered Stand's player was not zipped");
            cow.removeEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT);
            scene.power.setAbilityCooldown(StickyFingersAddon.ZIP_TARGET_WOUNDS_NAME, 0, 0);
            scene.press(StickyFingersAddon.ZIP_TARGET_WOUNDS_NAME, ActionTarget.EMPTY);
            helper.assertTrue(cow.hasEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT)
                            && !scene.stand.hasEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT),
                    "With no target sent, the cow before the steered Stand was not zipped");
        }
        helper.succeed();
    }

    // The slot lights by the steered Stand's reach, and what it opens stays open by the same.
    @GameTest(template = "empty", batch = "rotp_stfn_steered", timeoutTicks = 40)
    public static void aSteeredStandOpensTheStorageItsPlayerSees(GameTestHelper helper) {
        BlockPos wall = null;
        try (Scene scene = new Scene(helper, "SteersTheOpening")) {
            Cow cow = scene.cowBeforeTheStand(0.7D);
            scene.press(StickyFingersAddon.OPEN_STORAGE_NAME, new ActionTarget(cow));
            helper.assertTrue(scene.user.containerMenu instanceof EntityZipperStorageMenu menu && menu.stillValid(scene.user),
                    "The cow before the steered Stand did not open, or does not stay open: " + scene.user.containerMenu);
            scene.user.closeContainer();

            scene.press(StickyFingersAddon.OPEN_INNER_STORAGE_NAME, ActionTarget.EMPTY);
            helper.assertTrue(scene.user.containerMenu instanceof EntityZipperStorageMenu menu && menu.stillValid(scene.user),
                    "Its user's own storage, far from the steered Stand, did not open: " + scene.user.containerMenu);
            scene.user.closeContainer();

            cow.discard();
            wall = BlockPos.containing(scene.stand.getEyePosition().add(-3.0D, 0.0D, 0.0D));
            helper.getLevel().setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            scene.press(StickyFingersAddon.OPEN_STORAGE_NAME, ActionTarget.EMPTY);
            helper.assertTrue(scene.user.containerMenu instanceof BlockZipperStorageMenu menu && menu.stillValid(scene.user),
                    "The wall before the steered Stand did not open, or does not stay open: " + scene.user.containerMenu);
            scene.user.closeContainer();
        }
        finally {
            if (wall != null) {
                helper.getLevel().removeBlock(wall, false);
            }
        }
        helper.succeed();
    }

    // Its player looks at the cow's head; the line of their own level body passes ten blocks under it.
    @GameTest(template = "empty", batch = "rotp_stfn_steered", timeoutTicks = 40)
    public static void aSteeredStandsFinisherUnzipsThePartItsPlayerSees(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, "SteersTheUnzip")) {
            Cow cow = scene.cowBeforeTheStand(1.2D);
            scene.stand.setFinisherMeter(1.0F);
            EntityActionInstance action = scene.press("heavy_punch", new ActionTarget(cow));
            helper.assertTrue(action instanceof UnzipPunchAction, "Fixture: the heavy key started " + action);
            DetachedPartType.Region part = ((UnzipPunchAction) action).getRecordedPart();
            helper.assertTrue(part == DetachedPartType.Region.HEAD,
                    "The steered Stand's finisher took " + part + " of a cow whose head is under the crosshair");
        }
        helper.succeed();
    }

    /** Sticky Fingers, steered ten blocks above its user: they look south, it looks west. */
    private static final class Scene implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerPlayer user;
        private final StandPower power;
        private final StandEntity stand;
        @Nullable
        private Cow cow;

        private Scene(GameTestHelper helper, String name) {
            this.helper = helper;
            user = GameTestPlayers.addServerPlayer(helper, name,
                    Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))), packet -> {});
            try {
                user.setNoGravity(true);
                power = PowerClass.STAND.attachGet(user);
                helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(StickyFingersAddon.STICKY_FINGERS.get())).status()
                                == StandPowerTransitions.Status.APPLIED && StickyFingersAddon.STICKY_FINGERS.get().summon(user, power),
                        "Fixture: Sticky Fingers was not summoned");
                power.skipProgression();
                stand = power.getSummonedStandEntity();
                stand.summonLockTicks = 0;
                stand.gradualSummonWeaknessTicks = 0;
                power.setStamina(power.getMaxStamina());
                steerWest();
            }
            catch (RuntimeException | Error failed) {
                GameTestPlayers.discardAfterFailedSetup(user);
                throw failed;
            }
        }

        private Cow cowBeforeTheStand(double feetUnderItsEyes) {
            cow = EntityType.COW.create(helper.getLevel());
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.setPos(stand.getEyePosition().add(-2.0D, -feetUnderItsEyes, 0.0D));
            helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Fixture: no cow");
            return cow;
        }

        private EntityActionInstance press(String slot, ActionTarget aim) {
            LivingComponentAction.getComponent(user).entityAim.setTarget(aim);
            LivingComponentAction component = LivingComponentAction.getComponent(stand);
            component.entityAim.setTarget(aim);
            AvailableAbilities available = new AvailableAbilities();
            available.update(power, power.getMoveset());
            var key = available.getContextVariationContainer(slot);
            helper.assertTrue(key != null && AbilityInput.withConditionCheck(key, user, InputMethod.CLICK),
                    "The press of " + slot + " is refused to the steered Stand: " + key);
            AbilityInput.keyPress(KEY, key.ability, user, null, InputMethod.CLICK, 0.0F, BufferingState.clickCanBuffer(),
                    power.getAbility(slot).getAbilityId());
            AbilityInput.keyRelease(KEY, user);
            EntityActionInstance action = stand.getCurStandAction();
            helper.assertTrue(action != null && action.ability == key.ability, "Fixture: the Stand does " + action);
            for (int tick = 0; tick < 60 && !action.isOver(); tick++) {
                component.tick();
            }
            return action;
        }

        // their client's packet turns the Stand
        private void steerWest() {
            StandEntityManualControlToggle.on(user.serverLevel(), stand);
            stand.setPos(user.position().add(0.0D, 10.0D, 0.0D));
            ClStandManualMovementPacket turn = new ClStandManualMovementPacket(
                    stand.getX(), stand.getY(), stand.getZ(), 0.0F, WEST, true);
            IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                    new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
                        if (method.getName().equals("player")) {
                            return user;
                        }
                        throw new UnsupportedOperationException("Fixture: the handler asked for " + method.getName());
                    });
            new ClStandManualMovementPacket.Handler(turn.type().id()).handle(turn, context);
            stand.setYHeadRot(stand.getYRot());
        }

        @Override
        public void close() {
            if (stand.isManuallyControlled()) {
                StandEntityManualControlToggle.off(helper.getLevel(), stand, false);
            }
            if (cow != null) {
                cow.discard();
            }
            GameTestPlayers.discardAfterFailedSetup(user);
        }
    }
}
