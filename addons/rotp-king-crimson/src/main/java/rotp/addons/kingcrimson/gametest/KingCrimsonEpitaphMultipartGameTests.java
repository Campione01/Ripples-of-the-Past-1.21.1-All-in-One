package rotp.addons.kingcrimson.gametest;

import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.EpitaphTargeting;
import rotp.addons.kingcrimson.epitaph.record.EpitaphRecord;
import rotp.addons.kingcrimson.epitaph.sandbox.PhantomFactory;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxDriver;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;
import rotp.addons.kingcrimson.epitaph.window.WindowEvents;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphMultipartGameTests {
    private KingCrimsonEpitaphMultipartGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_epitaph_multipart")
    public static void epitaphSkipsPartsBeforeSelectionAndCopy(GameTestHelper helper) {
        var scene = new KingCrimsonEpitaphFixture(helper, "kc-part", 3, 18, 8);
        scene.budget(0);
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            var hunter = scene.hunter(EntityType.ZOMBIE, 9.5D, 2.5D);
            hunter.setNoAi(true);
            var body = new TestCow(scene.level);
            body.setPos(scene.spot(6.5D, 2.0D, 6.5D));
            var part = body.part;
            var point = hunter.getBoundingBox().getCenter();
            part.setPos(scene.user.getEyePosition().lerp(point, 0.5D));
            scene.thing(body);
            helper.assertTrue(scene.level.getPartEntities().contains(part) && part.getType() == EntityType.COW,
                    "Setup: the cow's part must be in the level and share its copyable type");
            var aim = LivingComponentAction.getComponent(scene.user).entityAim;
            // Direct callers can already hold a part, whereas the client's id takes the sighted fallback.
            aim.setTarget(new ActionTarget(part));
            scene.rule(EpitaphTargeting.crosshair(scene.user, 12) == null, "a direct part aim became a target");
            var wire = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
                codec.encode(wire, new ActionTarget(part));
                aim.setTargetFromClient(codec.decode(wire), scene.level);
                scene.rule(aim.isClientEntityMissing(), "a limb resolved as a normal prediction target");
            } finally {
                wire.release();
            }
            scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, point);
            scene.rule(EpitaphTargeting.crosshair(scene.user, 12) == hunter, "the sighted part hid the hunter");
            scene.rule(EpitaphTargeting.select(scene.user, part, 12, 1).equals(List.of(hunter)),
                    "the part consumed the only prediction slot");
            scene.rule(EpitaphTargeting.selectClip(scene.user, part, 12, 1).equals(List.of(hunter)),
                    "the part consumed the only clip slot");

            window(scene, body);
            int[] copies = {0};
            scene.listen(EntityEvent.EntityConstructing.class, event -> {
                if (event.getEntity() instanceof Cow && event.getEntity().level() == scene.level) {
                    copies[0]++;
                }
            });
            int saves = body.saves;
            var room = new SandboxRoom(scene.level, new EpitaphRecord(1), 1);
            try {
                scene.rule(PhantomFactory.build(room, List.of(part)).isEmpty() && room.all().isEmpty()
                        && copies[0] == 0 && part.saves == 0 && body.saves == saves,
                        "the factory allocated or saved a copy for a part");
            } finally {
                SandboxDriver.finish(room);
            }
            var session = scene.predict(part, hunter);
            helper.assertTrue(session.record().track(hunter.getId()) != null && session.binder().of(hunter) != null,
                    "Setup: the ordinary hunter was not predicted");
            scene.rule(copies[0] == 0 && part.saves == 0 && body.saves == saves
                    && session.record().track(part.getId()) == null && session.record().track(body.getId()) == null,
                    "explicit prediction copied the part or its off-axis parent");
            scene.finish("Epitaph skips multipart contacts before selection and copying");
        }));
    }

    private static void window(KingCrimsonEpitaphFixture scene, TestCow body) {
        var journal = WindowJournal.open(scene.user, (entity, why) -> {});
        try {
            journal.join(scene.user, null);
            var part = body.part;
            int saves = body.saves;
            WindowEvents.onInteract(new PlayerInteractEvent.EntityInteract(scene.user, InteractionHand.MAIN_HAND, part));
            WindowEvents.onInteractAt(new PlayerInteractEvent.EntityInteractSpecific(
                    scene.user, InteractionHand.MAIN_HAND, part, Vec3.ZERO));
            WindowJournal.bracket(scene.user, () -> WindowJournal.entityRemoving(part, Entity.RemovalReason.DISCARDED)).run();
            scene.rule(part.saves == 0 && body.saves == saves, "the window saved a touched part or its parent");
            scene.rule(journal.join(part, null) == null && journal.of(part) == null && part.saves == 0
                    && body.saves == saves, "a part joined the window");
            WindowEvents.onInteract(new PlayerInteractEvent.EntityInteract(scene.user, InteractionHand.MAIN_HAND, body));
            scene.rule(body.saves == saves + 1, "an interaction with the body itself was not recorded once");
        } finally {
            journal.close();
        }
    }

    // A dragon would be denied by type even without a part check.
    private static final class TestCow extends Cow {
        final TestPart part = new TestPart(this);
        int saves;

        TestCow(ServerLevel level) {
            super(EntityType.COW, level);
        }

        @Override public boolean isMultipartEntity() { return true; }
        @Override public PartEntity<?>[] getParts() { return new PartEntity<?>[] {part}; }

        @Override
        public void addAdditionalSaveData(CompoundTag tag) {
            saves++;
            super.addAdditionalSaveData(tag);
        }
    }

    private static final class TestPart extends PartEntity<Cow> {
        int saves;

        TestPart(Cow parent) {
            super(parent);
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
        @Override protected void readAdditionalSaveData(CompoundTag tag) {}
        @Override protected void addAdditionalSaveData(CompoundTag tag) { saves++; }
    }
}
