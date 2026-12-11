package rotp.addons.neo_stand.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.neo_stand.NeoStandAddon;
import rotp.addons.neo_stand.ability.BulletTimeService;
import rotp.addons.neo_stand.network.BulletTimeSyncPayload;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(NeoStandAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NeoStandWorldEffectsGameTests {
    private static final Vec3 MOTION = new Vec3(0.25D, 0.0D, 0.0D);

    private NeoStandWorldEffectsGameTests() {}

    @GameTest(template = "empty", templateNamespace = NeoStandAddon.MOD_ID,
            batch = "neo_stand_c8_bullet_time", timeoutTicks = 40)
    public static void altersAndCancelsAnActiveBulletTime(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        if (level.getGameTime() % 3L != 0L) {
            helper.runAfterDelay(1, () -> altersAndCancelsAnActiveBulletTime(helper));
            return;
        }
        Vec3 center = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        GameProfile profile = new GameProfile(UUID.randomUUID(), "NeoBulletOwner");
        ServerPlayer owner = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        owner.setPos(center);
        FakePlayer actor = player(level, "NeoBulletActor", center.add(400.0D, 0.0D, 0.0D));
        FakePlayer overlappingOwner = player(level, "NeoBulletOverlap", center);
        Pig target = new Pig(EntityType.PIG, level);
        target.setPos(center.add(3.0D, 0.0D, 0.0D));
        Pig distantTarget = new Pig(EntityType.PIG, level);
        distantTarget.setPos(center.add(BulletTimeService.RADIUS_BLOCKS + 5.0D, 0.0D, 0.0D));
        ItemEntity item = new ItemEntity(level, target.getX(), target.getY(), target.getZ(), new ItemStack(Items.STICK));
        StandPower power = PowerClass.STAND.attachGet(owner);
        List<BulletTimeSyncPayload> sync = new ArrayList<>();
        Connection transport = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(transport);
        try {
            owner.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, owner,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof BulletTimeSyncPayload payload) {
                        sync.add(payload);
                    }
                }

                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    send(packet);
                }
            };
            NetworkRegistry.onMinecraftRegister(transport, Set.of(BulletTimeSyncPayload.TYPE.id()));
            owner.setGameMode(GameType.SURVIVAL);
            helper.assertTrue(level.addFreshEntity(owner), "Setup: could not add the Bullet Time owner");
            power.setStand(ModStands.STAR_PLATINUM.get());
            power.setStamina(power.getMaxStamina());
            AbilityInput.keyPressMob(power.getAbility(NeoStandAddon.BULLET_TIME), owner, null, InputMethod.CLICK);
            StandEntity stand = power.getSummonedStandEntity();
            int castCooldown = power.getAbilityCooldown(NeoStandAddon.BULLET_TIME);
            helper.assertTrue(BulletTimeService.isActive(owner) && castCooldown > 0 && stand != null
                            && owner.hasEffect(NeoStandAddon.BULLET_TIME_EFFECT)
                            && stand.hasEffect(NeoStandAddon.BULLET_TIME_EFFECT)
                            && sync.stream().anyMatch(payload -> payload.active() && payload.dilationFactor() == 0.25F),
                    "Setup: the native cast did not start Bullet Time, its markers and cooldown");

            WorldEffects.Entry first = occurrence(level, owner);
            helper.assertTrue(first.key().modId().equals(NeoStandAddon.MOD_ID)
                            && first.type() == WorldEffects.Type.SLOW_FIELD
                            && first.name().equals(Component.translatable("effect.neojojostand.bullet_time"))
                            && first.magnitude().equals(new WorldEffects.Magnitude(0.25D, "multiplier"))
                            && first.bounds().equals(new WorldEffects.Bounds(Float.MIN_VALUE, 1.0D))
                            && first.canAlter(),
                    "Bullet Time did not report its owner, description, operation or native rate");
            helper.assertTrue(rate(target) == 0.25F && rate(distantTarget) == 1.0F,
                    "Bullet Time did not respect its native radius");
            ServerLevel otherLevel = level.getServer().getLevel(Level.NETHER);
            helper.assertTrue(otherLevel != null && otherLevel != level,
                    "Setup: a separate dimension is required");
            FakePlayer otherActor = player(otherLevel, "NeoBulletRemote", center);
            helper.assertTrue(WorldEffects.list(otherLevel).stream().noneMatch(entry -> entry.key().equals(first.key()))
                            && WorldEffects.find(otherLevel, first.key()).isEmpty()
                            && !first.alter(otherActor, 0.5D) && !first.cancel(otherActor),
                    "Bullet Time was accessible from another dimension");

            helper.assertTrue(!first.alter(actor, 0.0D) && !first.alter(actor, 1.01D)
                            && !first.alter(actor, Double.NaN) && rate(target) == 0.25F,
                    "An invalid alteration changed the Bullet Time rate");
            helper.assertTrue(first.alter(actor, 0.5D), "Bullet Time refused an in-range rate");
            WorldEffects.Entry altered = WorldEffects.find(level, first.key())
                    .orElseThrow(() -> new GameTestAssertException("Rate alteration lost the active occurrence"));
            helper.assertTrue(altered.magnitude().value() == 0.5D && rate(target) == 0.5F
                            && tickMotion(target) == MOTION.x * 0.5D && tickMotion(item) == MOTION.x * 0.5D
                            && sync.stream().anyMatch(payload -> payload.active() && payload.dilationFactor() == 0.5F),
                    "An altered rate did not govern the live field and movement");

            BulletTimeService.activate(overlappingOwner);
            helper.assertTrue(!occurrence(level, overlappingOwner).key().equals(first.key())
                            && rate(target) == 0.25F,
                    "An overlapping field did not keep its own identity and slower rate");
            BulletTimeService.cancel(overlappingOwner);
            helper.assertTrue(rate(target) == 0.5F, "Ending the overlapping field lost the altered rate");

            helper.assertTrue(first.cancel(actor), "Bullet Time cancellation did not end the active occurrence");
            helper.assertTrue(!BulletTimeService.isActive(owner)
                            && !owner.hasEffect(NeoStandAddon.BULLET_TIME_EFFECT)
                            && !stand.hasEffect(NeoStandAddon.BULLET_TIME_EFFECT)
                            && power.getAbilityCooldown(NeoStandAddon.BULLET_TIME) == castCooldown
                            && WorldEffects.find(level, first.key()).isEmpty()
                            && rate(target) == 1.0F && tickMotion(target) == MOTION.x && tickMotion(item) == MOTION.x,
                    "Cancellation did not clear the field and markers while preserving the native cooldown");

            BulletTimeService.activate(owner);
            WorldEffects.Entry next = occurrence(level, owner);
            helper.assertTrue(!first.key().equals(next.key()) && next.magnitude().value() == 0.25D
                            && !first.cancel(actor) && !first.alter(actor, 0.5D)
                            && BulletTimeService.isActive(owner),
                    "A stale world-effect entry reached the same owner's next Bullet Time");
        }
        finally {
            try {
                BulletTimeService.cancel(owner);
                BulletTimeService.cancel(overlappingOwner);
                if (power.isSummoned()) {
                    ModStands.STAR_PLATINUM.get().forceUnsummon(owner, power);
                }
                owner.discard();
            }
            finally {
                channel.finishAndReleaseAll();
            }
        }
        helper.succeed();
    }

    private static FakePlayer player(ServerLevel level, String name, Vec3 position) {
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
        player.setPos(position);
        return player;
    }

    private static WorldEffects.Entry occurrence(ServerLevel level, ServerPlayer owner) {
        return WorldEffects.list(level).stream().filter(entry -> entry.owner() == owner)
                .findFirst().orElseThrow(() -> new GameTestAssertException("Active Bullet Time was not listed"));
    }

    private static float rate(Entity entity) {
        return EntityTimeRates.rate(EntityTimeRates.Channel.BEING, entity);
    }

    private static double tickMotion(Entity entity) {
        entity.setDeltaMovement(MOTION);
        BulletTimeService.tickEntity(entity);
        return entity.getDeltaMovement().x;
    }
}
