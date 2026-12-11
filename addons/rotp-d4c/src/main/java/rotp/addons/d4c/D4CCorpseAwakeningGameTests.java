package rotp.addons.d4c;

import java.util.Set;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.mechanics.standdisc.StandWrittenOnDisc;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Stands awakened by the Saint's Corpse (R773, owner 2026-11-25), only for Standless players: the absorbed heart at half
 * health gives D4C; the eyeballs seal the Stand of a Stand user dying near their carrier, or of their dying carrier, and
 * give it to a Standless player who absorbs them. The left arm with Spin is tested where Spin and Tusk load (Spin's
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
            replica.getInventory().add(D4CCorpseEvents.replicaOf(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get())));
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

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_awaken_seal_creature")
    public static void theEyesSealTheStandOfACreatureDyingNearby(GameTestHelper helper) {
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
            helper.assertTrue(left.has(D4CSaintCorpse.SEALED_STAND.get()) != right.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "D4C_EYES_ONE_SEAL_PER_DEATH");
            ItemStack firstEye = left.has(D4CSaintCorpse.SEALED_STAND.get()) ? left : right;
            ItemStack secondEye = firstEye == left ? right : left;
            StandWrittenOnDisc sealed = firstEye.get(D4CSaintCorpse.SEALED_STAND.get());
            helper.assertTrue(sealed != null && D4CAddon.D4C.getId().equals(sealed.getInstance().getStandId()),
                    "the near creature's Stand was not sealed in an eye: " + sealed);
            Zombie second = standZombie(helper, carrier, 3.0D, STAR_PLATINUM);
            second.kill();
            StandWrittenOnDisc secondSeal = secondEye.get(D4CSaintCorpse.SEALED_STAND.get());
            helper.assertTrue(sealed.equals(firstEye.get(D4CSaintCorpse.SEALED_STAND.get())) && secondSeal != null
                            && STAR_PLATINUM.equals(secondSeal.getInstance().getStandId()),
                    "D4C_EYES_SECOND_DEATH_SEALS_OTHER_SIDE");
            // A Standless player can recover the Stand held by the first eye.
            ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "d4c-seal-owner", new Vec3(3.5D, 2.0D, 1.5D));
            ServerPlayer taker = D4CCorpseTestPlayers.silent(helper, "d4c-seal-taker", new Vec3(5.5D, 2.0D, 1.5D));
            try {
                give(owner, D4CAddon.D4C.getId());
                ItemStack sealedEye = firstEye.copy();
                ItemStack refused = D4CCorpseEvents.absorb(owner, sealedEye);
                helper.assertTrue(refused.getCount() == 1 && D4CSaintCorpse.absorbed(owner).isEmpty(),
                        "a Stand user absorbed sealed eyes");
                ItemStack taken = D4CCorpseEvents.absorb(taker, sealedEye);
                helper.assertTrue(taken.isEmpty() && D4CAddon.D4C.getId().equals(stand(taker))
                                && D4CSaintCorpse.absorbed(taker).contains(
                                        D4CSaintCorpse.id(firstEye.getItem())),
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

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_awaken_seal_player")
    public static void aDyingCarrierLosesHisStandIntoTheEyes(GameTestHelper helper) {
        ServerPlayer carrier = D4CCorpseTestPlayers.silent(helper, "d4c-seal-dying", new Vec3(1.5D, 2.0D, 1.5D));
        give(carrier, D4CAddon.D4C.getId());
        var right = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
        carrier.getInventory().setItem(0, new ItemStack(right));
        carrier.hurt(carrier.damageSources().genericKill(), 1000.0F);
        helper.assertTrue(!carrier.isAlive(), "Setup: the carrier did not die");
        helper.assertTrue(stand(carrier) == null, "the dying carrier kept his Stand: " + stand(carrier));
        ItemStack eyes = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                        carrier.getBoundingBox().inflate(4.0D), item -> item.getItem().is(right))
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
