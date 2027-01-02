package rotp.addons.gratefuldead.gametest;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.service.AgingDamage;
import rotp.addons.gratefuldead.state.LivingAgingState;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.init.ModEntityAttributes;

@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AgingDamageGameTests {
    private AgingDamageGameTests() {}

    @GameTest(template = "empty", batch = "gd_aging_damage")
    public static void oldAgeHurtsWithoutThrowingItsVictimAbout(GameTestHelper helper) {
        var victim = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 1));
        float before = victim.getHealth();
        AgingDamage.hurt(victim, 1, null);
        helper.assertTrue(victim.getHealth() < before, "Setup: the cow took no harm");
        helper.assertValueEqual(victim.getDeltaMovement().horizontalDistance(), 0.0,
                "The speed old age gave its victim: 1.16 knocked nobody back without an attacker");
        helper.succeed();
    }

    /** Native Haste IV swings in 2 ticks; old age stretches that, it does not start from a human's 6. */
    @GameTest(template = "empty", batch = "gd_aging_damage")
    public static void oldAgeSlowsTheArmItsHasteMadeFast(GameTestHelper helper) {
        Player aged = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        aged.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        helper.assertTrue(helper.getLevel().addFreshEntity(aged), "Setup: could not add the player");
        try {
            NativeGifts.lend(aged, GratefulDeadAddon.id("game_test_haste"), NativeGift.HASTE, 4, 600);
            helper.assertValueEqual(swingTicks(aged), 2, "Setup: the ticks a young arm swings");
            LivingAgingState.get(aged).age(aged, aged.getUUID(), 0, 0.5F);
            int stretched = (int) Math.ceil(2 / LivingAgingState.strengthEfficiency(0.5F));
            helper.assertTrue(stretched > 6, "Setup: half aged is too young, " + stretched);
            helper.assertValueEqual(swingTicks(aged), stretched, "The ticks an old arm swings");
        }
        finally {
            aged.discard();
        }
        helper.succeed();
    }

    /** King Crimson's Epitaph and every other rewind of a living body go by EntityStateRestore. */
    @GameTest(template = "empty", batch = "gd_aging_rewind")
    public static void aBodyPutBackToBeforeItAgedIsYoungAgain(GameTestHelper helper) {
        ServerPlayer player = OwnThingsStayYoungGameTests.user(helper, "gd-young-again");
        Wolf wolf = OwnThingsStayYoungGameTests.still(helper, 3.0);
        wolf.setNoAi(false);
        try {
            for (LivingEntity target : List.of(wolf, player)) {
                helper.assertTrue(!target.hasData(GratefulDeadAddon.LIVING_AGING), "Setup: " + target + " has aged before");
                List<Double> young = body(target);
                EntityStateRestore.Snapshot before = EntityStateRestore.capture(target);
                LivingAgingState aging = LivingAgingState.get(target);
                aging.age(target, UUID.randomUUID(), 0, 1.0F);
                aging.tickServer(helper.getLevel(), target);
                helper.assertTrue(target.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0
                        && (target instanceof Mob mob ? mob.isNoAi() : player.getForcedPose() == Pose.SWIMMING),
                        "Setup: age did not lay " + target + " low");

                EntityStateRestore.restore(target, before, ProofItems.STAY);
                helper.assertTrue(!target.hasData(GratefulDeadAddon.LIVING_AGING), target + " put back is still aged");
                helper.assertTrue(body(target).equals(young), target + " put back to before it aged has " + body(target)
                        + " of speed, strength, jump and Stand strength instead of " + young);
                helper.assertTrue(target instanceof Mob mob ? !mob.isNoAi() : player.getForcedPose() == null,
                        target + " put back to before it aged still lies there");
            }
            helper.succeed();
        }
        finally {
            wolf.discard();
            player.getServer().getPlayerList().remove(player);
        }
    }

    /** The state of then knows nothing of a collapse since, and a forced pose is in no saved data. */
    @GameTest(template = "empty", batch = "gd_aging_rewind_lesser")
    public static void aBodyPutBackToALesserAgeStandsUpAgain(GameTestHelper helper) {
        ServerPlayer player = OwnThingsStayYoungGameTests.user(helper, "gd-stands-up");
        Wolf wolf = OwnThingsStayYoungGameTests.still(helper, 3.0);
        wolf.setNoAi(false);
        try {
            for (LivingEntity target : List.of(wolf, player)) {
                // aged a little, and grown young again with the state still there
                for (float then : new float[] { 0.3F, 0.0F }) {
                    LivingAgingState.get(target).clearImmediately(target);
                    if (then > 0) LivingAgingState.get(target).age(target, target.getUUID(), 0, then);
                    LivingAgingState.get(target).tickServer(helper.getLevel(), target);
                    EntityStateRestore.Snapshot before = EntityStateRestore.capture(target);
                    LivingAgingState.get(target).age(target, target.getUUID(), 0, 1.0F);
                    LivingAgingState.get(target).tickServer(helper.getLevel(), target);
                    helper.assertTrue(target instanceof Mob mob ? mob.isNoAi() : player.getForcedPose() == Pose.SWIMMING,
                            "Setup: age did not lay " + target + " low");

                    EntityStateRestore.restore(target, before, ProofItems.STAY);
                    EmbeddedChannel line = (EmbeddedChannel) player.connection.getConnection().channel();
                    line.flushOutbound();
                    line.releaseOutbound();
                    target.tickCount = 10;
                    LivingAgingState.get(target).tickServer(helper.getLevel(), target);
                    helper.assertTrue(target instanceof Mob mob ? !mob.isNoAi() : player.getForcedPose() == null,
                            target + " put back to the age of " + then + " still lies there");
                    helper.assertTrue(target.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0,
                            target + " put back to the age of " + then + " cannot walk");
                    // what lays a player down on their own client is the age it was last told
                    if (target == player) {
                        line.flushOutbound();
                        helper.assertTrue(line.outboundMessages().stream().anyMatch(packet ->
                                packet instanceof ClientboundCustomPayloadPacket custom
                                        && custom.payload() instanceof SyncAttachmentsPayload sync
                                        && sync.types().contains(GratefulDeadAddon.LIVING_AGING.get())),
                                "The client of " + target + " was not told the age of " + then);
                    }
                }
            }
            LivingAgingState.get(player).clearImmediately(player);
            player.setForcedPose(Pose.SWIMMING);
            LivingAgingState.get(player).tickServer(helper.getLevel(), player);
            helper.assertTrue(player.getForcedPose() == Pose.SWIMMING, "A pose that age did not force was taken");
            helper.succeed();
        }
        finally {
            wolf.discard();
            player.getServer().getPlayerList().remove(player);
        }
    }

    private static List<Double> body(LivingEntity target) {
        return Stream.of(Attributes.MOVEMENT_SPEED, Attributes.ATTACK_DAMAGE, Attributes.JUMP_STRENGTH,
                ModEntityAttributes.STAND_STRENGTH).map(target::getAttributeValue).toList();
    }

    private static int swingTicks(Player player) {
        player.swing(InteractionHand.MAIN_HAND);
        int ticks = -1;
        for (; player.swinging && ticks < 100; ticks++) {
            player.aiStep();
        }
        return ticks;
    }
}
