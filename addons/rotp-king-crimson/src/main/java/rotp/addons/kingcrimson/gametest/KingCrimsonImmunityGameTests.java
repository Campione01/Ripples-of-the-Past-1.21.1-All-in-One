package rotp.addons.kingcrimson.gametest;

import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.StandPrecisionRay;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonImmunityGameTests {
    private static final String WITNESS = "kc_test_free_witness";
    private static final String ERASER = "kc_test_witness_eraser";
    private static boolean rulesRegistered;

    private KingCrimsonImmunityGameTests() {}

    private static synchronized void registerRules() {
        if (rulesRegistered) {
            return;
        }
        TimeEraseWitnesses.register(KingCrimsonAddon.id("gametest_legacy_reach"),
                (witness, eraser, question) -> eraser.getTags().contains(ERASER));
        TimeEraseWitnesses.register(KingCrimsonAddon.id("gametest_free_reach"),
                (witness, eraser, question) -> witness.getTags().contains(WITNESS) && eraser.getTags().contains(ERASER),
                TimeEraseWitnesses.Question.ACTS_FREELY);
        rulesRegistered = true;
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_immunity_attack")
    public static void actingWitnessCanAttackTheEraser(GameTestHelper helper) {
        duringErase(helper, scene -> {
            helper.assertTrue(NeoForge.EVENT_BUS.post(new AttackEntityEvent(scene.ordinary, scene.eraser)).isCanceled()
                            && NeoForge.EVENT_BUS.post(new AttackEntityEvent(scene.ordinary, scene.erasedStand)).isCanceled(),
                    "The legacy witness must not attack the eraser or the eraser's Stand");
            helper.assertTrue(!NeoForge.EVENT_BUS.post(new AttackEntityEvent(scene.witness, scene.erasedStand)).isCanceled(),
                    "The acting witness could not attack the eraser's Stand");
            scene.eraser.invulnerableTime = 0;
            float health = scene.eraser.getHealth();
            // GameTestServer does not load DedicatedServer's PvP setting.
            var server = helper.getLevel().getServer();
            boolean priorPvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            try {
                helper.assertTrue(scene.eraser.canHarmPlayer(scene.witness), "Setup: the server disallows this PvP hit");
                scene.witness.attack(scene.eraser);
            } finally {
                server.setPvpAllowed(priorPvp);
            }
            helper.assertTrue(scene.eraser.getHealth() < health, "The acting witness's vanilla attack did not land");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_immunity_damage")
    public static void witnessAndWitnessStandPassBothEraseDamageGates(GameTestHelper helper) {
        duringErase(helper, scene -> {
            var sources = scene.eraser.damageSources();
            DamageSource ordinary = sources.playerAttack(scene.ordinary);
            helper.assertTrue(invulnerable(scene.eraser, ordinary)
                            && KingCrimsonTemporalStateService.blocksDamage(scene.eraser, ordinary),
                    "A legacy witness passed an erase damage gate");
            DamageSource direct = sources.playerAttack(scene.witness);
            DamageSource fromStand = sources.mobAttack(scene.witnessStand);
            helper.assertTrue(!invulnerable(scene.eraser, direct) && !invulnerable(scene.eraser, fromStand),
                    "Erase invulnerability rejected the acting witness or the witness's Stand");
            helper.assertTrue(!KingCrimsonTemporalStateService.blocksDamage(scene.eraser, direct)
                            && !KingCrimsonTemporalStateService.blocksDamage(scene.eraser, fromStand),
                    "The temporal damage gate rejected the acting witness or the witness's Stand");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_immunity_projectile")
    public static void witnessStandProjectileCanFindAndImpactTheEraser(GameTestHelper helper) {
        duringErase(helper, scene -> {
            Arrow arrow = scene.fixture.track(EntityType.ARROW.create(helper.getLevel()));
            arrow.setOwner(scene.ordinary);
            EntityHitResult impact = new EntityHitResult(scene.eraser);
            helper.assertTrue(NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(arrow, impact)).isCanceled()
                            && projectilePick(arrow, scene.eraser) == null,
                    "A legacy witness's arrow could reach the eraser");
            arrow.setOwner(scene.witnessStand);
            helper.assertTrue(!NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(arrow, impact)).isCanceled(),
                    "Impact from an acting witness's Stand projectile was canceled");
            helper.assertTrue(projectilePick(arrow, scene.eraser) != null,
                    "An acting witness's Stand projectile passed through the eraser");
            DamageSource damage = scene.eraser.damageSources().arrow(arrow, scene.witnessStand);
            helper.assertTrue(!invulnerable(scene.eraser, damage)
                            && !KingCrimsonTemporalStateService.blocksDamage(scene.eraser, damage),
                    "An acting witness's Stand projectile failed the erase damage gates");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_immunity_pick")
    public static void witnessAndWitnessStandPickOnlyTheirReachableEraser(GameTestHelper helper) {
        duringErase(helper, scene -> {
            helper.assertTrue(!scene.eraser.isPickable() && !scene.erasedStand.isPickable()
                            && vanillaPick(scene.ordinary, scene.eraser) == null,
                    "The eraser became pickable with no viewer or by a legacy witness");
            helper.assertTrue(vanillaPick(scene.witness, scene.eraser) != null
                            && vanillaPick(scene.witnessStand, scene.erasedStand) != null,
                    "The crosshair did not recognize acting-witness ownership for both sides");
            aimAt(scene.witnessStand, scene.eraser);
            helper.assertTrue(StandPrecisionRay.trace(scene.witnessStand, scene.witnessStand, 8.0D, 0.0D,
                            true, false, target -> target == scene.eraser).getEntity() == scene.eraser,
                    "The core precision ray rejected the witness's Stand");
            helper.assertTrue(StandPrecisionRay.crosshair(scene.witnessStand, scene.witnessStand, 8.0D, true,
                            false, target -> target == scene.eraser).getEntity() == scene.eraser,
                    "The core crosshair ray rejected the witness's Stand");
            helper.assertTrue(!scene.eraser.isPickable() && vanillaPick(scene.ordinary, scene.eraser) == null,
                    "The acting witness leaked pick access to a later ordinary query");
        });
    }

    private static boolean invulnerable(Entity target, DamageSource source) {
        return NeoForge.EVENT_BUS.post(new EntityInvulnerabilityCheckEvent(target, source, false)).isInvulnerable();
    }

    private static EntityHitResult projectilePick(Arrow projectile, Entity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 from = center.add(-3.0D, 0.0D, 0.0D);
        Vec3 to = center.add(1.0D, 0.0D, 0.0D);
        return ProjectileUtil.getEntityHitResult(target.level(), projectile, from, to, new AABB(from, to).inflate(1.0D),
                candidate -> candidate == target && candidate.canBeHitByProjectile());
    }

    private static EntityHitResult vanillaPick(Entity viewer, Entity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 from = center.add(-3.0D, 0.0D, 0.0D);
        Vec3 to = center.add(1.0D, 0.0D, 0.0D);
        return ProjectileUtil.getEntityHitResult(viewer, from, to, new AABB(from, to).inflate(1.0D),
                candidate -> candidate == target && !candidate.isSpectator() && candidate.isPickable(), 16.0D);
    }

    private static void aimAt(Entity viewer, Entity target) {
        Vec3 offset = target.getBoundingBox().getCenter().subtract(viewer.getEyePosition());
        viewer.setYRot((float) Math.toDegrees(Math.atan2(-offset.x, offset.z)));
        viewer.setYHeadRot(viewer.getYRot());
        viewer.setXRot((float) -Math.toDegrees(Math.atan2(offset.y, offset.horizontalDistance())));
    }

    private static void duringErase(GameTestHelper helper, Consumer<Scene> checks) {
        registerRules();
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(12, 8);
        ServerPlayer eraser = fixture.player("kc-free-eraser", 4.5D, 2.0D, 2.5D);
        ServerPlayer witness = fixture.player("kc-free-witness", 2.5D, 2.0D, 2.5D);
        ServerPlayer ordinary = fixture.player("kc-legacy", 2.5D, 2.0D, 5.5D);
        StandEntity erasedStand = fixture.kingCrimson(eraser, 4).getSummonedStandEntity();
        StandEntity witnessStand = fixture.kingCrimson(witness, 4).getSummonedStandEntity();
        eraser.addTag(ERASER);
        witness.addTag(WITNESS);
        helper.runAfterDelay(2, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.startFullErase(eraser).isActionSuccess, "Setup: Time Erase did not start")));
        helper.runAfterDelay(8, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(eraser), "Setup: eraser is not active");
            checks.accept(new Scene(fixture, eraser, erasedStand, witness, witnessStand, ordinary));
            helper.succeed();
        }));
    }

    private record Scene(KingCrimsonEraseFixture fixture, ServerPlayer eraser, StandEntity erasedStand,
            ServerPlayer witness, StandEntity witnessStand, ServerPlayer ordinary) {}
}
