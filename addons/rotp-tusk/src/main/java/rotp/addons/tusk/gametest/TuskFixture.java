package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.tusk.GameTestChunkTickets;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

final class TuskFixture implements AutoCloseable, GameTestListener {
    static final int TIMEOUT_TICKS = GameTestChunkTickets.WAIT_TICKS + 220;
    private static final short INPUT_KEY = 91;

    private final GameTestHelper helper;
    final ServerLevel level;
    ServerPlayer owner;
    final EmbeddedChannel channel;
    final Vec3 feet;
    private final List<Entity> extras = new ArrayList<>();
    private boolean closed;

    static void whenTicking(GameTestHelper helper, Runnable test) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, test);
    }

    TuskFixture(GameTestHelper helper, String name) {
        this.helper = helper;
        level = helper.getLevel();
        feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        owner = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
        helper.testInfo.addListener(this);
        owner.setGameMode(GameType.SURVIVAL);
        positionOwner();
    }

    void positionOwner() {
        owner.moveTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
        owner.setYHeadRot(0.0F);
        owner.yHeadRotO = 0.0F;
        owner.setDeltaMovement(Vec3.ZERO);
        owner.setNoGravity(true);
    }

    StandPower power() {
        return PowerClass.STAND.attachGet(owner);
    }

    void giveTusk(int resolve) {
        giveUnevolvedTusk(resolve);
        restoreUnlocksThrough(Math.min(resolve, TuskAddon.ACT_4));
    }

    void giveUnevolvedTusk(int resolve) {
        StandPower power = power();
        StandPowerTransitions.Result result =
                StandPowerTransitions.insert(power, new StandInstance(TuskAddon.TUSK.get()));
        helper.assertTrue(result.status() == StandPowerTransitions.Status.APPLIED,
                "Could not grant Tusk: " + result.status());
        power.setResolveLevel(resolve);
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(power.getResolveLevel() == resolve, "Could not set Resolve to " + resolve);
    }

    void restoreAct3Unlock() {
        restoreUnlocksThrough(TuskAddon.ACT_3);
    }

    // Combat fixtures start with earned acts. Evolution tests grant a fresh Stand instead.
    void restoreUnlocksThrough(int act) {
        var state = TuskAddon.state(owner);
        if (act < TuskAddon.ACT_2 || state.evolution().hasUnlock(act)) {
            return;
        }
        var saved = state.toNBT();
        int earned = saved.getInt("UnlockedActs");
        for (int step = TuskAddon.ACT_2; step <= act; step++) {
            earned |= 1 << step;
        }
        saved.putInt("UnlockedActs", earned);
        state.fromNBT(saved);
    }

    TuskEntity summon() {
        helper.assertTrue(TuskAddon.TUSK.get().summon(owner, power()), "Could not summon Tusk");
        return stand();
    }

    TuskEntity stand() {
        var summoned = power().getSummonedStandEntity();
        helper.assertTrue(summoned instanceof TuskEntity, "The summoned stand is not a TuskEntity: " + summoned);
        return (TuskEntity) summoned;
    }

    Zombie spawnStillZombie(Vec3 position) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        helper.assertTrue(zombie != null, "Could not create the punch target");
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.setPersistenceRequired();
        // Keep sunlight from changing the target's health.
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.moveTo(position.x, position.y, position.z, 0.0F, 0.0F);
        extras.add(zombie);
        helper.assertTrue(level.addFreshEntity(zombie), "Could not add the punch target");
        return zombie;
    }

    void tickPlayer() {
        owner.doTick();
    }

    // A fresh survival player ignores harm for 60 ticks; a target in a test has to take it at once.
    void clearSpawnProtection() {
        try {
            var protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            protection.setInt(owner, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not clear the mock player's spawn protection", e);
        }
    }

    void respawn() {
        owner = level.getServer().getPlayerList().respawn(owner, false, Entity.RemovalReason.KILLED);
        // The vanilla client command normally transfers the packet listener to the new player.
        owner.connection.player = owner;
        positionOwner();
    }

    void click(String name) {
        StandPower power = power();
        var ability = power.getAbility(name);
        helper.assertTrue(ability != null, "The moveset has no " + name);
        var checked = power.updateAvailableMoves().getContextVariationContainer(ability);
        helper.assertTrue(checked != null && AbilityInput.withConditionCheck(checked, owner, InputMethod.CLICK),
                "CLICK preflight refused " + name + ": " + (checked == null ? "unavailable" : checked.conditionCheck));
        BufferingState buffering = BufferingState.clickOnly();
        AbilityInput.keyPress(INPUT_KEY, checked.ability, owner, null, InputMethod.CLICK, 0.0F, buffering, ability.abilityId);
        AbilityInput.keyRelease(INPUT_KEY, owner);
        helper.assertTrue(buffering.isActionSuccess, "CLICK did not start " + name);
    }

    boolean drainForPayload(Class<? extends CustomPacketPayload> payloadType) {
        return drainPayload(payloadType) != null;
    }

    <T extends CustomPacketPayload> T drainPayload(Class<T> payloadType) {
        channel.flushOutbound();
        T found = null;
        for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) {
            if (message instanceof ClientboundCustomPayloadPacket packet && payloadType.isInstance(packet.payload())) {
                found = payloadType.cast(packet.payload());
            }
        }
        return found;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        extras.forEach(Entity::discard);
        StandPower power = power();
        if (power.isSummoned() && power.getPowerType() != null) {
            power.getPowerType().forceUnsummon(owner, power);
        }
        owner.connection.disconnect(Component.literal("Tusk GameTest complete"));
    }

    @Override
    public void testStructureLoaded(GameTestInfo test) {}

    @Override
    public void testPassed(GameTestInfo test, GameTestRunner runner) {
        close();
    }

    @Override
    public void testFailed(GameTestInfo test, GameTestRunner runner) {
        close();
    }

    @Override
    public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
        close();
    }
}
