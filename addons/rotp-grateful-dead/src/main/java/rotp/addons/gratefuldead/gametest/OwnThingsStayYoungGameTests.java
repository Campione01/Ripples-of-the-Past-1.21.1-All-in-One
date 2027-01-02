package rotp.addons.gratefuldead.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.effect.AgingAuraEffect;
import rotp.addons.gratefuldead.state.LivingAgingState;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/** What the user of The Grateful Dead does not mean to age: the food in the hand, the own animals, the home. */
@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OwnThingsStayYoungGameTests {
    static final short KEY = 83;

    private OwnThingsStayYoungGameTests() {}

    @GameTest(template = "empty", templateNamespace = GratefulDeadAddon.MOD_ID, batch = "gd_touch_hand", timeoutTicks = 120)
    public static void theTouchTakesTheTargetBeforeTheFoodInTheHand(GameTestHelper helper) {
        ServerPlayer user = user(helper, "gd-touch-hand");
        StandPower power = StandPower.get(user);
        Wolf target = still(helper, 3.0D);
        user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CARROT, 64));
        aim(user, new ActionTarget(target));
        press(helper, user, power, GratefulDeadAddon.AGING_TOUCH, InputMethod.HOLD);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(age(target) > 0.0F, "The touch did not age the creature in the crosshair");
            helper.assertTrue(foodIsYoung(user), "The touch aged the food in the hand instead of the target");
            aim(user, ActionTarget.EMPTY);
        });
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(foodIsYoung(user), "A target that stepped aside cost the food in the hand");
            AbilityInput.keyRelease(KEY, user);
        });
        helper.runAfterDelay(55, () ->
                press(helper, user, power, GratefulDeadAddon.AGING_TOUCH, InputMethod.HOLD));
        helper.runAfterDelay(65, () -> {
            boolean aged = user.getOffhandItem().has(GratefulDeadAddon.ITEM_AGING);
            AbilityInput.keyRelease(KEY, user);
            target.discard();
            user.getServer().getPlayerList().remove(user);
            helper.assertTrue(aged, "Aimed at nothing, the touch must age what is in the hand");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = GratefulDeadAddon.MOD_ID, batch = "gd_aura_put_away", timeoutTicks = 200)
    public static void theMistEndsWithTheStandAndSparesOwnAnimals(GameTestHelper helper) {
        ServerPlayer user = user(helper, "gd-aura-away");
        StandPower power = StandPower.get(user);
        var type = GratefulDeadAddon.THE_GRATEFUL_DEAD.get();
        Wolf own = still(helper, 2.0D);
        own.setTame(true, true);
        own.setOwnerUUID(user.getUUID());
        Wolf wild = still(helper, 3.0D);
        helper.assertTrue(type.summon(user, power), "Setup: the Stand could not be summoned");
        StandEntity stand = power.getSummonedStandEntity();
        stand.summonLockTicks = 0;
        helper.runAfterDelay(2, () -> {
            press(helper, user, power, GratefulDeadAddon.AGING_AURA, InputMethod.CLICK);
        });
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(aura(power) != null, "The key did not start the mist");
            // Ten blocks wide from here on.
            aura(power).tickCount = 200;
        });
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(age(wild) > 0.0F, "The mist did not age a wild wolf");
            helper.assertTrue(age(own) == 0.0F, "The mist aged its user's own wolf");
            type.onUserSummonCommand(user, power);
        });
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(!power.isSummoned(), "Setup: the Stand was not put away");
            helper.assertTrue(aura(power) == null, "The mist went on with the Stand put away");
            helper.assertTrue(age(wild) == 0.0F, "The wolf did not recover as with the mist turned off by the key");
            helper.assertTrue(type.summon(user, power), "Setup: the Stand could not be summoned again");
        });
        helper.runAfterDelay(130, () -> {
            boolean back = aura(power) != null;
            type.forceUnsummon(user, power);
            own.discard();
            wild.discard();
            user.getServer().getPlayerList().remove(user);
            helper.assertTrue(!back, "The mist came back by itself with the Stand");
            helper.succeed();
        });
    }

    private static AgingAuraEffect aura(StandPower power) {
        return power.userStandEffects.getEffectOfType(GratefulDeadAddon.AGING_AURA_EFFECT.get()).orElse(null);
    }

    static float age(LivingEntity living) {
        return living.hasData(GratefulDeadAddon.LIVING_AGING) ? LivingAgingState.get(living).progress() : 0.0F;
    }

    private static boolean foodIsYoung(ServerPlayer user) {
        ItemStack food = user.getOffhandItem();
        return food.is(Items.CARROT) && food.getCount() == 64 && !food.has(GratefulDeadAddon.ITEM_AGING);
    }

    static void aim(ServerPlayer user, ActionTarget target) {
        LivingComponentAction.getComponent(user).entityAim.setTarget(target);
    }

    static void press(GameTestHelper helper, ServerPlayer user, StandPower power, String name, InputMethod method) {
        power.recomputeAvailableMoves();
        Ability ability = power.getAbility(name);
        BufferingState result = BufferingState.clickOnly();
        AbilityInput.keyPress(KEY, ability, user, null, method, 0, result, ability.getAbilityId());
        if (method == InputMethod.CLICK) {
            AbilityInput.keyRelease(KEY, user);
        }
        helper.assertTrue(result.isActionSuccess, "The press of " + name + " started nothing");
    }

    static Wolf still(GameTestHelper helper, double ahead) {
        Wolf wolf = EntityType.WOLF.create(helper.getLevel());
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 6, 1)));
        wolf.setNoAi(true);
        wolf.setNoGravity(true);
        wolf.setPersistenceRequired();
        wolf.setPos(at.x, at.y, at.z + ahead);
        helper.assertTrue(helper.getLevel().addFreshEntity(wolf), "Setup: the wolf was not added");
        return wolf;
    }

    static ServerPlayer user(GameTestHelper helper, String name) {
        var level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation()) {
            @Override
            public void tick() {
                super.tick();
                // The embedded connection has no network tick to run the player's own lifecycle.
                doTick();
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 6, 1)));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        player.setNoGravity(true);
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(GratefulDeadAddon.THE_GRATEFUL_DEAD.get());
        power.skipProgression();
        power.setStamina(power.getMaxStamina());
        return player;
    }
}
