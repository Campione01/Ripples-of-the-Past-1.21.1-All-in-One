package rotp.addons.oasis.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisConfig;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.OwnGround;
import rotp.addons.oasis.ground.Sunken;
import rotp.addons.oasis.network.HardLandPayload;
import rotp.addons.oasis.network.HeardPayload;
import rotp.addons.oasis.network.HeldToPayload;
import rotp.addons.oasis.network.SunkenPayload;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/** A slab of ground in the air, players on it with a connection of their own, and what they and their Stands do. */
final class OasisScene implements GameTestListener {
    private static final short KEY = 77;
    /** Vanilla protects a player for his first 60 ticks. */
    private static final int SPAWN_TICKS = 65;
    private static final int HALF = 6;
    static final int DEEP = 5;
    /** How far above {@link #feet} one stands on the {@link #slabFloor()}. */
    static final double SLAB_FLOOR = 2.5;

    final GameTestHelper helper;
    final ServerLevel level;
    /** Where one stands in the middle of the slab. */
    final BlockPos feet;
    final Actor user;
    private final Map<Integer, List<Runnable>> script = new HashMap<>();
    private final Map<BlockPos, BlockState> placed = new HashMap<>();
    private final boolean forcedChunk;
    private final List<Entity> spawned = new ArrayList<>();
    private final List<Actor> actors = new ArrayList<>();
    /** The test server starts without; a real one with. */
    private final boolean pvpBefore;

    OasisScene(GameTestHelper helper) {
        this(helper, Blocks.STONE);
    }

    OasisScene(GameTestHelper helper, Block ground) {
        this(helper, ground, helper.getLevel(), helper.absolutePos(BlockPos.ZERO).getY() + 20);
    }

    OasisScene(GameTestHelper helper, Block ground, ServerLevel level, int feetY) {
        this.helper = helper;
        this.level = level;
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        feet = new BlockPos(chunk.getMiddleBlockX(), feetY, chunk.getMiddleBlockZ());
        forcedChunk = level != helper.getLevel() && level.setChunkForced(chunk.x, chunk.z, true);
        pvpBefore = level.getServer().isPvpAllowed();
        helper.testInfo.addListener(this);
        // Only the test's own dimension has a prepared margin. A forced chunk still needs its ticking ring.
        if (level != helper.getLevel()) {
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            level.getServer().managedBlock(() -> {
                level.getChunkSource().pollTask();
                return level.isPositionEntityTicking(feet) || System.nanoTime() >= until;
            });
            check(level.isPositionEntityTicking(feet), "The suit's chunk did not start ticking entities");
        }
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                for (int y = 1; y <= DEEP; y++) {
                    place(feet.offset(x, -y, z), ground);
                }
            }
        }
        level.getServer().setPvpAllowed(true);
        noMeltingByChance();
        user = new Actor(0, 0);
        user.takeStand();
    }

    // It takes health, which most scenes count. Never put back, for scenes run side by side; whoever tests it sets its own.
    @SuppressWarnings("unchecked")
    private static void noMeltingByChance() {
        for (String key : List.of("melt.punchMeltChance", "melt.barrageMeltChance")) {
            ((ModConfigSpec.ConfigValue<Double>) OasisConfig.SPEC.getValues().get(key)).set(0.0);
        }
    }

    /** A floor of slabs over the whole slab of ground, with a storey of two blocks below it. */
    void slabFloor() {
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                place(feet.offset(x, 2, z), Blocks.STONE_SLAB);
            }
        }
    }

    /** What is told for one tick runs in the order it was told in; the test framework alone would shuffle it. */
    void at(int tick, Runnable what) {
        List<Runnable> steps = script.get(tick);
        if (steps == null) {
            List<Runnable> first = new ArrayList<>();
            script.put(tick, first);
            helper.runAfterDelay(SPAWN_TICKS + tick, () -> first.forEach(Runnable::run));
            steps = first;
        }
        steps.add(what);
    }

    /** Runs the clients of the players once in each tick from the given one on, before what is told for that tick. */
    void clientsFrom(int tick, int ticks) {
        for (int i = 0; i < ticks; i++) {
            at(tick + i, () -> actors.forEach(Actor::clientTick));
        }
    }

    void check(boolean condition, String otherwise) {
        helper.assertTrue(condition, otherwise);
    }

    void check(boolean condition, Supplier<String> otherwise) {
        if (!condition) {
            helper.fail(otherwise.get());
        }
    }

    void place(BlockPos pos, Block block) {
        placed.putIfAbsent(pos.immutable(), level.getBlockState(pos));
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    Actor player(double dx, double dz) {
        return new Actor(dx, dz);
    }

    /** Somebody who has left, as the game reads him at his next log-in from what it wrote as he left. */
    Actor back(Actor gone) {
        return new Actor(gone.player.getGameProfile(), null);
    }

    <M extends Mob> M mob(EntityType<M> type, double dx, double dz) {
        M mob = type.create(level);
        mob.setNoAi(false);
        mob.setPersistenceRequired();
        mob.goalSelector.removeAllGoals(goal -> true);
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.moveTo(feet.getX() + 0.5 + dx, feet.getY(), feet.getZ() + 0.5 + dz, 0, 0);
        mob.setOnGround(true);
        spawned.add(mob);
        check(level.addFreshEntity(mob), "Could not spawn " + type);
        return mob;
    }

    void remember(Entity entity) {
        spawned.add(entity);
    }

    double depthOf(LivingEntity body) {
        return feet.getY() - body.getY();
    }

    /** Whether the blocks as they are leave the body room. */
    boolean isFree(LivingEntity body) {
        Sunken held = Sunken.find(body);
        return held == null && level.noBlockCollision(body, body.getBoundingBox().deflate(1.0E-4));
    }

    /** One player: the server's, and a body that moves as his client would, from what the server has told it. */
    final class Actor {
        final ServerPlayer player;
        final Player client;
        final EmbeddedChannel channel;
        float forward;
        boolean jump;
        private boolean networkTicked;
        private boolean sneak;
        int corrections;
        /** Where the server says something made a noise. */
        final List<Vec3> heard = new ArrayList<>();
        @Nullable String kicked;

        Actor(double dx, double dz) {
            this(new GameProfile(UUID.randomUUID(), "Oasis" + actors.size()), Vec3.atBottomCenterOf(feet).add(dx, 0, dz));
        }

        /** @param start where he begins; null if he comes back to where he was saved, on what he rode */
        private Actor(GameProfile profile, @Nullable Vec3 start) {
            player =new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault()) {
                @Override
                public void tick() {
                    super.tick();
                    // A network tick runs the player's own part and undoes its movement. Without one it runs here.
                    if (!networkTicked) {
                        doTick();
                    }
                    networkTicked = false;
                }
            };
            client =new Player(level, feet, 0, profile) {
                @Override
                public boolean isSpectator() {
                    return false;
                }

                @Override
                public boolean isCreative() {
                    return false;
                }

                @Override
                public boolean isControlledByLocalInstance() {
                    return true;
                }
            };
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            new ServerGamePacketListenerImpl(level.getServer(), transport, player, CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet) {
                    receive(packet);
                }

                @Override
                public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
                    receive(packet);
                }

                @Override
                public void disconnect(DisconnectionDetails details) {
                    kicked = details.reason().getString();
                }
            };
            CompoundTag saved = start == null ? level.getServer().getPlayerList().load(player).orElse(null) : null;
            check(start != null || saved != null, "He was not saved");
            Vec3 place = start != null ? start : player.position();
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.moveTo(place.x, place.y, place.z, 0, 0);
            player.setOnGround(true);
            client.moveTo(place.x, place.y, place.z, 0, 0);
            client.setOnGround(true);
            level.addNewPlayer(player);
            actors.add(this);
            if (saved != null && saved.contains("RootVehicle")) {
                Entity ridden = EntityType.loadEntityRecursive(saved.getCompound("RootVehicle").getCompound("Entity"), level,
                        entity -> level.addWithUUID(entity) ? entity : null);
                check(ridden != null && player.startRiding(ridden, true), "What he rode did not come back");
                spawned.add(ridden);
            }
        }

        StandPower power() {
            return PowerClass.STAND.attachGet(player);
        }

        void takeStand() {
            StandPower power = power();
            check(StandPowerTransitions.insert(power, new StandInstance(OasisAddon.OASIS.get())).applied(), "The Stand was not taken");
            power.setResolveLevel(power.getMaxResolveLevel());
            power.setStamina(power.getMaxStamina());
            check(!power.isStaminaInfinite(), "The test needs a stamina that can run out");
        }

        OasisControllerEntity stand() {
            OasisControllerEntity stand = OasisAddon.controller(player);
            check(stand != null, "The suit is not on");
            return stand;
        }

        void summon() {
            OasisAddon.OASIS.get().onUserSummonCommand(player, power());
            stand();
        }

        /** @return whether a press of the key starts the move */
        boolean tries(String name, InputMethod method) {
            Ability ability = power().getAbility(name);
            BufferingState result = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, ability, player, null, method, 0, result, ability.getAbilityId());
            AbilityInput.keyRelease(KEY, player);
            return result.isActionSuccess;
        }

        /** Whether the server would refuse a press of the key before the move is even asked, a cooldown for one. */
        boolean isRefused(String name) {
            var entry = power().recomputeAvailableMoves().getContextVariationContainer(power().getAbility(name));
            return entry == null || !entry.conditionCheck.isPositive();
        }

        /** A press as the core takes it from the key. */
        void press(String name, InputMethod method) {
            Ability ability = power().getAbility(name);
            check(ability != null, "No ability " + name);
            var entry = power().recomputeAvailableMoves().getContextVariationContainer(ability);
            check(entry != null && entry.conditionCheck.isPositive(), "The server refuses " + name);
            BufferingState result = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, ability, player, null, method, 0, result, ability.getAbilityId());
            if (method == InputMethod.CLICK) {
                AbilityInput.keyRelease(KEY, player);
            }
            check(result.isActionSuccess, "The press did not start " + name);
        }

        void letGo() {
            AbilityInput.keyRelease(KEY, player);
        }

        /** Puts him somewhere on both sides before the scene begins. */
        void put(double dx, double dz) {
            put(dx, 0, dz);
        }

        void put(double dx, double dy, double dz) {
            Vec3 place = Vec3.atBottomCenterOf(feet).add(dx, dy, dz);
            player.moveTo(place.x, place.y, place.z, 0, 0);
            player.connection.resetPosition();
            client.moveTo(place.x, place.y, place.z, 0, 0);
        }

        /** His client is up in the air at once; the server hears of it with his next step. */
        void lift(double blocks, boolean hovers) {
            client.setPos(client.getX(), client.getY() + blocks, client.getZ());
            client.setDeltaMovement(Vec3.ZERO);
            client.setNoGravity(hovers);
            client.setOnGround(false);
        }

        void sneak(boolean on) {
            if (sneak != on) {
                sneak = on;
                client.setShiftKeyDown(on);
                player.connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(player,
                        on ? ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY : ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
            }
        }

        void look(float yaw, float pitch) {
            client.setYRot(yaw);
            client.setXRot(pitch);
            player.setYRot(yaw);
            player.setXRot(pitch);
        }

        private void receive(Packet<?> packet) {
            if (packet instanceof ClientboundPlayerPositionPacket position) {
                corrections++;
                client.setPos(position.getX(), position.getY(), position.getZ());
                client.setDeltaMovement(Vec3.ZERO);
                awaited = position.getId();
            }
            else if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof SunkenPayload sunken) {
                    OwnGround.onSunken(client, sunken);
                }
                else if (custom.payload() instanceof HardLandPayload land) {
                    OwnGround.onHardLand(client, land);
                }
                else if (custom.payload() instanceof HeldToPayload held) {
                    OwnGround.onHeldTo(client, held);
                }
                else if (custom.payload() instanceof HeardPayload noise) {
                    heard.add(noise.at());
                }
            }
        }

        private int awaited = -1;

        /** What LocalPlayer does in a tick: keys, travel, report. */
        void clientTick() {
            if (player.isRemoved() || !player.isAlive() || player.level() != level) {
                return;
            }
            if (awaited >= 0) {
                int id = awaited;
                awaited = -1;
                player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(id));
            }
            client.getAttributes().assignAllValues(player.getAttributes());
            boolean moved = OwnGround.move(client, new OwnGround.Wish(forward, 0, jump, sneak));
            if (jump && !moved && !OwnGround.holdsJump(client) && client.onGround()) {
                client.jumpFromGround();
            }
            client.setSpeed((float) client.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
            client.travel(moved ? Vec3.ZERO : new Vec3(0, 0, forward * 0.98));
            networkTicked = true;
            player.connection.tick();
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(
                    client.getX(), client.getY(), client.getZ(), client.getYRot(), client.getXRot(), client.onGround()));
        }

        void checkFollowed(String when) {
            check(kicked == null, () -> when + ": kicked, " + kicked);
            check(corrections == 0, () -> when + ": the server put the player back " + corrections + " times, now at "
                    + player.position() + ", his client at " + client.position());
            check(player.position().distanceToSqr(client.position()) < 1.0E-6, () -> when + ": server " + player.position()
                    + " and client " + client.position() + " do not agree");
        }
    }

    // ---- the end of the test

    private void close() {
        OwnGround.forget();
        level.getServer().setPvpAllowed(pvpBefore);
        for (Actor actor : actors) {
            StandPower power = actor.power();
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(actor.player, power);
            }
            if (!actor.player.isRemoved()) {
                actor.player.serverLevel().removePlayerImmediately(actor.player, Entity.RemovalReason.DISCARDED);
            }
            actor.channel.close();
        }
        spawned.forEach(Entity::discard);
        placed.forEach((pos, state) -> {
            // A chest or a hopper would spill what it holds, and the next scene may stand in the same chunk.
            Clearable.tryClear(level.getBlockEntity(pos));
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        });
        if (forcedChunk) {
            ChunkPos chunk = new ChunkPos(feet);
            level.setChunkForced(chunk.x, chunk.z, false);
        }
    }

    @Override
    public void testStructureLoaded(GameTestInfo info) {}

    @Override
    public void testPassed(GameTestInfo info, GameTestRunner runner) {
        close();
    }

    @Override
    public void testFailed(GameTestInfo info, GameTestRunner runner) {
        close();
    }

    @Override
    public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
}
