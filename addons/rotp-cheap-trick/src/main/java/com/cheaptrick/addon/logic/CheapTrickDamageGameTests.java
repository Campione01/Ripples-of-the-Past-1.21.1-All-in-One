package com.cheaptrick.addon.logic;

import static com.cheaptrick.addon.logic.CheapTrickGameTests.profile;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.logic.CheapTrickGameTests.Scene;
import com.cheaptrick.addon.util.CheapTrickDamage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CheapTrickAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CheapTrickDamageGameTests {
    private CheapTrickDamageGameTests() {}

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_shared_wound")
    public static void aBlowOnTheBodyTakesTheSameShareOfItsCarrier(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTStruck"), 0);
            carrier.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
            carrier.setHealth(40);
            armour(carrier);
            carrier.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 3));
            CheapTrickManager.assign(scene.server, carrier);
            scene.tick();
            Mob striker = striker(scene, 5);

            helper.assertTrue(striker.doHurtTarget(scene.body()), "The blow did not land on the body");
            scene.tick();
            near(helper, carrier.getHealth(), 30, "5 of 20 on the body were not a quarter of the carrier's 40");
            near(helper, scene.body().getHealth(), 15, "The body does not show its carrier's three quarters");
            helper.assertTrue(carrier.getLastHurtByMob() == striker, "The wound is not in the striker's name");

            Arrow arrow = new Arrow(scene.level, striker, new ItemStack(Items.ARROW), null);
            arrow.setPos(scene.body().getX(), scene.body().getY(0.5), scene.body().getZ() - 2);
            arrow.setNoGravity(true);
            arrow.shoot(0, 0, 1, 2, 0);
            scene.level.addFreshEntity(arrow);
            scene.body().invulnerableTime = 0;
            arrow.tick();
            float before = carrier.getHealth();
            scene.tick();
            helper.assertTrue(arrow.isRemoved() && carrier.getHealth() < before, "Somebody else's arrow did not hurt the carrier");
            arrow.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_one_blast")
    public static void aBlastThatMeetsBothCountsOnce(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTBlast"), 0);
            carrier.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
            carrier.setHealth(400);
            CheapTrickManager.assign(scene.server, carrier);
            scene.tick();
            List<DamageSource> felt = new ArrayList<>();
            float[] onBody = {0};
            Consumer<LivingDamageEvent.Post> witness = event -> {
                if (event.getEntity() == carrier) felt.add(event.getSource());
                if (event.getEntity() == scene.body()) onBody[0] += event.getNewDamage();
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, witness);
            try {
                scene.level.explode(striker(scene, 1), scene.origin.x, scene.origin.y + 1, scene.origin.z - 2, 2,
                        Level.ExplosionInteraction.NONE);
                scene.tick();
            }
            finally {
                NeoForge.EVENT_BUS.unregister(witness);
            }
            helper.assertTrue(onBody[0] > 0, "setup: the blast did not reach the body");
            helper.assertTrue(felt.size() == 1 && !felt.getFirst().is(CheapTrickDamage.SHARED_WOUND),
                    "One blast hurt the carrier " + felt.size() + " times: " + felt);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_beaten")
    public static void aTotemSavesBothAndADeathByBlowsOnItIsItsOwn(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTBeaten"), 0);
            CheapTrickManager.assign(scene.server, carrier);
            scene.tick();
            CheapTrickEntity body = scene.body();
            Mob striker = striker(scene, 50);
            carrier.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));

            striker.doHurtTarget(body);
            scene.tick();
            helper.assertTrue(carrier.isAlive() && carrier.getOffhandItem().isEmpty() && scene.data.isCarrier(carrier.getUUID())
                            && scene.body() == body && body.isAlive(),
                    "The totem did not save the carrier and what is on their back");

            body.invulnerableTime = 0;
            striker.doHurtTarget(body);
            scene.tick();
            helper.assertTrue(!carrier.isAlive() && !scene.data.exists() && body.isRemoved(),
                    "Blows on the body killed the carrier, and Cheap Trick lives on");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_harmless")
    public static void whatNobodyDoesHurtsItNotAndNeitherDoesItsOwnCarrier(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTHarmless"), 0);
            CheapTrickManager.assign(scene.server, carrier);
            scene.tick();
            CheapTrickEntity body = scene.body();
            var sources = scene.level.damageSources();
            for (DamageSource source : List.of(sources.lava(), sources.onFire(), sources.drown(), sources.fellOutOfWorld(),
                    sources.cactus(), sources.inWall(), sources.magic(), sources.playerAttack(carrier))) {
                helper.assertTrue(!body.hurt(source, 10), "The body was hurt by " + source.getMsgId());
            }
            carrier.setGameMode(GameType.CREATIVE);
            helper.assertTrue(!striker(scene, 5).doHurtTarget(body), "The body of a creative carrier was hurt");
            carrier.setGameMode(GameType.SURVIVAL);
            scene.tick();
            helper.assertTrue(carrier.getHealth() == carrier.getMaxHealth(), "The carrier was hurt all the same");

            scene.run(carrier, "kill @e[type=cheaptrickaddon:cheap_trick]");
            scene.tick();
            helper.assertTrue(!scene.data.exists() && body.isRemoved() && carrier.getHealth() == carrier.getMaxHealth(),
                    "/kill on the body did not take Cheap Trick away, or hurt its carrier");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_loose_blows")
    public static void looseItIsHurtAndKilledByItself(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer former = scene.player(profile("CTFormer"), 8);
            CheapTrickManager.assign(scene.server, former);
            scene.loose(scene.origin.add(0, 1, 0), 20, former);
            scene.tick();
            CheapTrickEntity body = scene.body();
            Mob striker = striker(scene, 12);
            striker.doHurtTarget(body);
            scene.tick();
            helper.assertTrue(body.getHealth() == 8 && scene.data.loose().health() == 8 && former.getHealth() == former.getMaxHealth(),
                    "The loose body did not keep its own wound: " + body.getHealth() + ", " + scene.data.loose());
            body.invulnerableTime = 0;
            striker.doHurtTarget(body);
            scene.tick();
            helper.assertTrue(!scene.data.exists() && body.isRemoved() && scene.level.getEntitiesOfClass(
                            net.minecraft.world.entity.item.ItemEntity.class, body.getBoundingBox().inflate(4)).isEmpty(),
                    "The loose body was not struck dead, or left something behind");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_curse")
    public static void aSeenBackCostsMoreThanAWholeLifeAndSpareWhoCanBeSpared(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer armoured = scene.player(profile("CTArmoured"), 0);
            ServerPlayer observer = scene.player(profile("CTObserver"), -4);
            armour(armoured);
            armoured.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 3));
            armoured.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 0));
            armoured.setAbsorptionAmount(3);
            seen(scene, armoured, observer);
            helper.assertTrue(!armoured.isAlive() && scene.data.isCarrier(observer.getUUID()),
                    "Armour, Resistance and 3 of absorption held 120 % off: " + armoured.getHealth());
        }
        // It passes on once a tick at most, so everybody has a record of their own.
        try (Scene scene = new Scene(helper)) {
            ServerPlayer observer = scene.player(profile("CTObserver2"), -4);
            ServerPlayer saved = scene.player(profile("CTSaved"), 0);
            saved.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            seen(scene, saved, observer);
            helper.assertTrue(saved.isAlive() && saved.getOffhandItem().isEmpty() && scene.data.isCarrier(observer.getUUID()),
                    "A totem did not save the one whose back was seen");
        }
        try (Scene scene = new Scene(helper)) {
            ServerPlayer observer = scene.player(profile("CTObserver3"), -4);
            ServerPlayer creative = scene.player(profile("CTCreative"), 0);
            creative.setGameMode(GameType.CREATIVE);
            seen(scene, creative, observer);
            helper.assertTrue(creative.getHealth() == creative.getMaxHealth() && scene.data.isCarrier(observer.getUUID()),
                    "Creative did not keep the one whose back was seen from harm");
        }
        helper.succeed();
    }

    /** The carrier's back is seen by the observer, who stands behind them, and Cheap Trick flies over. */
    static void seen(Scene scene, LivingEntity carrier, ServerPlayer observer) {
        CheapTrickManager.assign(scene.server, carrier);
        scene.tick();
        CheapTrickManager.protect(scene.server, carrier, 0);
        observer.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
        ServerEvents.checkGaze(scene.server, carrier);
        scene.fly(40);
    }

    static Mob striker(Scene scene, double damage) {
        Mob striker = scene.mob(EntityType.ZOMBIE, 3);
        striker.setNoAi(true);
        striker.setPos(scene.origin.add(0, 0, -2));
        striker.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(damage);
        return striker;
    }

    private static void armour(ServerPlayer player) {
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
    }

    private static void near(GameTestHelper helper, float value, float wanted, String otherwise) {
        helper.assertTrue(Math.abs(value - wanted) < 0.01F, otherwise + ": " + value);
    }
}
