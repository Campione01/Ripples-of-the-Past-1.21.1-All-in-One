package rotp.addons.d4c;

import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;

import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.network.ReleasedStandPayload;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.gametest.GameTestStandUsers;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.mechanics.standdisc.StandWrittenOnDisc;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Stands awakened by the Saint's Corpse (R773, owner 2026-11-25), only for Standless players: the absorbed heart at half
 * health gives D4C; the left eye seals the Stand of a Stand user dying near its carrier, or of its dying carrier, and
 * gives it to a Standless player who absorbs it. The left arm with Spin is tested where Spin and Tusk load (Spin's
 * compat suite).
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseAwakeningGameTests {
    private static final ResourceLocation STAR_PLATINUM =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");

    private D4CCorpseAwakeningGameTests() {}

    private static ResourceLocation stand(ServerPlayer player) {
        StandPower power = PowerClass.STAND.get(player);
        return power == null ? null : power.getStandInstance().map(StandInstance::getStandId).orElse(null);
    }

    private static void give(ServerPlayer player, ResourceLocation standId) {
        PowerClass.STAND.attachPower(player);
        StandPowerTransitions.insert(PowerClass.STAND.get(player), StandInstance.fromExistingStandId(standId));
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_awaken_heart")
    public static void theAbsorbedHeartAwakensD4CAtHalfHealthOnly(GameTestHelper helper) {
        ServerPlayer absorbed = D4CCorpseTestPlayers.silent(helper, "d4c-awaken-heart", new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer carried = D4CCorpseTestPlayers.silent(helper, "d4c-awaken-carry", new Vec3(3.5D, 2.0D, 1.5D));
        ServerPlayer owned = D4CCorpseTestPlayers.silent(helper, "d4c-awaken-owned", new Vec3(5.5D, 2.0D, 1.5D));
        ServerPlayer replica = D4CCorpseTestPlayers.silent(helper, "d4c-awaken-replica", new Vec3(7.5D, 2.0D, 1.5D));
        // no random first-receipt Stand in the way
        double receipt = D4CConfig.partAwakenChance();
        D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
        try {
            D4CCorpseEvents.absorb(absorbed, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            helper.assertTrue(stand(absorbed) == null, "the heart awakened D4C at full health");
            absorbed.hurt(absorbed.damageSources().generic(), 4.0F);
            helper.assertTrue(stand(absorbed) == null, "the heart awakened D4C above half health");
            carried.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            for (var part : D4CSaintCorpse.parts()) replica.getInventory().add(D4CCorpseEvents.replicaOf(new ItemStack(part)));
            give(owned, STAR_PLATINUM);
            D4CSaintCorpse.setAbsorbed(owned, Set.of(D4CSaintCorpse.id(D4CAddon.SAINT_CORPSE_HEART.get())));
            helper.assertTrue(STAR_PLATINUM.equals(stand(owned)), "Setup: no Star Platinum for the Stand user");
            for (ServerPlayer player : new ServerPlayer[] {absorbed, carried, owned, replica}) {
                player.hurt(player.damageSources().generic(), 11.0F);
                helper.assertTrue(player.getHealth() <= 10.0F, "Setup: " + player.getName().getString()
                        + " is not at half health");
            }
            helper.assertTrue(D4CAddon.D4C.getId().equals(stand(absorbed)),
                    "the absorbed heart did not awaken D4C at half health: " + stand(absorbed));
            helper.assertTrue(stand(carried) == null, "a carried heart awakened " + stand(carried));
            helper.assertTrue(stand(replica) == null, "a replica awakened " + stand(replica));
            helper.assertTrue(STAR_PLATINUM.equals(stand(owned)), "a Stand user's Stand changed to " + stand(owned));
            // already under half: the absorption itself awakens
            ServerPlayer late = D4CCorpseTestPlayers.silent(helper, "d4c-awaken-late", new Vec3(9.5D, 2.0D, 1.5D));
            late.setHealth(6.0F);
            D4CCorpseEvents.absorb(late, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            helper.assertTrue(D4CAddon.D4C.getId().equals(stand(late)),
                    "absorbing the heart under half health did not awaken D4C: " + stand(late));
            late.discard();
        }
        finally {
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(receipt);
            absorbed.discard();
            carried.discard();
            owned.discard();
            replica.discard();
        }
        helper.succeed();
    }

    /** The heart asks again with every look and every hit, so a D4C that has a user is passed over without a word. */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_awaken_taken")
    public static void theHeartWaitsInSilenceWhileSomebodyElseHasD4C(GameTestHelper helper) {
        double receipt = D4CConfig.partAwakenChance();
        var stands = PlayerStandRegistry.get(helper.getLevel().getServer());
        CompoundTag saved = stands.save(new CompoundTag(), helper.getLevel().registryAccess());
        try (var counted = GameTestStandUsers.playersCounted();
                var user = new D4CRecordingServerPlayer(helper, "d4c-heart-user", helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)));
                var holder = new D4CRecordingServerPlayer(helper, "d4c-heart-waits", helper.absoluteVec(new Vec3(4.5D, 2.0D, 1.5D)))) {
            stands.readFrom(new CompoundTag());
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
            give(user.player, D4CAddon.D4C.getId());
            D4CCorpseTestPlayers.unprotect(holder.player);
            D4CCorpseEvents.absorb(holder.player, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            holder.player.setHealth(8.0F);
            holder.clear();
            for (int look = 0; look < 3; look++) D4CCorpseEvents.scan(holder.player);
            holder.player.hurt(holder.player.damageSources().generic(), 1.0F);
            helper.assertTrue(holder.player.getHealth() < 8.0F, "Setup: the hit did not land");
            helper.assertTrue(stand(holder.player) == null, "Two players have D4C");
            helper.assertTrue(holder.actionBarMessages().isEmpty(),
                    "The heart told its holder again and again: " + holder.actionBarMessages());

            PowerClass.STAND.get(user.player).setStand(null);
            D4CCorpseEvents.scan(holder.player);
            helper.assertTrue(D4CAddon.D4C.getId().equals(stand(holder.player)),
                    "With D4C free again the heart did not awaken it: " + stand(holder.player));
        }
        finally {
            stands.readFrom(saved);
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(receipt);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_awaken_seal_creature")
    public static void theLeftEyeSealsTheStandOfACreatureDyingNearby(GameTestHelper helper) {
        ServerPlayer carrier = D4CCorpseTestPlayers.silent(helper, "d4c-seal-carrier", new Vec3(1.5D, 2.0D, 1.5D));
        try {
            ItemStack left = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            ItemStack right = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            carrier.getInventory().setItem(0, left);
            carrier.getInventory().setItem(1, right);
            Zombie far = standZombie(helper, carrier, D4CConfig.sealRadius() + 4.0D);
            far.kill();
            helper.assertTrue(!left.has(D4CSaintCorpse.SEALED_STAND.get()) && !right.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "a creature dying beyond the reach was sealed");
            Zombie near = standZombie(helper, carrier, 3.0D);
            near.kill();
            helper.assertTrue(left.has(D4CSaintCorpse.SEALED_STAND.get()) && !right.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "Only the left eye must seal the Stand");
            StandWrittenOnDisc sealed = left.get(D4CSaintCorpse.SEALED_STAND.get());
            helper.assertTrue(sealed != null && D4CAddon.D4C.getId().equals(sealed.getInstance().getStandId()),
                    "the near creature's Stand was not sealed in an eye: " + sealed);
            Zombie second = standZombie(helper, carrier, 3.0D, ModStands.CRAZY_DIAMOND.getId());
            second.kill();
            helper.assertTrue(sealed.equals(left.get(D4CSaintCorpse.SEALED_STAND.get()))
                            && !right.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "The right eye must remain empty when the left eye already holds a Stand");
            // A Standless player can recover the Stand held by the first eye.
            ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "d4c-seal-owner", new Vec3(3.5D, 2.0D, 1.5D));
            ServerPlayer taker = D4CCorpseTestPlayers.silent(helper, "d4c-seal-taker", new Vec3(5.5D, 2.0D, 1.5D));
            try {
                give(owner, STAR_PLATINUM);
                helper.assertTrue(D4CCorpseEvents.absorb(owner, left.copy()).isEmpty()
                                && STAR_PLATINUM.equals(stand(owner)) && D4CSaintCorpse.hasAbsorbed(owner, left.getItem()),
                        "a Stand user must absorb the eye and keep the original Stand");
                ItemStack taken = D4CCorpseEvents.absorb(taker, left.copy());
                helper.assertTrue(taken.isEmpty() && D4CAddon.D4C.getId().equals(stand(taker))
                                && D4CSaintCorpse.absorbed(taker).contains(
                                        D4CSaintCorpse.id(left.getItem())),
                        "absorbing the sealed eyes did not give their Stand: " + stand(taker));
            }
            finally {
                owner.discard();
                taker.discard();
            }
        }
        finally {
            carrier.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_held_seal")
    public static void aStandUserAbsorbsTheLeftEyeAndKeepsTheirStand(GameTestHelper helper) {
        withSealedEye(helper, (holder, registry) -> {
            give(holder.player, STAR_PLATINUM);
            helper.assertTrue(STAR_PLATINUM.equals(stand(holder.player)), "Setup: the holder has no Star Platinum");
            absorbEye(helper, holder, registry, STAR_PLATINUM, 1);
        });
    }

    @GameTest(template = "empty", batch = "d4c_corpse_held_seal")
    public static void aStandlessHolderTakesTheSealedStand(GameTestHelper helper) {
        withSealedEye(helper, (holder, registry) -> absorbEye(helper, holder, registry, D4CAddon.D4C.getId(), 0));
    }

    private static void absorbEye(GameTestHelper helper, D4CRecordingServerPlayer holder, D4CCorpseRegistry registry,
            ResourceLocation expected, int messages) {
        ServerPlayer player = holder.player;
        var token = player.getMainHandItem().get(D4CSaintCorpse.TOKEN.get());
        holdToEnd(helper, holder, false, messages);
        var left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
        var body = registry.body(left, player.getUUID());
        helper.assertTrue(player.getMainHandItem().isEmpty() && D4CSaintCorpse.hasAbsorbed(player, left)
                        && body != null && body.state() == State.ABSORBED && token.equals(body.token())
                        && !body.sealed() && body.sealPayload == null && expected.equals(stand(player)),
                "The original eye must be absorbed unsealed with " + expected + " as the holder's Stand");
    }

    @GameTest(template = "empty", batch = "d4c_corpse_held_seal")
    public static void sneakingReleasesTheStandAndTheEyeJoinsTheWholeCorpse(GameTestHelper helper) {
        withSealedEye(helper, (holder, registry) -> {
            releaseEye(helper, holder, registry);
            ServerPlayer player = holder.player;
            int slot = 9;
            for (var part : D4CSaintCorpse.parts()) {
                if (player.getMainHandItem().is(part)) continue;
                helper.assertFalse(D4CSaintCorpse.hasWhole(player), "The corpse is whole without " + part);
                ItemStack stack = new ItemStack(part);
                helper.assertTrue(registry.allocateForIssue(stack, false, player), "Setup: no original of " + part);
                player.getInventory().setItem(slot++, stack);
            }
            helper.assertTrue(D4CSaintCorpse.hasWhole(player), "The released left eye did not join the whole corpse");
        });
    }

    @GameTest(template = "empty", batch = "d4c_corpse_held_seal")
    public static void anOldCopyCannotRestoreTheSealAndTheEyeCanSealAgain(GameTestHelper helper) {
        withSealedEye(helper, (holder, registry) -> {
            ItemStack stale = holder.player.getMainHandItem().copy();
            releaseEye(helper, holder, registry);
            var loaded = registry.roundTrip(helper.getLevel().registryAccess());
            helper.assertTrue(!loaded.activeStack(stale) && loaded.activeStack(holder.player.getMainHandItem()),
                    "The sealed copy must stay invalid after a registry save and load");
            var other = D4CCorpseTestPlayers.silent(helper, "d4c-stale-eye", new Vec3(3.5D, 2.0D, 1.5D));
            other.setItemInHand(InteractionHand.MAIN_HAND, stale);
            D4CCorpseEvents.scan(other);
            var eye = holder.player.getMainHandItem();
            var entry = registry.observedStack(holder.player, eye);
            helper.assertTrue(other.getMainHandItem().is(D4CAddon.SAINT_CORPSE_REPLICA.get()) && stand(other) == null
                            && entry != null && !entry.sealed() && entry.sealPayload == null
                            && !eye.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "An obsolete copy restored the discarded seal or displaced the original eye");
            sealNearby(helper, registry, holder.player, ModStands.CRAZY_DIAMOND.getId());
        });
    }

    private static void releaseEye(GameTestHelper helper, D4CRecordingServerPlayer holder, D4CCorpseRegistry registry) {
        ServerPlayer player = holder.player;
        var token = player.getMainHandItem().get(D4CSaintCorpse.TOKEN.get());
        holdToEnd(helper, holder, true, 1);
        ItemStack eye = player.getMainHandItem();
        var entry = registry.observedStack(player, eye);
        helper.assertTrue(eye.is(D4CAddon.SAINT_CORPSE_LEFT_EYE.get()) && eye.getCount() == 1
                        && !eye.has(D4CSaintCorpse.SEALED_STAND.get()) && stand(player) == null
                        && D4CSaintCorpse.absorbed(player).isEmpty() && entry != null && token.equals(entry.token())
                        && entry.state() == State.STACK && !entry.sealed() && entry.sealPayload == null,
                "Sneaking must leave the same clean left eye in the Standless holder's hand");
    }

    @GameTest(template = "empty", batch = "d4c_corpse_held_seal")
    public static void changingSneakInEitherDirectionBreaksTheHold(GameTestHelper helper) {
        withSealedEye(helper, (holder, registry) -> {
            ServerPlayer player = holder.player;
            ItemStack before = player.getMainHandItem().copy();
            int half = D4CConfig.absorbTicks() / 2;
            for (boolean sneak : new boolean[] {true, false}) {
                startHold(helper, player, sneak);
                D4CCorpseTestPlayers.ticks(player, half);
                helper.assertTrue(player.isUsingItem(), "The hold ended before the sneak change");
                player.setShiftKeyDown(!sneak);
                D4CCorpseTestPlayers.ticks(player, 1);
                helper.assertFalse(player.isUsingItem(), "Changing sneak did not interrupt the hold");
                D4CCorpseTestPlayers.ticks(player, D4CConfig.absorbTicks() - half);
                var entry = registry.observedStack(player, player.getMainHandItem());
                helper.assertTrue(ItemStack.matches(before, player.getMainHandItem()) && entry != null && entry.sealed()
                                && stand(player) == null && D4CSaintCorpse.absorbed(player).isEmpty()
                                && holder.actionBarMessages().isEmpty() && holder.payloads(ReleasedStandPayload.class).isEmpty(),
                        "The interrupted hold changed the seal, the holder or the action bar");
            }
        });
    }

    private static void startHold(GameTestHelper helper, ServerPlayer player, boolean sneak) {
        player.setShiftKeyDown(sneak);
        var result = player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(),
                InteractionHand.MAIN_HAND);
        helper.assertTrue(result.consumesAction() && player.isUsingItem()
                        && player.getUseItemRemainingTicks() == D4CConfig.absorbTicks(),
                "Using the sealed eye did not start the configured hold");
    }

    private static void holdToEnd(GameTestHelper helper, D4CRecordingServerPlayer holder, boolean sneak, int messages) {
        ServerPlayer player = holder.player;
        var seal = player.getMainHandItem().get(D4CSaintCorpse.SEALED_STAND.get());
        var before = stand(player);
        holder.clear();
        startHold(helper, player, sneak);
        D4CCorpseTestPlayers.ticks(player, D4CConfig.absorbTicks() - 1);
        helper.assertTrue(player.isUsingItem() && Objects.equals(before, stand(player))
                        && seal.equals(player.getMainHandItem().get(D4CSaintCorpse.SEALED_STAND.get()))
                        && D4CSaintCorpse.absorbed(player).isEmpty()
                        && holder.actionBarMessages().isEmpty() && holder.payloads(ReleasedStandPayload.class).isEmpty(),
                "The sealed eye took effect before the last tick");
        D4CCorpseTestPlayers.ticks(player, 1);
        player.setShiftKeyDown(false);
        var lines = holder.payloads(ReleasedStandPayload.class);
        helper.assertTrue(!player.isUsingItem() && holder.actionBarMessages().isEmpty() && lines.size() == messages
                        && (messages == 0 || lines.getFirst().stand().equals(StandInstance.NetworkData.wrap(seal.getInstance()))
                        && lines.getFirst().message(false).getContents() instanceof TranslatableContents line
                        && line.getKey().equals("message.rotp_d4c.corpse.sealed_gone") && line.getArgs().length == 1
                        && seal.getInstance().getStandName(false).equals(line.getArgs()[0])),
                "The hold did not finish with the expected named release message count: " + lines);
    }

    private static void withSealedEye(GameTestHelper helper,
            BiConsumer<D4CRecordingServerPlayer, D4CCorpseRegistry> test) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            double chance = D4CConfig.partAwakenChance();
            int ticks = D4CConfig.absorbTicks();
            var stands = PlayerStandRegistry.get(helper.getLevel().getServer());
            CompoundTag saved = stands.save(new CompoundTag(), helper.getLevel().registryAccess());
            try (var holder = new D4CRecordingServerPlayer(helper, "d4c-sealed-eye",
                    helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)))) {
                stands.readFrom(new CompoundTag());
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
                D4CConfig.CORPSE_ABSORB_TICKS.set(8);
                holder.player.setItemInHand(InteractionHand.MAIN_HAND,
                        new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get()));
                D4CCorpseEvents.scan(holder.player);
                sealNearby(helper, registry, holder.player, D4CAddon.D4C.getId());
                helper.assertTrue(stand(holder.player) == null, "Setup: the eye holder already has a Stand");
                holder.clear();
                test.accept(holder, registry);
            } finally {
                stands.readFrom(saved);
                D4CConfig.CORPSE_ABSORB_TICKS.set(ticks);
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
            }
        });
        helper.succeed();
    }

    private static void sealNearby(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player,
            ResourceLocation standId) {
        Zombie donor = standZombie(helper, player, 2.0D, standId);
        try {
            donor.kill();
            ItemStack eye = player.getMainHandItem();
            var sealed = eye.get(D4CSaintCorpse.SEALED_STAND.get());
            var entry = registry.observedStack(player, eye);
            helper.assertTrue(!donor.isAlive() && sealed != null && standId.equals(sealed.getInstance().getStandId())
                            && entry != null && entry.sealed() && entry.token() != null,
                    "The nearby death did not seal " + standId + " in the genuine left eye");
        } finally {
            donor.discard();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_awaken_seal_player")
    public static void aDyingCarrierLosesHisStandIntoTheLeftEye(GameTestHelper helper) {
        ServerPlayer carrier = D4CCorpseTestPlayers.silent(helper, "d4c-seal-dying", new Vec3(1.5D, 2.0D, 1.5D));
        give(carrier, D4CAddon.D4C.getId());
        var left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
        carrier.getInventory().setItem(0, new ItemStack(left));
        carrier.hurt(carrier.damageSources().genericKill(), 1000.0F);
        helper.assertTrue(!carrier.isAlive(), "Setup: the carrier did not die");
        helper.assertTrue(stand(carrier) == null, "the dying carrier kept his Stand: " + stand(carrier));
        ItemStack eyes = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                        carrier.getBoundingBox().inflate(4.0D), item -> item.getItem().is(left))
                .stream().map(ItemEntity::getItem).findFirst().orElse(carrier.getInventory().getItem(0));
        StandWrittenOnDisc sealed = eyes.get(D4CSaintCorpse.SEALED_STAND.get());
        carrier.discard();
        helper.assertTrue(sealed != null && D4CAddon.D4C.getId().equals(sealed.getInstance().getStandId()),
                "the dying carrier's Stand is not in the eyes: " + eyes);
        helper.succeed();
    }

    private static Zombie standZombie(GameTestHelper helper, ServerPlayer near, double distance) {
        return standZombie(helper, near, distance, D4CAddon.D4C.getId());
    }

    private static Zombie standZombie(GameTestHelper helper, ServerPlayer near, double distance,
            ResourceLocation standId) {
        Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(zombie != null, "Setup: no zombie");
        zombie.moveTo(near.getX() + distance, near.getY(), near.getZ(), 0.0F, 0.0F);
        zombie.setNoAi(true);
        helper.getLevel().addFreshEntity(zombie);
        // as an Arrow or a disc gives a mob its Stand
        PowerClass.STAND.attachPower(zombie);
        helper.assertTrue(StandDiscItem.giveStandFromDisc(zombie,
                        StandDiscItem.withStand(StandInstance.fromExistingStandId(standId))),
                "Setup: the zombie got no Stand");
        return zombie;
    }
}
