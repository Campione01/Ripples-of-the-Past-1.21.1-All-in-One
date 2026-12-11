package rotp.addons.bnrwk;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.bnrwk.BnrwkAbility.Move;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

/** Evidence pass 2 row NEW-BNRWK-2: X on Plant Bomb with the crosshair on a cow, through the client's input packet. */
@GameTestHolder(BnrwkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BnrwkInputPacketGameTests {
    private static final short KEY = 7;

    private BnrwkInputPacketGameTests() {}

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 60)
    public static void plantBombKeyOnACowPinsTheCow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(base);
        Vec3 origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + 102, chunk.getMiddleBlockZ() + 0.5);
        ServerPlayer user = mockPlayer(helper, "BnrwkPacket");
        user.setNoGravity(true);
        user.teleportTo(level, origin.x, origin.y, origin.z, 0.0F, 0.0F);
        StandPower power = PowerClass.STAND.attachGet(user);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(BnrwkAddon.STAND.get())).applied(),
                "Could not grant the Stand");
        helper.assertTrue(BnrwkAddon.STAND.get().summon(user, power), "Could not summon the Stand");
        power.setStamina(power.getMaxStamina());
        Cow cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(origin.x, origin.y, origin.z + 2.5, 180.0F, 0.0F);
        level.addFreshEntity(cow);
        String[] pressed = { "no press" };
        helper.runAfterDelay(5, () -> {
            // the crosshair on the cow, as the player in the evidence pass held it
            user.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
            ActionTarget aim = new ActionTarget(cow);
            Ability plant = power.getAbility(Move.PLANT_BOMB.id);
            AbilityConditionCheck slot = resolve(power, plant);
            helper.assertTrue(slot != null && slot.ability == plant && slot.conditionCheck.isPositive(),
                    "The Plant Bomb slot is not usable: " + (slot == null ? "nothing" : slot.conditionCheck.getWarning()));
            long generation = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(KEY) + 1;
            handle(helper, user, ClAbilityInputPacket.keyPress(KEY, generation, user, plant, slot.ability,
                    AbilityInput.InputEventType.PRESS_CLICK, 0, aim, aim));
            pressed[0] = String.valueOf(power.getSummonedStandEntity() == null ? null
                    : power.getSummonedStandEntity().getCurStandAction());
            handle(helper, user, ClAbilityInputPacket.releaseHold(KEY, generation));
        });
        helper.runAfterDelay(12, () -> {
            List<ClockBombEntity> pins = level.getEntitiesOfClass(ClockBombEntity.class, new AABB(origin, origin).inflate(8, 4, 8));
            helper.assertTrue(pins.size() == 1 && pins.get(0).isAttachedTo(cow),
                    "Plant Bomb with the crosshair on the cow did not pin it: " + pins.size() + " pins, Stand at "
                            + (power.getSummonedStandEntity() == null ? "none"
                                    : power.getSummonedStandEntity().position().subtract(origin))
                            + ", stamina spent " + (power.getMaxStamina() - power.getStamina()) + ", action after the press " + pressed[0]);
            pins.forEach(ClockBombEntity::discard);
            cow.discard();
            helper.succeed();
        });
    }

    private static AbilityConditionCheck resolve(StandPower power, Ability ability) {
        try {
            Field cached = Power.class.getDeclaredField("cachedMovesThisTick");
            cached.setAccessible(true);
            cached.setBoolean(power, false);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Power.cachedMovesThisTick is not reachable", e);
        }
        return power.updateAvailableMoves().getContextVariationContainer(ability);
    }

    // the press through the packet's codec and the server's handler, as lane BTD's BitesTheDustSafetyGameTests does
    private static void handle(GameTestHelper helper, ServerPlayer player, ClAbilityInputPacket sent) {
        IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
                    if (method.getName().equals("player")) {
                        return player;
                    }
                    throw new UnsupportedOperationException("fixture: the handler asked for " + method.getName());
                });
        Field typeField;
        Object registeredType;
        try {
            typeField = ClAbilityInputPacket.class.getDeclaredField("type");
            typeField.setAccessible(true);
            registeredType = typeField.get(null);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("fixture: cannot read the packet type", e);
        }
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            ClAbilityInputPacket.Handler handler = new ClAbilityInputPacket.Handler(JojoMod.resLoc("clkey"));
            handler.encode(sent, buf);
            handler.handle(handler.decode(buf), context);
        }
        finally {
            buf.release();
            try {
                typeField.set(null, registeredType);
            }
            catch (ReflectiveOperationException e) {
                throw new IllegalStateException("fixture: cannot restore the packet type", e);
            }
        }
    }

    private static ServerPlayer mockPlayer(GameTestHelper helper, String name) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile,
                cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        helper.testInfo.addListener(new GameTestListener() {
            private void exit() {
                if (!player.hasDisconnected() && player.connection != null) {
                    player.connection.disconnect(Component.literal("BNRWK packet test complete"));
                }
            }
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { exit(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { exit(); }
            @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { exit(); }
        });
        return player;
    }
}
