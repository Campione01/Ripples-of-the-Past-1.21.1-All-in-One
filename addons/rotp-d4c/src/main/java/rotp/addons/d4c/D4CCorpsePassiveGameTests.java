package rotp.addons.d4c;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * The parts' own effects (R773 corpse A1, A6): the heart's Regeneration III heals, adds to a weaker Regeneration and to
 * the spine's rescue, leaves what waited under it when the heart goes, and the held effects are no packet stream.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpsePassiveGameTests {
    private D4CCorpsePassiveGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_eye_sight")
    public static void theEyesGrantDifferentSightInInventoryAndCurios(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-eye-sight", new Vec3(1.5D, 2.0D, 1.5D));
            ItemStack left = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            ItemStack right = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            helper.assertTrue(registry.allocateForIssue(left, false, player) && registry.allocateForIssue(right, false, player),
                    "D4C_EYES_SIGHT_ISSUE_CONTROL");
            player.getInventory().setItem(0, left);
            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(player.hasEffect(MobEffects.NIGHT_VISION) && !D4CSaintCorpseXrayService.canUse(player),
                    "D4C_EYES_LEFT_NIGHT_VISION_ONLY");
            player.getInventory().setItem(0, ItemStack.EMPTY);
            var curios = CuriosApi.getCuriosInventory(player).orElseThrow();
            curios.setEquippedCurio(D4CCuriosAdapter.SAINT_CORPSE_SLOT, 0, right);
            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(!player.hasEffect(MobEffects.NIGHT_VISION) && D4CSaintCorpseXrayService.canUse(player),
                    "D4C_EYES_RIGHT_XRAY_ONLY_IN_CURIOS");
            helper.assertTrue(D4CCorpseEvents.absorb(player, left).isEmpty(), "D4C_EYES_LEFT_ABSORB_CONTROL");
            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(player.hasEffect(MobEffects.NIGHT_VISION) && D4CSaintCorpseXrayService.canUse(player),
                    "D4C_EYES_ABSORBED_LEFT_AND_WORN_RIGHT_GRANT_BOTH");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_heart_heals")
    public static void theHeartHealsItsHolder(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-heart-heals", new Vec3(1.5D, 2.0D, 1.5D));
        D4CCorpseTestPlayers.hungry(player);
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.setHealth(10.0F);
        D4CCorpseTestPlayers.ticks(player, 100);
        float health = player.getHealth();
        player.discard();
        helper.assertTrue(health >= 14.0F, "the heart healed 10 to " + health + " in 100 ticks");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_heart_with_potion")
    public static void theHeartAddsToARegenerationPotion(GameTestHelper helper) {
        ServerPlayer alone = D4CCorpseTestPlayers.silent(helper, "d4c-potion-alone", new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer both = D4CCorpseTestPlayers.silent(helper, "d4c-potion-heart", new Vec3(3.5D, 2.0D, 1.5D));
        both.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        for (ServerPlayer player : new ServerPlayer[] {alone, both}) {
            D4CCorpseTestPlayers.hungry(player);
            player.setHealth(6.0F);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 400, 1));
        }
        D4CCorpseTestPlayers.ticks(alone, 100);
        D4CCorpseTestPlayers.ticks(both, 100);
        float potion = alone.getHealth();
        float heart = both.getHealth();
        alone.discard();
        both.discard();
        helper.assertTrue(potion >= 9.0F, "Setup: Regeneration II alone healed 6 to " + potion);
        helper.assertTrue(heart >= potion + 2.0F,
                "the heart with Regeneration II healed 6 to " + heart + ", the potion alone to " + potion);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_heart_after_spine")
    public static void theHeartHealsAfterTheSpineRescue(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-heart-spine", new Vec3(1.5D, 2.0D, 1.5D));
        D4CCorpseTestPlayers.hungry(player);
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_SPINE.get()));
        player.doTick();
        player.hurt(player.damageSources().genericKill(), 1000.0F);
        helper.assertTrue(player.isAlive() && player.getHealth() <= 1.0F,
                "Setup: the spine did not rescue: alive " + player.isAlive() + ", health " + player.getHealth());
        D4CCorpseTestPlayers.ticks(player, 100);
        float health = player.getHealth();
        player.discard();
        helper.assertTrue(health >= 7.0F, "after the spine's rescue the heart healed 1 to " + health + " in 100 ticks");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_heart_leaves_potion")
    public static void losingTheHeartLeavesThePotionBeneath(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-heart-leaves", new Vec3(1.5D, 2.0D, 1.5D));
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 2_000, 0));
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.doTick();
        MobEffectInstance held = player.getEffect(MobEffects.REGENERATION);
        helper.assertTrue(held != null && held.getAmplifier() == 2,
                "Setup: the heart's Regeneration III is not on top: " + held);
        player.getInventory().clearContent();
        helper.runAfterDelay(1, () -> {
            player.doTick();
            MobEffectInstance left = player.getEffect(MobEffects.REGENERATION);
            player.discard();
            helper.assertTrue(left != null && left.getAmplifier() == 0 && left.getDuration() > 1_000,
                    "losing the heart did not leave the potion's Regeneration I: " + left);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_legs_fall")
    public static void theLegsTakeNoFallDamage(GameTestHelper helper) {
        ServerPlayer legs = D4CCorpseTestPlayers.silent(helper, "d4c-legs-fall", new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer none = D4CCorpseTestPlayers.silent(helper, "d4c-no-legs-fall", new Vec3(3.5D, 2.0D, 1.5D));
        legs.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_LEGS.get()));
        legs.causeFallDamage(12.0F, 1.0F, legs.damageSources().fall());
        none.causeFallDamage(12.0F, 1.0F, none.damageSources().fall());
        float withLegs = legs.getHealth();
        float without = none.getHealth();
        legs.discard();
        none.discard();
        helper.assertTrue(without < 20.0F, "Setup: a 12-block fall did not hurt: " + without);
        helper.assertTrue(withLegs == 20.0F, "the legs' holder took fall damage: " + withLegs);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_effect_packets")
    public static void heldPartEffectsAreNoPacketStream(GameTestHelper helper) {
        try (D4CRecordingServerPlayer recording = new D4CRecordingServerPlayer(
                helper, "d4c-corpse-packets", helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)))) {
            ServerPlayer player = recording.player;
            player.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
            player.doTick();
            helper.assertTrue(player.hasEffect(MobEffects.REGENERATION) && player.hasEffect(MobEffects.DAMAGE_RESISTANCE),
                    "Setup: the complete corpse gave no effects: " + player.getActiveEffects());
            recording.clear();
            D4CCorpseTestPlayers.ticks(player, 200);
            int updates = recording.count(ClientboundUpdateMobEffectPacket.class);
            helper.assertTrue(updates <= 4, "the held corpse effects sent " + updates + " effect packets in 200 ticks");
        }
        helper.succeed();
    }
}
