package rotp.addons.justice;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.justice.JusticeDisguise.Mode;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Justice's answers to the Stand nullification (R773 JU1 to JU3). Every test is a batch of its own: the core's sweep
 * clears the effects of the players in its box, and Fog reaches 150 blocks, so no other test may run at the same time.
 * The users are real server players, as in JusticeGameTests.
 */
@GameTestHolder(JusticeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class JusticeNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private JusticeNullificationGameTests() {}

    @GameTest(template = "empty", templateNamespace = JusticeAddon.MOD_ID, batch = "rotp_justice_stand_target_nullification",
            timeoutTicks = 60)
    public static void targetLeavesJusticeFogWithoutEndingTheField(GameTestHelper helper) {
        Scene scene = new Scene(helper, 164);
        ServerPlayer nullifier = scene.player("JusticeTargetCaller", -2, 0);
        ServerPlayer foreign = scene.player("JusticeTargetSource", 0, 0);
        Cow target = scene.spawn(EntityType.COW, 1, 0, 0);
        Cow bystander = scene.spawn(EntityType.COW, 1, 0, 0.4D);
        Cow protectedPuppet = scene.spawn(EntityType.COW, 2, 0, 1);
        Zombie original = scene.spawn(EntityType.ZOMBIE, 0, 0, -3);
        Spider attacker = scene.spawn(EntityType.SPIDER, 0, 0, -4);
        Spider otherHunter = scene.spawn(EntityType.SPIDER, 0, 0, -5);
        JusticeGameEvents.perform(foreign, JusticeAddon.Move.FOG);
        enlist(foreign, target);
        enlist(foreign, bystander);
        enlist(foreign, protectedPuppet);
        JusticeFogPuppet fog = JusticeGameEvents.fogOf(scene.level.getServer());
        target.setHealth(target.getMaxHealth() * 0.8F);
        fog.onHurt(target, 1.0F);
        JusticeGameEvents.perform(nullifier, JusticeAddon.Move.FOG);
        enlist(nullifier, protectedPuppet);
        bystander.setHealth(bystander.getMaxHealth() * 0.8F);
        fog.onHurt(bystander, 1.0F);
        protectedPuppet.setHealth(protectedPuppet.getMaxHealth() * 0.8F);
        fog.onHurt(protectedPuppet, 1.0F);
        target.setDeltaMovement(Vec3.ZERO);
        bystander.setDeltaMovement(Vec3.ZERO);
        protectedPuppet.setDeltaMovement(Vec3.ZERO);
        target.setTarget(original);
        attacker.setTarget(foreign);
        scene.check(fog.hasInjurySmoke(target) && fog.hasInjurySmoke(bystander)
                && fog.castersWithPuppetsIn(mob -> mob == protectedPuppet).size() == 2, "Fixture: missing fog layers");
        scene.startTicking(foreign);
        helper.runAfterDelay(14, () -> {
            scene.check(target.getTarget() == attacker && bystander.getTarget() == attacker,
                    "Fixture: the fog did not direct both puppets");
            target.setHealth(target.getMaxHealth() * 0.04F);
            StandNullificationEvent.postStandTarget(nullifier, target, DISABLER);
            scene.check(target.isAlive() && !fog.isRetained(target) && target.getTarget() == original,
                    "A58 Justice did not restore the exact puppet's original AI");
            scene.check(JusticeGameEvents.hasFog(foreign) && fog.isRetained(bystander) && bystander.getTarget() == attacker,
                    "A58 Justice changed the bystander's puppet or stopped its fog");
            scene.check(!fog.hasInjurySmoke(target) && fog.hasInjurySmoke(bystander),
                    "A58 Justice did not clear just the target's foreign wound smoke");
            StandNullificationEvent.postStandTarget(nullifier, protectedPuppet, DISABLER);
            scene.check(fog.castersWithPuppetsIn(mob -> mob == protectedPuppet).equals(List.of(nullifier.getUUID())),
                    "A58 Justice did not preserve the nullifier's layer of a shared puppet");
            scene.check(fog.hasInjurySmoke(protectedPuppet), "A58 Justice cleared the nullifier's layer of a shared wound");
            helper.runAfterDelay(6, () -> {
                scene.check(!fog.isRetained(target) && target.getTarget() == original,
                        "A58 Justice let the same fog seize the released puppet again");
                scene.check(fog.isRetained(bystander) && bystander.getTarget() == attacker,
                        "A58 Justice did not preserve the bystander's puppet across the next fog tick");
                checkTargetedGuiseAndTrade(scene, nullifier, foreign, attacker, otherHunter);
                helper.succeed();
            });
        });
    }

    private static void checkTargetedGuiseAndTrade(Scene scene, ServerPlayer nullifier, ServerPlayer foreign,
            Spider hunter, Spider otherHunter) {
        Villager foreignTrade = scene.villager(3, 0, foreign);
        Villager ownTrade = scene.villager(3, 0.4D, nullifier);
        MerchantOffer foreignOffer = foreignTrade.getOffers().get(0);
        MerchantOffer ownOffer = ownTrade.getOffers().get(0);
        foreignOffer.increaseUses();
        scene.check(foreignOffer.getSpecialPriceDiff() == -4 && ownOffer.getSpecialPriceDiff() == -4,
                "Fixture: the linked trade discounts did not apply");
        StandNullificationEvent.postStandTarget(nullifier, foreignTrade, DISABLER);
        StandNullificationEvent.postStandTarget(nullifier, ownTrade, DISABLER);
        scene.check(foreignOffer.getSpecialPriceDiff() == 0 && foreignOffer.getUses() == 1
                        && foreignTrade.getTradingPlayer() == foreign && ownOffer.getSpecialPriceDiff() == -4,
                "A58 Justice changed a completed trade, a protected quote, or failed to restore the target's quote");

        hunter.setTarget(foreign);
        otherHunter.setTarget(foreign);
        scene.check(hunter.getTarget() == null && otherHunter.getTarget() == null,
                "Fixture: the disguise did not suppress both real AI targets");
        StandNullificationEvent.postStandTarget(nullifier, hunter, DISABLER);
        scene.check(hunter.getTarget() == foreign && otherHunter.getTarget() == null,
                "A58 Justice changed the bystander's AI or failed to restore an attributable disguise target");
        hunter.setTarget(foreign);
        scene.check(hunter.getTarget() == foreign, "A58 Justice let the same disguise suppress the freed AI again");
        StandNullificationEvent.postStandTarget(nullifier, foreign, DISABLER);
        scene.check(JusticeDisguise.getMode(foreign) == Mode.VILLAGER && JusticeGameEvents.hasFog(foreign),
                "A58 Justice ended the recipient's self-owned disguise or fog");
    }

    // R773 JU1: the puppets of another caster in range are alive and no longer retained, the fog is off and the puppet is
    // back on the target it had; the caster's own puppets and those of a caster out of range stay retained.
    @GameTest(template = "empty", templateNamespace = JusticeAddon.MOD_ID, batch = "rotp_justice_stand_nullification_fog",
            timeoutTicks = 60)
    public static void anotherCastersFogPuppetsAreLetGoAliveAndTheRestStays(GameTestHelper helper) {
        Scene scene = new Scene(helper, 140);
        ServerPlayer nullifier = scene.player("JusticeNullifier", 0, 0);
        ServerPlayer other = scene.player("JusticeNullOther", 0, 0);
        ServerPlayer far = scene.player("JusticeNullFar", 6, 0);
        Cow ownPuppet = scene.spawn(EntityType.COW, 0, 0, 1);
        Cow puppet = scene.spawn(EntityType.COW, 1, 0, 0);
        Cow farPuppet = scene.spawn(EntityType.COW, 6, 0, 1);
        Zombie decoy = scene.spawn(EntityType.ZOMBIE, 0, 0, -3);
        Spider attacker = scene.spawn(EntityType.SPIDER, 0, 0, -4);
        for (ServerPlayer caster : List.of(nullifier, other, far)) {
            JusticeGameEvents.perform(caster, JusticeAddon.Move.FOG);
        }
        // Each puppet is enlisted by its caster's own click and healed at once, so that no other fog takes it too.
        enlist(other, puppet);
        enlist(nullifier, ownPuppet);
        enlist(far, farPuppet);
        JusticeFogPuppet fog = JusticeGameEvents.fogOf(scene.level.getServer());
        scene.check(fog.isRetained(puppet) && fog.isRetained(ownPuppet) && fog.isRetained(farPuppet),
                "Setup: each caster's click did not retain its low-health mob");
        puppet.setTarget(decoy);
        attacker.setTarget(other);
        scene.startTicking(other);
        helper.runAfterDelay(14, () -> {
            scene.check(puppet.getTarget() == attacker,
                    "Setup: the caster's own tick did not send the puppet after his attacker: " + puppet.getTarget());
            StandNullificationEvent.post(nullifier, scene.origin, 2.0D, DISABLER);
            scene.check(puppet.isAlive() && !fog.isRetained(puppet) && !JusticeGameEvents.hasFog(other),
                    "Another caster's puppet in range was killed or is still retained, or his fog is still on");
            scene.check(puppet.getTarget() == decoy,
                    "The released puppet did not go back to the target it had before the fog: " + puppet.getTarget());
            scene.check(scene.lastVisual(other) != null && !scene.lastVisual(other).fog(),
                    "The caster whose fog ended was not told that it is off: " + scene.lastVisual(other));
            scene.check(JusticeGameEvents.hasFog(nullifier) && fog.isRetained(ownPuppet) && ownPuppet.isAlive(),
                    "The nullifier's own fog or puppet was touched");
            scene.check(JusticeGameEvents.hasFog(far) && fog.isRetained(farPuppet),
                    "A fog whose puppets are out of range was ended");
            JusticeGameEvents.logout(new PlayerEvent.PlayerLoggedOutEvent(other));
            scene.check(puppet.isAlive(), "The released puppet was killed when its caster logged out");
            JusticeGameEvents.logout(new PlayerEvent.PlayerLoggedOutEvent(far));
            scene.check(!farPuppet.isAlive(), "The puppet out of range is no longer retained by its caster's fog");
            helper.succeed();
        });
    }

    // R773 JU2: the house of another owner with a block in range is taken down, the villager in range that another
    // caster trades with gets its price back; the nullifier's house and what is out of range stay.
    @GameTest(template = "empty", templateNamespace = JusticeAddon.MOD_ID, batch = "rotp_justice_stand_nullification_house",
            timeoutTicks = 40)
    public static void anotherOwnersHouseAndVillagerDiscountEndInRange(GameTestHelper helper) {
        Scene scene = new Scene(helper, 150);
        ServerPlayer other = scene.player("JusticeHouseOther", -4, -4);
        ServerPlayer far = scene.player("JusticeHouseFar", 3, -4);
        ServerPlayer nullifier = scene.player("JusticeHouseNullifier", -4, 0);
        for (ServerPlayer owner : List.of(other, far, nullifier)) {
            scene.check(JusticeIllusion.spawn(owner) > 0, "Setup: the house of " + owner.getGameProfile().getName() + " was not built");
        }
        BlockPos otherRoof = other.blockPosition().above(4);
        BlockPos farRoof = far.blockPosition().above(4);
        BlockPos ownRoof = nullifier.blockPosition().above(4);
        scene.check(isBricks(scene, otherRoof) && isBricks(scene, farRoof) && isBricks(scene, ownRoof),
                "Setup: a house has no roof");
        Villager inRange = scene.villager(-4, 1, other);
        Villager outOfRange = scene.villager(3, -4, far);
        MerchantOffer inRangeOffer = inRange.getOffers().get(0);
        MerchantOffer outOfRangeOffer = outOfRange.getOffers().get(0);
        scene.check(inRangeOffer.getSpecialPriceDiff() == -4 && outOfRangeOffer.getSpecialPriceDiff() == -4,
                "Setup: the Villager guise did not price the offers down");
        Vec3 centre = nullifier.position();
        StandNullificationEvent.post(nullifier, centre, 2.0D, DISABLER);
        scene.check(!isBricks(scene, otherRoof) && !scene.hasHouse(other),
                "The house of another owner with bricks in range was not taken down");
        scene.check(isBricks(scene, farRoof) && scene.hasHouse(far),
                "A house out of range was taken down");
        scene.check(isBricks(scene, ownRoof) && scene.hasHouse(nullifier), "The nullifier's own house was taken down");
        scene.check(inRangeOffer.getSpecialPriceDiff() == 0 && JusticeDisguise.tradeCasterOf(inRange) == null,
                "The discount of a villager in range was not ended through its trade: " + inRangeOffer.getSpecialPriceDiff());
        scene.check(outOfRangeOffer.getSpecialPriceDiff() == -4 && far.getUUID().equals(JusticeDisguise.tradeCasterOf(outOfRange)),
                "The trade of a villager out of range was ended");
        helper.succeed();
    }

    // R773 JU3: the guise of another caster in range ends and its clients are told; one out of range and the nullifier's own stay.
    @GameTest(template = "empty", templateNamespace = JusticeAddon.MOD_ID, batch = "rotp_justice_stand_nullification_disguise",
            timeoutTicks = 40)
    public static void anotherCastersDisguiseEndsInRange(GameTestHelper helper) {
        Scene scene = new Scene(helper, 160);
        ServerPlayer nullifier = scene.player("JusticeGuiseNullifier", 0, 0);
        ServerPlayer other = scene.player("JusticeGuiseOther", 1, 0);
        ServerPlayer far = scene.player("JusticeGuiseFar", 6, 0);
        for (ServerPlayer caster : List.of(nullifier, other, far)) {
            JusticeDisguise.cycle(caster);
            scene.check(JusticeDisguise.getMode(caster) == Mode.VILLAGER, "Setup: the first click was not Villager");
        }
        StandNullificationEvent.post(nullifier, scene.origin, 2.0D, DISABLER);
        scene.check(JusticeDisguise.getMode(other) == Mode.NONE,
                "The guise of another caster in range was not ended: " + JusticeDisguise.getMode(other));
        scene.check(scene.lastVisual(other) != null && scene.lastVisual(other).mode() == Mode.NONE,
                "The caster whose guise ended was not told: " + scene.lastVisual(other));
        scene.check(JusticeDisguise.getMode(far) == Mode.VILLAGER, "A guise out of range was ended");
        scene.check(JusticeDisguise.getMode(nullifier) == Mode.VILLAGER, "The nullifier's own guise was ended");
        helper.succeed();
    }

    private static boolean isBricks(Scene scene, BlockPos pos) {
        return scene.level.getBlockState(pos).is(Blocks.STONE_BRICKS);
    }

    private static void enlist(ServerPlayer caster, Cow cow) {
        cow.setHealth(cow.getMaxHealth() * 0.04F);
        JusticeGameEvents.perform(caster, JusticeAddon.Move.PUPPET);
        cow.setHealth(cow.getMaxHealth());
    }

    private static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 origin;
        final List<ServerPlayer> players = new ArrayList<>();
        final List<CapturingListener> listeners = new ArrayList<>();
        final List<ServerPlayer> ticking = new ArrayList<>();
        final List<Mob> mobs = new ArrayList<>();
        boolean closed;

        Scene(GameTestHelper helper, int height) {
            this.helper = helper;
            level = helper.getLevel();
            BlockPos base = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(base);
            origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + height, chunk.getMiddleBlockZ() + 0.5);
            helper.testInfo.addListener(this);
        }

        ServerPlayer player(String name, double dx, double dz) {
            MinecraftServer server = level.getServer();
            GameProfile profile = new GameProfile(UUID.randomUUID(), name);
            ServerPlayer player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            CapturingListener packets = new CapturingListener(
                    server, connection, player, CommonListenerCookie.createInitial(profile, false));
            player.moveTo(origin.x + dx, origin.y, origin.z + dz, 0, 0);
            level.addNewPlayer(player);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            players.add(player);
            listeners.add(packets);
            return player;
        }

        <T extends Mob> T spawn(EntityType<T> type, double dx, double dy, double dz) {
            T actor = type.create(level);
            check(actor != null, "Could not create " + type);
            actor.setNoAi(true);
            actor.setNoGravity(true);
            actor.moveTo(origin.x + dx, origin.y + dy, origin.z + dz, 0, 0);
            mobs.add(actor);
            check(level.addFreshEntity(actor), "Could not add " + type);
            return actor;
        }

        Villager villager(double dx, double dz, ServerPlayer customer) {
            Villager villager = spawn(EntityType.VILLAGER, dx, 0, dz);
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            MerchantOffer offer = new MerchantOffer(new ItemCost(Items.EMERALD, 16), new ItemStack(Items.APPLE), 8, 1, 0.0F);
            villager.getOffers().clear();
            villager.getOffers().add(offer);
            check(JusticeDisguise.cycle(customer) == Mode.VILLAGER, "Setup: the first click was not Villager");
            villager.setTradingPlayer(customer);
            JusticeDisguise.beginTrade(villager, customer);
            return villager;
        }

        boolean hasHouse(ServerPlayer owner) {
            return JusticeIllusion.ownersWithBlocksIn(level, pos -> true).contains(owner.getUUID());
        }

        JusticeVisualPayload lastVisual(ServerPlayer player) {
            JusticeVisualPayload found = null;
            for (Packet<?> packet : listeners.get(players.indexOf(player)).sent) {
                if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof JusticeVisualPayload payload) {
                    found = payload;
                }
            }
            return found;
        }

        // As the player's connection ticks it: PlayerTickEvent comes from doTick, not from the level's tick.
        void startTicking(ServerPlayer player) {
            if (ticking.isEmpty()) {
                helper.onEachTick(() -> {
                    if (!closed) {
                        ticking.forEach(ServerPlayer::doTick);
                    }
                });
            }
            ticking.add(player);
        }

        void check(boolean ok, String detail) {
            helper.assertTrue(ok, detail);
        }

        void close() {
            if (closed) return;
            closed = true;
            players.forEach(player -> JusticeGameEvents.logout(new PlayerEvent.PlayerLoggedOutEvent(player)));
            mobs.forEach(Mob::discard);
            players.forEach(ServerPlayer::discard);
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }

    private static final class CapturingListener extends ServerGamePacketListenerImpl {
        final List<Packet<?>> sent = new ArrayList<>();

        CapturingListener(MinecraftServer server, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
            super(server, connection, player, cookie);
        }

        @Override
        public void send(Packet<?> packet) {
            sent.add(packet);
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            sent.add(packet);
        }
    }
}
