package rotp.addons.d4c;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** The heart changes Stand cooldowns without changing healing. The legs soften falls and the marker stays quiet. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpsePassiveGameTests {
    private D4CCorpsePassiveGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_eye_sight")
    public static void theEyesDoNotGrantNightVisionInInventoryOffhandOrAbsorbed(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-eye-sight", new Vec3(1.5D, 2.0D, 1.5D));
            ItemStack left = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            ItemStack right = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            helper.assertTrue(registry.allocateForIssue(left, false, player) && registry.allocateForIssue(right, false, player),
                    "D4C_EYES_SIGHT_ISSUE_CONTROL");
            player.getInventory().setItem(0, left);
            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(!seesInTheDark(player), "D4C_EYES_CARRIED_LEFT_NO_NIGHT_VISION");
            player.getInventory().setItem(0, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.OFF_HAND, right);
            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(D4CCorpseEyes.hasRightEyeGuidance(player) && !seesInTheDark(player),
                    "D4C_EYES_OFFHAND_RIGHT_NO_NIGHT_VISION");
            player.setItemInHand(InteractionHand.MAIN_HAND, left);
            helper.assertTrue(D4CCorpseEvents.absorb(player, player.getMainHandItem()).isEmpty()
                            && D4CSaintCorpse.hasAbsorbed(player, D4CAddon.SAINT_CORPSE_LEFT_EYE.get()),
                    "D4C_EYES_LEFT_ABSORB_CONTROL");
            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(!seesInTheDark(player), "D4C_EYES_ABSORBED_LEFT_NO_NIGHT_VISION");
        });
        helper.succeed();
    }

    /** By a potion effect or by nature (the owner, 2026-12-31: what a Stand gives its user is no potion effect any more). */
    static boolean seesInTheDark(ServerPlayer player) {
        return player.hasEffect(MobEffects.NIGHT_VISION) || NativeGifts.seesInTheDark(player);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_love_train_gifts")
    public static void loveTrainGivesItsUserNatureAndTakesOverAnOldSave(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-lt-gifts", new Vec3(1.5D, 2.0D, 1.5D));
        try {
            double walking = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
            // a save up to R777, in which the train runs: its effects over a potion of the player's own
            player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 6000, 0));
            player.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 100, 0, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, true, false, false));
            player.getPersistentData().putBoolean("rotp_d4c.phase2b.eyes_night_vision", true);
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 0, true, false, false));
            D4CCorpseCustodyFixGameTests.writeOldPartEffect(player, MobEffects.MOVEMENT_SPEED, 0);
            D4CCorpseCustodyFixGameTests.writeOldPartEffect(player, MobEffects.FIRE_RESISTANCE, 0);

            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(player.hasEffect(D4CAddon.LOVE_TRAIN), "fixture: the train does not run");
            helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - walking * 1.2D) < 1.0E-6D
                            && NativeGifts.level(player, NativeGift.FIRE_PROOF) == 1 && NativeGifts.seesInTheDark(player),
                    "Love Train gives speed " + player.getAttributeValue(Attributes.MOVEMENT_SPEED) + " of " + walking
                            + ", fire proof " + NativeGifts.level(player, NativeGift.FIRE_PROOF) + ", sight "
                            + NativeGifts.seesInTheDark(player));
            helper.assertTrue(!player.hasEffect(MobEffects.MOVEMENT_SPEED) && !player.hasEffect(MobEffects.NIGHT_VISION)
                            && player.hasEffect(MobEffects.FIRE_RESISTANCE) && player.hasEffect(D4CAddon.SAINTS_CORPSE)
                            && player.getActiveEffects().size() == 3,
                    "Only the train, the corpse's sign and the player's own potion were to stay: " + player.getActiveEffects());

            player.removeEffect(D4CAddon.LOVE_TRAIN);
            for (int tick = 0; tick < 2; tick++) {
                NativeGifts.tick(player);
                D4CCorpseService.tickPlayer(player);
            }
            helper.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == walking
                            && NativeGifts.level(player, NativeGift.FIRE_PROOF) == 0 && !seesInTheDark(player)
                            && !player.hasEffect(D4CAddon.SAINTS_CORPSE),
                    "Something of Love Train is left without it: " + player.getActiveEffects());
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_heart_cooldown")
    public static void theHeartShortensCooldownsWithoutHealing(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-heart-cd", new Vec3(1.5D, 2.0D, 1.5D));
        StandPower power = attachStand(player);
        int before = power.getAbilityCooldownShare(100);
        D4CCorpseTestPlayers.hungry(player);
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.setHealth(10.0F);
        D4CCorpseTestPlayers.ticks(player, 100);
        float health = player.getHealth();
        boolean regenerating = player.hasEffect(MobEffects.REGENERATION);
        int held = power.getAbilityCooldownShare(100);
        player.discard();
        helper.assertTrue(before == 100 && held == 85, "The heart changed the cooldown from " + before + " to " + held);
        helper.assertTrue(health == 10.0F && !regenerating, "The heart healed 10 to " + health + " in 100 ticks");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_heart_with_potion")
    public static void theHeartLeavesARegenerationPotionUnchanged(GameTestHelper helper) {
        ServerPlayer alone = D4CCorpseTestPlayers.silent(helper, "d4c-potion-alone", new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer both = D4CCorpseTestPlayers.silent(helper, "d4c-potion-heart", new Vec3(3.5D, 2.0D, 1.5D));
        StandPower alonePower = attachStand(alone);
        StandPower bothPower = attachStand(both);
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
        int aloneCooldown = alonePower.getAbilityCooldownShare(100);
        int bothCooldown = bothPower.getAbilityCooldownShare(100);
        alone.discard();
        both.discard();
        helper.assertTrue(potion >= 9.0F, "Setup: Regeneration II alone healed 6 to " + potion);
        helper.assertTrue(aloneCooldown == 100 && bothCooldown == 85, "Only the heart should shorten the cooldown");
        helper.assertTrue(heart == potion,
                "the heart with Regeneration II healed 6 to " + heart + ", the potion alone to " + potion);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_heart_after_spine")
    public static void theHeartLeavesTheSpineRescueIntact(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-heart-spine", new Vec3(1.5D, 2.0D, 1.5D));
        StandPower power = attachStand(player);
        D4CCorpseTestPlayers.hungry(player);
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_SPINE.get()));
        player.doTick();
        player.hurt(player.damageSources().genericKill(), 1000.0F);
        helper.assertTrue(player.isAlive() && player.getHealth() <= 1.0F,
                "Setup: the spine did not rescue: alive " + player.isAlive() + ", health " + player.getHealth());
        D4CCorpseTestPlayers.ticks(player, 100);
        float health = player.getHealth();
        MobEffectInstance rescue = player.getEffect(MobEffects.REGENERATION);
        int cooldown = power.getAbilityCooldownShare(100);
        player.discard();
        helper.assertTrue(cooldown == 85, "The heart stopped shortening cooldowns after rescue");
        helper.assertTrue(health == 5.0F && rescue != null && rescue.getAmplifier() == 1 && rescue.getDuration() == 800,
                "Expected only the spine's Regeneration II after 100 ticks: " + health + ", " + rescue);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_heart_leaves_potion")
    public static void losingTheHeartRestoresCooldownsAndLeavesThePotion(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-heart-leaves", new Vec3(1.5D, 2.0D, 1.5D));
        StandPower power = attachStand(player);
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 2_000, 0));
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.doTick();
        MobEffectInstance held = player.getEffect(MobEffects.REGENERATION);
        helper.assertTrue(power.getAbilityCooldownShare(100) == 85 && held != null
                        && held.getAmplifier() == 0 && held.getDuration() == 1_999,
                "The heart should shorten cooldowns and leave Regeneration I alone: " + held);
        player.getInventory().clearContent();
        helper.runAfterDelay(1, () -> {
            player.doTick();
            MobEffectInstance left = player.getEffect(MobEffects.REGENERATION);
            int cooldown = power.getAbilityCooldownShare(100);
            player.discard();
            helper.assertTrue(cooldown == 100, "The heart's cooldown reduction stayed after removal");
            helper.assertTrue(left != null && left.getAmplifier() == 0 && left.getDuration() == 1_998,
                    "losing the heart did not leave the potion's Regeneration I: " + left);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_legs_fall")
    public static void onlyTheRightLegSoftensALongFall(GameTestHelper helper) {
        ServerPlayer right = D4CCorpseTestPlayers.silent(helper, "d4c-right-leg", new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer left = D4CCorpseTestPlayers.silent(helper, "d4c-left-leg", new Vec3(3.5D, 2.0D, 1.5D));
        right.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_LEG.get()));
        left.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_LEG.get()));
        right.doTick();
        left.doTick();
        double safe = right.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
        double multiplier = right.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER);
        right.causeFallDamage(12.0F, 1.0F, right.damageSources().fall());
        left.causeFallDamage(12.0F, 1.0F, left.damageSources().fall());
        float softened = right.getHealth();
        float ordinary = left.getHealth();
        right.discard();
        left.discard();
        helper.assertTrue(ordinary == 11.0F, "Expected 9 damage from an ordinary 12-block fall: " + ordinary);
        helper.assertTrue(safe == 7.0D && multiplier == 0.5D && softened == 17.0F,
                "The right leg should leave 3 damage from a 12-block fall: " + safe + ", " + multiplier + ", " + softened);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_effect_packets")
    public static void heldPartEffectsAreNoPacketStream(GameTestHelper helper) {
        try (D4CRecordingServerPlayer recording = new D4CRecordingServerPlayer(
                helper, "d4c-corpse-packets", helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)))) {
            ServerPlayer player = recording.player;
            attachStand(player);
            D4CCorpseTestPlayers.giveWhole(player, 0);
            player.doTick();
            helper.assertTrue(player.hasEffect(D4CAddon.SAINTS_CORPSE) && player.getActiveEffects().size() == 1,
                    "Expected only the whole corpse's marker: " + player.getActiveEffects());
            recording.clear();
            D4CCorpseTestPlayers.ticks(player, 200);
            int updates = recording.count(ClientboundUpdateMobEffectPacket.class);
            helper.assertTrue(player.hasEffect(D4CAddon.SAINTS_CORPSE) && player.getActiveEffects().size() == 1,
                    "Expected only the marker after 200 ticks: " + player.getActiveEffects());
            helper.assertTrue(updates <= 4, "the held corpse effects sent " + updates + " effect packets in 200 ticks");
        }
        helper.succeed();
    }

    private static StandPower attachStand(ServerPlayer player) {
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(ModStands.STAR_PLATINUM.get());
        return power;
    }
}
