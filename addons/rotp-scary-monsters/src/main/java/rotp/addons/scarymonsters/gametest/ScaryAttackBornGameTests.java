package rotp.addons.scarymonsters.gametest;

import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersEvents;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryAttackBornGameTests {
    private static final int TIMEOUT = 510 + GameTestChunkTickets.WAIT_TICKS;
    private ScaryAttackBornGameTests() {}

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void anArrowBecomesAnOwnedDinosaurAtTheImpact(GameTestHelper helper) {
        run(helper, "Arrow", f -> {
            var shooter = f.mob(EntityType.SKELETON, f.at(12, 0, 0));
            var arrow = arrow(f, shooter);
            Vec3 impact = f.owner.position().add(0.25D, 0.9D, 0);
            float health = f.owner.getHealth();
            float stamina = f.power.getStamina();
            f.helper.assertTrue(impact(f, arrow, impact), "Enemy arrow was not converted at impact");
            var dino = born(f, "dart_raptor");
            f.helper.assertTrue(arrow.isRemoved() && f.owner.getHealth() == health && dino.position().distanceTo(impact) < 0.01
                            && dino.getTarget() == shooter && f.power.getStamina() == stamina - 50.0F,
                    "Arrow conversion did not preserve its impact or shooter, or did not pay 50 stamina");
            var other = f.mob(EntityType.HUSK, f.at(3, 0, 0));
            f.helper.assertTrue(!dino.doHurtTarget(other), "An attack-born dinosaur could bite a different target");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void aWardensSonicBoomBecomesTheSonicKind(GameTestHelper helper) {
        run(helper, "Sonic", f -> {
            var warden = f.mob(EntityType.WARDEN, f.at(6, 0, 0));
            f.helper.assertTrue(counter(f, f.level.damageSources().sonicBoom(warden), 10.0F) == 0,
                    "The sonic boom was not cancelled");
            f.helper.assertTrue(born(f, "sonic_parasaur").getTarget() == warden && warden.isAlive(),
                    "The sonic dinosaur did not go after its shooter");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void aTaggedSpellSelectsItsSchool(GameTestHelper helper) {
        run(helper, "Spell", f -> {
            var caster = f.mob(EntityType.HUSK, f.at(5, 0, 0));
            var magic = new DamageSource(f.level.damageSources().magic().typeHolder(), caster, caster) {
                @Override
                public boolean is(TagKey<DamageType> tag) {
                    ResourceLocation id = tag.location();
                    return id.equals(ScaryMonstersAddon.id("counter_convertible"))
                            || id.equals(ScaryMonstersAddon.id("spell_school/fire")) || super.is(tag);
                }
            };
            f.helper.assertTrue(counter(f, magic, 7.0F) == 0, "The tagged spell damage was not cancelled");
            var dino = born(f, "spell_raptor");
            f.helper.assertTrue(dino.getVariant().equals("fire") && dino.getTarget() == caster,
                    "The spell raptor did not get its fire school or caster");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void aFriendCannotTriggerRangedConversion(GameTestHelper helper) {
        run(helper, "Friend", f -> {
            var wolf = f.mob(EntityType.WOLF, f.at(6, 0, 0));
            wolf.setTame(true, true);
            wolf.setOwnerUUID(f.owner.getUUID());
            var arrow = arrow(f, wolf);
            unchanged(f, arrow, "A friendly shooter's arrow was converted");
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void aDispenserArrowCannotTriggerRangedConversion(GameTestHelper helper) {
        run(helper, "Dispenser", f -> unchanged(f, arrow(f, null), "An ownerless arrow was converted"));
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void anUnarmedUserCannotConvertRangedAttacks(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "VUnarmed");
            ScaryMonstersService.enableDynamicVision(f.owner);
            f.power.setStamina(f.power.getMaxStamina());
            unchanged(f, arrow(f, f.mob(EntityType.SKELETON, f.at(6, 0, 0))),
                    "An arrow was converted without the virus enchantment", true);
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    // r773f6 L4: a full cap no longer turns the counter away; one of the eight crumbles for the ninth
    public static void theLiveCapCrumblesAnOldDinosaurForTheNextArrow(GameTestHelper helper) {
        run(helper, "Cap", f -> {
            for (int i = 0; i < 8; i++) {
                f.power.setStamina(f.power.getMaxStamina());
                var foe = f.mob(EntityType.SKELETON, f.at(6, 0, 0));
                f.helper.assertTrue(impact(f, arrow(f, foe), f.owner.position()), "Live cap rejected attack " + (i + 1));
            }
            var eight = f.dinosaurs();
            f.power.setStamina(f.power.getMaxStamina());
            var extra = arrow(f, f.mob(EntityType.SKELETON, f.at(6, 0, 0)));
            boolean converted = impact(f, extra, f.owner.position()) && extra.isRemoved();
            long crumbling = eight.stream().filter(dino -> dino.getCrumbleTick() >= 0).count();
            long standing = f.dinosaurs().stream().filter(dino -> dino.getCrumbleTick() < 0).count();
            f.helper.assertTrue(converted && eight.size() == 8 && crumbling == 1 && standing == 8,
                    "The ninth attack at the live cap: converted " + converted + ", old crumbling " + crumbling
                            + ", standing " + standing);
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void lessThanFiftyStaminaLeavesTheArrowAlone(GameTestHelper helper) {
        run(helper, "Stamina", f -> {
            f.power.setStamina(49.0F);
            unchanged(f, arrow(f, f.mob(EntityType.SKELETON, f.at(6, 0, 0))),
                    "An arrow converted with less than fifty stamina");
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void theSameShooterCanOnlyBeCounteredOncePerTick(GameTestHelper helper) {
        run(helper, "Once", f -> {
            var shooter = f.mob(EntityType.SKELETON, f.at(5, 0, 0));
            f.helper.assertTrue(impact(f, arrow(f, shooter), f.owner.position()), "The first counter did not fire");
            var second = arrow(f, shooter);
            f.helper.assertTrue(!impact(f, second, f.owner.position()) && !second.isRemoved() && f.dinosaurs().size() == 1,
                    "The same shooter was converted twice in one tick");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_v_hit", timeoutTicks = TIMEOUT)
    public static void twoLandedStrikesStartATenTickCrumble(GameTestHelper helper) {
        run(helper, "Strikes", f -> {
            var enemy = f.mob(EntityType.HUSK, f.at(9, 0, 0));
            var spit = EntityType.LLAMA_SPIT.create(f.level);
            spit.setOwner(enemy);
            f.helper.assertTrue(impact(f, spit, f.owner.position()), "Spit did not become an attack-born dinosaur");
            var dino = born(f, "spit_dilo");
            dino.setNoAi(true);
            f.helper.assertTrue(dino.doHurtTarget(enemy) && dino.getCrumbleTick() == -1, "The first strike used up the two-strike dinosaur");
            enemy.invulnerableTime = 0;
            f.helper.assertTrue(dino.doHurtTarget(enemy) && dino.getCrumbleTick() == f.level.getGameTime(),
                    "The second landed strike did not start the crumble");
            assertCrumble(f, dino);
        });
    }

    @GameTest(template = "empty", batch = "scary_v_time", timeoutTicks = TIMEOUT)
    public static void anUnusedAttackBornDinosaurCrumblesAtTwentySeconds(GameTestHelper helper) {
        run(helper, "Time", f -> {
            var enemy = f.mob(EntityType.SKELETON, f.at(10, 0, 0));
            long birth = f.level.getGameTime();
            f.helper.assertTrue(impact(f, arrow(f, enemy), f.owner.position()), "The lifetime fixture did not convert");
            var dino = born(f, "dart_raptor");
            dino.setNoAi(true);
            f.helper.startSequence().thenWaitUntil(() -> f.helper.assertTrue(dino.getCrumbleTick() >= 0, "The dinosaur did not crumble"))
                    .thenExecute(() -> {
                        f.helper.assertTrue(dino.getCrumbleTick() - birth == 400, "The crumble did not begin at 400 ticks");
                        assertCrumble(f, dino);
                    });
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void aTippedArrowKeepsItsPotionAndOriginalDamage(GameTestHelper helper) {
        run(helper, "Tipped", f -> {
            var enemy = f.mob(EntityType.PILLAGER, f.at(7, 0, 0));
            var arrow = arrow(f, enemy);
            arrow.addEffect(new MobEffectInstance(MobEffects.POISON, 80));
            f.helper.assertTrue(impact(f, arrow, f.owner.position()), "The tipped arrow did not convert");
            var dino = born(f, "dart_raptor");
            float health = enemy.getHealth();
            f.helper.assertTrue(dino.doHurtTarget(enemy) && enemy.hasEffect(MobEffects.POISON)
                            && health - enemy.getHealth() == 6.0F && dino.getCrumbleTick() >= 0,
                    "The arrow bite lost its potion, damage, or one-strike limit");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void excludedProjectilesKeepTheirImpact(GameTestHelper helper) {
        run(helper, "Pearl", f -> {
            var pearl = EntityType.ENDER_PEARL.create(f.level);
            pearl.setOwner(f.mob(EntityType.HUSK, f.at(7, 0, 0)));
            unchanged(f, pearl, "An ender pearl converted");
        });
    }

    @GameTest(template = "empty", batch = "scary_v", timeoutTicks = TIMEOUT)
    public static void theArmedVirusStillNeedsDynamicVision(GameTestHelper helper) {
        run(helper, "NoVision", f -> {
            ScaryMonstersService.disableDynamicVision(f.owner);
            unchanged(f, arrow(f, f.mob(EntityType.SKELETON, f.at(5, 0, 0))),
                    "An arrow converted without dynamic vision");
        });
    }

    private static void assertCrumble(Fixture f, ScaryDinosaurEntity dino) {
        long started = dino.getCrumbleTick();
        f.helper.assertTrue(!dino.isRemoved(), "The dinosaur disappeared at the start of the crumble");
        f.helper.runAfterDelay(5, () -> f.helper.assertTrue(!dino.isRemoved(), "The dinosaur disappeared during the clip"));
        f.helper.startSequence().thenWaitUntil(() -> f.helper.assertTrue(dino.isRemoved(), "The crumbled dinosaur never disappeared"))
                .thenExecute(() -> {
                    long age = f.level.getGameTime() - started;
                    f.helper.assertTrue(age >= 10 && age <= 11, "The crumble did not last ten ticks: " + age);
                    f.helper.assertTrue(f.level.getEntitiesOfClass(ItemEntity.class, dino.getBoundingBox().inflate(2)).isEmpty(),
                            "The crumbled dinosaur dropped an item");
                    f.helper.succeed();
                });
    }

    private static void unchanged(Fixture f, Projectile projectile, String message) {
        unchanged(f, projectile, message, false);
    }

    private static void unchanged(Fixture f, Projectile projectile, String message, boolean armAfter) {
        f.helper.assertTrue(!impact(f, projectile, f.owner.position()) && !projectile.isRemoved() && f.dinosaurs().isEmpty(),
                message);
        f.power.setStamina(f.power.getMaxStamina());
        if (armAfter) f.arm();
        ScaryMonstersService.enableDynamicVision(f.owner);
        var control = arrow(f, f.mob(EntityType.SKELETON, f.at(6, 0, 0)));
        f.helper.assertTrue(impact(f, control, f.owner.position()), "The eligible control arrow did not convert");
        f.helper.succeed();
    }

    private static void run(GameTestHelper helper, String name, Consumer<Fixture> body) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "V" + name);
            f.power.setStamina(f.power.getMaxStamina());
            f.arm();
            ScaryMonstersService.enableDynamicVision(f.owner);
            body.accept(f);
        });
    }

    private static Arrow arrow(Fixture f, LivingEntity source) {
        Arrow arrow = EntityType.ARROW.create(f.level);
        arrow.setOwner(source);
        arrow.setPos(f.owner.position().add(-2, 1, 0));
        arrow.setDeltaMovement(2, 0, 0);
        arrow.setBaseDamage(3.0D);
        return arrow;
    }

    private static boolean impact(Fixture f, Projectile projectile, Vec3 at) {
        return NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(projectile, new EntityHitResult(f.owner, at))).isCanceled();
    }

    private static float counter(Fixture f, DamageSource source, float damage) {
        var event = new LivingDamageEvent.Pre(f.owner, new DamageContainer(source, damage));
        ScaryMonstersEvents.onDynamicVisionCounter(event);
        return event.getNewDamage();
    }

    private static ScaryDinosaurEntity born(Fixture f, String id) {
        var matches = f.dinosaurs().stream().filter(dino -> dino.getKind().list() == KindList.ATTACK
                && dino.getKind().id().equals(ScaryMonstersAddon.id(id))).toList();
        f.helper.assertTrue(matches.size() == 1, "Expected one attack-born " + id + ", got " + matches.size());
        return matches.getFirst();
    }

}
