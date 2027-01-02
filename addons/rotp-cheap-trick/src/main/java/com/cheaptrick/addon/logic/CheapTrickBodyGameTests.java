package com.cheaptrick.addon.logic;

import static com.cheaptrick.addon.logic.CheapTrickGameTests.profile;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.logic.CheapTrickGameTests.Scene;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.subsystems.target.HitResultUtil;

@GameTestHolder(CheapTrickAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CheapTrickBodyGameTests {
    private CheapTrickBodyGameTests() {}

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_body")
    public static void oneBodyIsOnTheBackAndGoesWhereItsCarrierGoes(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTBody"), 0);
            CheapTrickManager.assign(scene.server, carrier);
            scene.tick();
            CheapTrickEntity body = scene.body();
            helper.assertTrue(body.host() == carrier && body.getZ() < carrier.getZ() - 0.3 && body.getX() == carrier.getX()
                    && body.getY() > carrier.getY() + 0.7, "The body is not behind the carrier: " + body.position());

            carrier.moveTo(scene.origin.x + 2, scene.origin.y, scene.origin.z + 1, 90, 0);
            carrier.setYBodyRot(90);
            carrier.setHealth(carrier.getMaxHealth() / 4);
            scene.tick();
            helper.assertTrue(scene.body() == body && body.position().equals(BackSeat.on(carrier))
                    && body.getX() > carrier.getX() + 0.3, "The body did not turn with its carrier: " + body.position());
            helper.assertTrue(body.getHealth() == CheapTrickEntity.MAX_HEALTH / 4,
                    "The body is not as hurt as its carrier: " + body.getHealth());

            UUID id = body.getUUID();
            body.discard();
            scene.tick();
            helper.assertTrue(scene.body().getUUID().equals(id), "The body that came back is another one");
            CompoundTag chunk = new CompoundTag();
            helper.assertTrue(!scene.body().save(chunk), "The body is saved with the chunk, and doubled at the next start");

            CheapTrickEntity stray = new CheapTrickEntity(CheapTrickAddon.BODY.get(), scene.level);
            stray.setPos(scene.origin);
            scene.level.addFreshEntity(stray);
            stray.tick();
            helper.assertTrue(stray.isRemoved() && !scene.body().isRemoved(), "A second body stayed in the world");

            CheapTrickManager.assign(scene.server, null);
            Entity last = scene.level.getEntity(id);
            scene.tick();
            scene.level.getEntitiesOfClass(CheapTrickEntity.class, carrier.getBoundingBox().inflate(16)).forEach(Entity::tick);
            helper.assertTrue(last != null && last.isRemoved(), "The body outlived Cheap Trick");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_body_aim")
    public static void oneMeetsItFromBehindAndItsCarrierFromTheFront(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTAimedAt"), 0);
            ServerPlayer behind = scene.player(profile("CTBehind"), -3);
            ServerPlayer before = scene.player(profile("CTBefore"), 3);
            CheapTrickManager.assign(scene.server, carrier);
            scene.tick();
            CheapTrickEntity body = scene.body();
            Vec3 chest = scene.origin.add(0, 1.2, 0);

            helper.assertTrue(met(behind, chest) == body && standMeets(behind, chest) == body, "From behind one does not meet the body");
            helper.assertTrue(met(before, chest) == carrier && standMeets(before, chest) == carrier,
                    "From the front one does not meet the carrier");
            helper.assertTrue(standMeets(carrier, body.getBoundingBox().getCenter()) == null, "The carrier's own aim meets the body");

            // It starts within the margin in which the game lets an arrow hit.
            Arrow arrow = new Arrow(scene.level, carrier, new ItemStack(Items.ARROW), null);
            arrow.setNoGravity(true);
            arrow.shoot(0, 0, 1, 1, 0);
            scene.level.addFreshEntity(arrow);
            arrow.tick();
            helper.assertTrue(!arrow.isRemoved() && arrow.getZ() > carrier.getZ() + 0.9, "The carrier's own arrow met their back");
            arrow.discard();
        }
        helper.succeed();
    }

    private static Entity met(LivingEntity viewer, Vec3 aim) {
        Vec3 eye = viewer.getEyePosition();
        Vec3 end = eye.add(aim.subtract(eye).normalize().scale(4));
        var hit = ProjectileUtil.getEntityHitResult(viewer.level(), viewer, eye, end, viewer.getBoundingBox().inflate(4),
                entity -> !entity.isSpectator() && entity.isPickable(), 0);
        return hit == null ? null : hit.getEntity();
    }

    private static Entity standMeets(LivingEntity viewer, Vec3 aim) {
        Vec3 eye = viewer.getEyePosition();
        return HitResultUtil.clip(eye, aim.subtract(eye).normalize(), 4, 4, viewer.level(),
                entity -> entity != viewer && entity.isPickable(), viewer, 0).getEntity();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_body_loose")
    public static void aLooseBodyHangsWhereTheRecordHasItAndIsSaved(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer former = scene.player(profile("CTLoose"), 0);
            CheapTrickManager.assign(scene.server, former);
            scene.tick();
            UUID id = scene.body().getUUID();
            Vec3 at = scene.origin.add(3, 1, 3);
            scene.loose(at, 12, former);
            scene.tick();
            CheapTrickEntity body = scene.body();
            helper.assertTrue(body.getUUID().equals(id) && body.isLoose() && body.position().equals(at) && body.getHealth() == 12,
                    "The loose body is not as the record has it: " + body.position() + ", " + body.getHealth());
            helper.assertTrue(CheapTrickAddon.CHEAP_TRICK.get().getStandStats().getRandomWeight() == 0
                    && !CheapTrickManager.acquire(former), "A second Cheap Trick could be had while the first is loose");

            CheapTrickData reloaded = CheapTrickData.load(scene.data.save(new CompoundTag(), scene.level.registryAccess()),
                    scene.level.registryAccess());
            helper.assertTrue(scene.data.loose().equals(reloaded.loose()) && reloaded.body().equals(id)
                    && reloaded.home().equals(scene.data.home()) && !reloaded.hasCarrier() && reloaded.exists(),
                    "The loose body was not saved: " + reloaded.loose());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_body_dispel")
    public static void aDispelOfTheCarrierThemselvesClearsItAndOneOnTheLooseBodyToo(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTOwnDispel"), 0);
            CheapTrickManager.assign(scene.server, carrier);
            StandNullificationEvent.post(carrier, carrier.position(), 2, CheapTrickAddon.id("gametest_dispel"));
            helper.assertTrue(!scene.data.exists() && carrier.isAlive(), "The caster could not clear what sits on their own back");

            CheapTrickManager.assign(scene.server, carrier);
            StandNullificationEvent.postContact(carrier, java.util.List.of(), CheapTrickAddon.id("gametest_dispel"));
            helper.assertTrue(!scene.data.exists(), "The holder's own contact could not clear it");

            CheapTrickManager.assign(scene.server, carrier);
            scene.loose(scene.origin.add(6, 0, 0), 20, carrier);
            scene.tick();
            StandNullificationEvent.post(carrier, carrier.position(), 2, CheapTrickAddon.id("gametest_dispel"));
            helper.assertTrue(scene.data.exists(), "A dispel out of reach cleared the loose body");
            StandNullificationEvent.post(carrier, scene.origin.add(6, 0, 0), 2, CheapTrickAddon.id("gametest_dispel"));
            helper.assertTrue(!scene.data.exists(), "A dispel on the loose body did not clear it");
        }
        helper.succeed();
    }
}
