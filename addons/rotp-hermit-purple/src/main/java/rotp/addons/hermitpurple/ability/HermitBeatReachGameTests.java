package rotp.addons.hermitpurple.ability;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.hermitpurple.HermitHamon;
import rotp.addons.hermitpurple.HermitPurpleAddon;
import rotp.addons.hermitpurple.entity.HermitPurpleStandEntity;
import rotp.addons.hermitpurple.entity.HermitVineProjectileEntity;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.hamon.UndeadHamonBurn.Weight;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.sunburst.SunburstBody;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.impl.powers.hamon.sunburst.SunburstState.Course;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;

/**
 * 1.16 HamonOverdriveBeat punched the user's mouse target, so the user's own blow landed only within his reach. The
 * binding lash carries the beat's Hamon to its target at any length; the fist stays with the user.
 */
@GameTestHolder("rotp_hp_lash")
@PrefixGameTestTemplate(false)
public final class HermitBeatReachGameTests {
    private static final short KEY = 94;
    private static final int HEIGHT = 142;
    private static final int UNDEAD_HEIGHT = 152;

    private HermitBeatReachGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_hp_lash", timeoutTicks = 100, batch = "hp_beat_reach")
    public static void aBeatDownALongLashSendsHamonButNoFist(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        int chunkX = origin.getX() & ~15;
        int chunkZ = origin.getZ() & ~15;
        int y = origin.getY() + HEIGHT;
        AABB space = new AABB(chunkX + 1, y - 1, chunkZ + 1, chunkX + 15, y + 4, chunkZ + 15);
        helper.assertTrue(level.getBlockStates(space).allMatch(state -> state.isAir() && state.getFluidState().isEmpty()),
                "The beat fixture needs an empty, dry space");
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "HPBeatReach"));
        player.moveTo(chunkX + 7.5D, y, chunkZ + 3.5D, 0.0F, 0.0F);
        player.setNoGravity(true);
        level.addNewPlayer(player);
        StandPower power = PowerClass.STAND.attachGet(player);
        List<Entity> blows = new ArrayList<>();
        Consumer<AttackEntityEvent> blowListener = event -> {
            if (event.getEntity() == player) {
                blows.add(event.getTarget());
            }
        };
        NeoForge.EVENT_BUS.addListener(blowListener);
        Runnable close = () -> {
            NeoForge.EVENT_BUS.unregister(blowListener);
            AbilityInput.keyRelease(KEY, player);
            for (Entity entity : level.getEntities((Entity) null, space.inflate(8.0D),
                    e -> e instanceof HermitVineProjectileEntity || e instanceof Zombie)) {
                entity.discard();
            }
            if (power.hasPower() && power.isSummoned()) {
                power.getPowerType().forceUnsummon(player, power);
            }
            if (!player.isRemoved()) {
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            }
        };
        HermitPurpleStandEntity stand;
        try {
            player.setGameMode(GameType.SURVIVAL);
            PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.HAMON.get());
            power.setStand(HermitPurpleAddon.HERMIT_PURPLE.get());
            power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(HermitPurpleAddon.HERMIT_PURPLE.get().summon(player, power), "Hermit summon failed");
            stand = HermitPurpleAddon.controller(player);
            helper.assertTrue(stand != null, "The summon produced no Hermit controller");
        }
        catch (RuntimeException | Error failure) {
            close.run();
            throw failure;
        }
        HermitPurpleStandEntity controller = stand;
        Zombie[] far = {null};
        Zombie[] near = {null};
        helper.startSequence()
                .thenIdle(stand.summonLockTicks + 2)
                .thenExecute(() -> guarded(close, () -> {
                    far[0] = zombie(level, chunkX + 7.5D, y, chunkZ + 11.5D);
                    helper.assertTrue(!player.canInteractWithEntity(far[0], 1.0D),
                            "Setup: the far target is within the user's reach");
                    beat(helper, level, player, power, controller, far[0]);
                }))
                .thenIdle(3)
                .thenExecute(() -> guarded(close, () -> {
                    helper.assertTrue(far[0].getHealth() < far[0].getMaxHealth(),
                            "The beat's Hamon did not travel down the lash to its target");
                    helper.assertTrue(!blows.contains(far[0]),
                            "The user's own blow reached the lashed target 8 blocks away, beyond his reach");
                    power.resetAbilityCooldowns();
                    near[0] = zombie(level, chunkX + 7.5D, y, chunkZ + 5.0D);
                    helper.assertTrue(player.canInteractWithEntity(near[0], 1.0D),
                            "Setup: the near target is out of the user's reach");
                    beat(helper, level, player, power, controller, near[0]);
                }))
                .thenIdle(3)
                .thenExecute(() -> guarded(close, () -> {
                    helper.assertTrue(blows.contains(near[0]),
                            "The user's own blow missed the lashed target within his reach");
                    LogUtils.getLogger().info("R775_HP_BLOW_PASS {}", "beat_reach");
                    close.run();
                }))
                .thenSucceed();
    }

    /** The vines' own Hamon burns an undead user as the core's moves and breath do, and the breath ends with his body. */
    @GameTest(template = "empty", templateNamespace = "rotp_hp_lash", timeoutTicks = 160, batch = "hp_undead_user")
    public static void aVampiresBeatAndBreathBurnHimFromWithin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        double x = (origin.getX() & ~15) + 7.5D;
        double y = origin.getY() + UNDEAD_HEIGHT;
        double z = (origin.getZ() & ~15) + 3.5D;
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "HPUndeadUser"));
        player.moveTo(x, y, z, 0.0F, 0.0F);
        player.setNoGravity(true);
        level.addNewPlayer(player);
        StandPower power = PowerClass.STAND.attachGet(player);
        Zombie[] target = {null};
        Runnable close = () -> {
            AbilityInput.keyRelease(KEY, player);
            if (target[0] != null) {
                target[0].discard();
            }
            if (power.hasPower() && power.isSummoned()) {
                power.getPowerType().forceUnsummon(player, power);
            }
            if (!player.isRemoved()) {
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            }
        };
        HermitPurpleStandEntity[] stand = {null};
        guarded(close, () -> {
            player.setGameMode(GameType.SURVIVAL);
            PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.HAMON.get());
            PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.VAMPIRISM.get());
            EntityWeaknesses.setSuppression(player, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL);
            power.setStand(HermitPurpleAddon.HERMIT_PURPLE.get());
            power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(HermitPurpleAddon.HERMIT_PURPLE.get().summon(player, power), "Hermit summon failed");
            stand[0] = HermitPurpleAddon.controller(player);
            helper.assertTrue(stand[0] != null, "The summon produced no Hermit controller");
        });
        helper.startSequence()
                .thenIdle(stand[0].summonLockTicks + 5)
                .thenExecute(() -> guarded(close, () -> {
                    player.setHealth(player.getMaxHealth());
                    target[0] = zombie(level, x, y, z + 1.5D);
                    beat(helper, level, player, power, stand[0], target[0]);
                }))
                .thenIdle(3)
                .thenExecute(() -> guarded(close, () -> {
                    float left = player.getMaxHealth() * (1.0F - SunburstBody.VAMPIRE.moveLoss(Weight.HEAVY));
                    helper.assertTrue(target[0].getHealth() < target[0].getMaxHealth()
                            && Math.abs(player.getHealth() - left) < 0.01F,
                            "A beat costs a vampire a heavy move: " + player.getHealth() + " instead of " + left);
                    player.setHealth(player.getMaxHealth());
                    Ability breath = power.getAbility(HermitPurpleAddon.HP_BREATH_NAME);
                    BufferingState pressed = BufferingState.clickOnly();
                    AbilityInput.keyPress(KEY, breath, player, null, InputMethod.HOLD, 0.0F, pressed, breath.getAbilityId());
                    helper.assertTrue(pressed.isActionSuccess, "Setup: hp_breath did not begin");
                }))
                .thenIdle(SunburstBody.VAMPIRE.breathTicks() - 2)
                .thenExecute(() -> guarded(close, () -> helper.assertTrue(
                        SunburstState.get(player).course() == Course.OPENING && breathes(stand[0]),
                        "Two ticks before the end: " + SunburstState.get(player).course() + ", breathes " + breathes(stand[0]))))
                .thenIdle(5)
                .thenExecute(() -> guarded(close, () -> {
                    helper.assertTrue(SunburstState.get(player).isLocked() && !breathes(stand[0]),
                            "Held to the end: " + SunburstState.get(player).course() + ", breathes " + breathes(stand[0]));
                    LogUtils.getLogger().info("R775_HP_BLOW_PASS {}", "undead_user");
                    close.run();
                }))
                .thenSucceed();
    }

    private static boolean breathes(HermitPurpleStandEntity stand) {
        return LivingComponentAction.getComponent(stand).getAction() instanceof HermitBreathAbility.BreathAction;
    }

    private static Zombie zombie(ServerLevel level, double x, double y, double z) {
        // A husk does not burn in daylight, so only the beat can hurt it.
        Zombie zombie = EntityType.HUSK.create(level);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.setSilent(true);
        zombie.moveTo(x, y, z, 180.0F, 0.0F);
        level.addFreshEntity(zombie);
        return zombie;
    }

    // A landed binding lash, as HermitVineProjectileEntity.afterEntityHit leaves it on its target.
    private static void beat(GameTestHelper helper, ServerLevel level, FakePlayer player, StandPower power,
            HermitPurpleStandEntity stand, Zombie target) {
        HermitVineProjectileEntity lash = new HermitVineProjectileEntity(stand, level);
        lash.setBinding(true);
        lash.setPos(target.getX(), target.getEyeY(), target.getZ());
        level.addFreshEntity(lash);
        stand.registerLash(lash);
        try {
            Field field = HermitVineProjectileEntity.class.getDeclaredField("ATTACHED_ENTITY");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            EntityDataAccessor<Integer> attached = (EntityDataAccessor<Integer>) field.get(null);
            lash.getEntityData().set(attached, target.getId());
        }
        catch (ReflectiveOperationException failure) {
            throw new AssertionError("Setup: could not attach the binding lash", failure);
        }
        helper.assertTrue(stand.getAttachedBindingLash() == lash, "Setup: the binding lash holds no target");
        HamonData hamon = HermitHamon.data(player).orElseThrow();
        hamon.setEnergy(hamon.getMaxEnergy());
        Ability beat = power.getAbility(HermitPurpleAddon.HP_BEAT_NAME);
        helper.assertTrue(beat != null && beat.checkConditions(power).isPositive(), "Setup: hp_beat was refused");
        BufferingState pressed = BufferingState.clickOnly();
        AbilityInput.keyPress(KEY, beat, player, null, InputMethod.CLICK, 0.0F, pressed, beat.getAbilityId());
        AbilityInput.keyRelease(KEY, player);
        helper.assertTrue(pressed.isActionSuccess, "Setup: hp_beat did not go off");
    }

    private static void guarded(Runnable close, Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException | Error failure) {
            close.run();
            throw failure;
        }
    }
}
