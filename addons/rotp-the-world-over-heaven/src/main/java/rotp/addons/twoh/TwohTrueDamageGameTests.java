package rotp.addons.twoh;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTrueDamageGameTests {
    private TwohTrueDamageGameTests() {}

    @GameTest(template = "empty", batch = "twohArmamentDragon")
    public static void armedStandKeepsDragonContact(GameTestHelper helper) {
        var owner = TwohArmamentGameTests.owner(helper);
        var power = StandPower.get(owner);
        var dragon = TwohArmamentGameTests.target(helper, EntityType.ENDER_DRAGON, owner.position().add(0, 6, 0));
        var witness = new SourceWitness(dragon);
        NeoForge.EVENT_BUS.register(witness);
        try {
            helper.assertTrue(TwohArmament.activate(owner) && TheWorldOverHeavenAddon.TWOH.get().summon(owner, power),
                    "Could not summon armed TWOH");
            var stand = power.getSummonedStandEntity();
            var attack = new DamageSource(DamageUtil.type(helper.getLevel(), ModDamageTypes.STAND_ATTACK), stand);
            if (attack instanceof DamageSourceModified modified) {
                modified.jojo_ripples$setBarrageHitsCount(3);
            }
            float before = dragon.getHealth();
            stand.hurtWithStandAttack(dragon.head, attack, 12);
            float headLoss = before - dragon.getHealth();
            helper.assertTrue(headLoss > 0 && witness.last != null && witness.last.is(TwohArmament.HEAVEN_TRUE)
                            && witness.last.is(DamageTypeTags.ALWAYS_HURTS_ENDER_DRAGONS)
                            && witness.last.getDirectEntity() == stand && witness.last.getEntity() == stand
                            && witness.last instanceof DamageSourceModified modified
                            && modified.jojo_ripples$barrageHitsCount() == 3,
                    "Armed Stand lost its dragon hit or barrage attribution, head loss " + headLoss);
            before = dragon.getHealth();
            stand.hurtWithStandAttack(dragon.getSubEntities()[3], attack, 12);
            float tailLoss = before - dragon.getHealth();
            helper.assertValueEqual(tailLoss, headLoss, "Armament must restore a dragon tail hit to full damage");
            dragon.setInvulnerable(true);
            helper.assertTrue(TwohTrueDamage.forDirectAttack(dragon.head, attack) == null,
                    "A dragon part bypassed its parent's protection");
        } finally {
            NeoForge.EVENT_BUS.unregister(witness);
            dragon.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmamentDragon")
    public static void armedExecutionDoesNotRetryDragonBody(GameTestHelper helper) {
        var owner = TwohArmamentGameTests.owner(helper);
        var dragon = TwohArmamentGameTests.target(helper, EntityType.ENDER_DRAGON, owner.position().add(0, 6, 0));
        boolean bosses = TwohConfig.EXECUTE_BOSSES.get();
        try {
            TwohConfig.EXECUTE_BOSSES.set(true);
            dragon.setHealth(1);
            helper.assertTrue(TwohArmament.activate(owner), "Could not activate Armament");
            var attempts = new java.util.ArrayList<Entity>();
            boolean landed = TwohTrueDamage.directHit(dragon.head, owner.damageSources().playerAttack(owner), 12, args -> {
                helper.assertTrue(((DamageSource) args[1]).is(TwohExecution.DAMAGE), "Expected execution");
                attempts.add((Entity) args[0]);
                return false;
            });
            helper.assertTrue(!landed && attempts.size() == 1 && attempts.getFirst() == dragon.head,
                    "A rejected execution must stop at the original contact: " + attempts);
        } finally {
            TwohConfig.EXECUTE_BOSSES.set(bosses);
            dragon.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50TrueDamageCancelsDefencesBeforeAbsorption(GameTestHelper helper) {
        var owner = TwohArmamentGameTests.owner(helper);
        var victim = TwohArmamentGameTests.target(helper, EntityType.PIGLIN, owner.position().add(2, 0, 0));
        helper.assertTrue(TwohArmament.activate(owner), "A50 true-damage holder did not activate");
        victim.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        victim.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 3));
        victim.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100));
        victim.setAbsorptionAmount(4);
        var original = owner.damageSources().playerAttack(owner);
        var damage = TwohTrueDamage.forDirectAttack(victim, original);
        helper.assertTrue(damage != null && damage.is(TwohArmament.HEAVEN_TRUE), "A50 melee was not Heaven True");
        helper.assertTrue(DefencePiercing.piercesGuard(damage) && DefencePiercing.piercesInvulnerability(damage)
                        && DefencePiercing.piercesDamageCaps(damage) && DefencePiercing.piercesMitigation(damage),
                "A50 true source does not bypass core guard, invulnerability, caps and mitigation");
        var tamper = new DamageTamper(victim);
        NeoForge.EVENT_BUS.register(tamper);
        try {
            helper.assertTrue(victim.hurt(damage, 10), "A50 canceled true hit did not land");
            helper.assertValueEqual(victim.getAbsorptionAmount(), 0F, "A50 true damage skipped absorption");
            helper.assertValueEqual(victim.getHealth(), 122F, "A50 restored true hurt before absorption");
            helper.assertTrue(victim.hurt(damage, 10), "A50 true damage respected invulnerability frames");
            helper.assertValueEqual(victim.getHealth(), 112F, "A50 second true hurt did not retain raw damage");
            helper.assertTrue(tamper.invulnerability >= 2, "A50 fixture missed imposed invulnerability");
            helper.assertValueEqual(tamper.incoming, 2, "A50 fixture missed the incoming clamps");
            helper.assertValueEqual(tamper.pre, 2, "A50 fixture missed the pre-absorption clamps");
        } finally {
            NeoForge.EVENT_BUS.unregister(tamper);
            victim.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50NativeMeleeStandAndKnifeHitsUseTheTrueSource(GameTestHelper helper) {
        var owner = TwohArmamentGameTests.owner(helper);
        var level = helper.getLevel();
        var victim = TwohArmamentGameTests.target(helper, EntityType.COW, owner.position().add(2, 0, 0));
        var power = StandPower.get(owner);
        owner.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
        var record = new SourceWitness(victim);
        NeoForge.EVENT_BUS.register(record);
        try {
            owner.attack(victim);
            helper.assertTrue(record.last != null && !record.last.is(TwohArmament.HEAVEN_TRUE),
                    "A50 native player melee converted before Armament");
            helper.assertTrue(TwohArmament.activate(owner), "A50 native-attack fixture could not activate");
            owner.attack(victim);
            helper.assertTrue(record.last != null && record.last.is(TwohArmament.HEAVEN_TRUE)
                            && record.last.getEntity() == owner && record.last.getDirectEntity() == owner,
                    "A50 native player melee lost true type or attribution");
            var type = TheWorldOverHeavenAddon.TWOH.get();
            helper.assertTrue(type.summon(owner, power), "A50 native-attack fixture could not summon TWOH");
            var stand = power.getSummonedStandEntity();
            var standHit = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_ATTACK), stand);
            if (standHit instanceof DamageSourceModified modified) {
                modified.jojo_ripples$setBarrageHitsCount(3);
            }
            helper.assertTrue(stand.hurtWithStandAttack(victim, standHit, 6), "A50 native Stand hit did not land");
            helper.assertTrue(record.last != null && record.last.is(TwohArmament.HEAVEN_TRUE)
                            && TwohTrueDamage.originatesAs(record.last, ModDamageTypes.STAND_ATTACK)
                            && record.last.getDirectEntity() == stand && record.last.getEntity() == stand
                            && record.last instanceof DamageSourceModified modified
                            && modified.jojo_ripples$barrageHitsCount() == 3,
                    "A50 native Stand hit lost origin or damage metadata");
            var knife = new TestKnife(level, owner);
            knife.setPos(owner.position().add(1, 0, 0));
            knife.setDeltaMovement(new Vec3(1, 0, 0));
            knife.setBaseDamage(5);
            knife.impact(victim);
            helper.assertTrue(record.last != null && record.last.is(TwohArmament.HEAVEN_TRUE)
                            && record.last.getEntity() == owner && record.last.getDirectEntity() == knife,
                    "A50 native knife impact lost true type or attribution");
            var poison = victim.damageSources().magic();
            helper.assertTrue(TwohTrueDamage.forDirectAttack(victim, poison) == poison,
                    "A50 unrelated delayed damage was converted");
        } finally {
            NeoForge.EVENT_BUS.unregister(record);
            victim.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50TrueDamageSpareProtectedTargets(GameTestHelper helper) {
        var owner = TwohArmamentGameTests.owner(helper);
        var level = helper.getLevel();
        var trueSource = owner.damageSources().playerAttack(owner);
        var invulnerable = TwohArmamentGameTests.target(helper, EntityType.COW, owner.position().add(1, 0, 0));
        invulnerable.setInvulnerable(true);
        var follower = TwohArmamentGameTests.target(helper, EntityType.WOLF, owner.position().add(0, 0, 1));
        follower.setOwnerUUID(owner.getUUID());
        follower.setTame(true, false);
        var ally = TwohArmamentGameTests.owner(helper);
        var creative = TwohArmamentGameTests.owner(helper);
        var spectator = TwohArmamentGameTests.owner(helper);
        var opponent = TwohArmamentGameTests.owner(helper);
        var team = level.getScoreboard().addPlayerTeam("a50" + owner.getId());
        level.getScoreboard().addPlayerToTeam(owner.getScoreboardName(), team);
        level.getScoreboard().addPlayerToTeam(ally.getScoreboardName(), team);
        creative.setGameMode(GameType.CREATIVE);
        spectator.setGameMode(GameType.SPECTATOR);
        boolean pvp = level.getServer().isPvpAllowed();
        try {
            level.getServer().setPvpAllowed(true);
            helper.assertTrue(TwohArmament.activate(owner), "A50 protected-target owner did not activate");
            helper.assertTrue(TwohTrueDamage.forDirectAttack(opponent, trueSource) != null,
                    "A50 eligible opponent did not get a true damage route");
            for (LivingEntity stayOut : new LivingEntity[] {owner, invulnerable, follower, ally, creative, spectator}) {
                helper.assertTrue(TwohTrueDamage.forDirectAttack(stayOut, trueSource) == null,
                        "A50 true routing hit a protected target " + stayOut.getName().getString());
            }
            level.getServer().setPvpAllowed(false);
            helper.assertTrue(TwohTrueDamage.forDirectAttack(opponent, trueSource) == null,
                    "A50 true routing bypassed the server PvP switch");
            helper.assertTrue(!opponent.hurt(TwohArmament.trueSource(level, owner, owner), 15),
                    "A50 delayed true damage bypassed the server PvP switch");
        } finally {
            level.getServer().setPvpAllowed(pvp);
            level.getScoreboard().removePlayerTeam(team);
            invulnerable.discard();
            follower.discard();
        }
        helper.succeed();
    }

    public static final class DamageTamper {
        private final LivingEntity victim;
        int invulnerability;
        int incoming;
        int pre;

        DamageTamper(LivingEntity victim) {
            this.victim = victim;
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void imposeInvulnerability(EntityInvulnerabilityCheckEvent event) {
            if (event.getEntity() == victim && event.getSource().is(TwohArmament.HEAVEN_TRUE)) {
                invulnerability++;
                event.setInvulnerable(true);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void cutIncoming(LivingIncomingDamageEvent event) {
            if (event.getEntity() == victim) {
                incoming++;
                event.setAmount(0);
                event.setCanceled(true);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void cutPre(LivingDamageEvent.Pre event) {
            if (event.getEntity() == victim) {
                pre++;
                event.setNewDamage(1);
            }
        }
    }

    public static final class SourceWitness {
        private final LivingEntity victim;
        DamageSource last;

        SourceWitness(LivingEntity victim) {
            this.victim = victim;
        }

        @SubscribeEvent
        public void record(LivingDamageEvent.Post event) {
            if (event.getEntity() == victim && TwohTrueDamage.landed(event)) {
                last = event.getSource();
            }
        }
    }

    private static final class TestKnife extends KnifeEntity {
        TestKnife(ServerLevel level, LivingEntity owner) {
            super(level, owner, ItemStack.EMPTY);
        }

        void impact(Entity hit) {
            super.onHitEntity(new EntityHitResult(hit));
        }
    }
}
