package rotp.addons.scarymonsters.gametest;

import java.util.Optional;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;

/**
 * Owner 2026-11-25: 「轉化的恐龍…在…駭人惡獸玩家眼裏自帶相應主題色輪廓且可穿牆顯示」. The client has to know whose dinosaur
 * it sees, so the full form's motion sight spares its user's own (MotionVisionRules.ownDinosaur); the owner travels as
 * synched data, from the conversion and from a save.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryCreatorViewGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;

    private ScaryCreatorViewGameTests() {}

    @GameTest(template = "empty", batch = "scary_p2_creator_view", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aDinosaurTellsItsClientsWhoOwnsIt(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2View");
            try {
                Cow cow = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), cow);
                ScaryDinosaurEntity dinosaur = f.dinosaurFrom(cow);
                h.assertTrue(f.owner.getUUID().equals(dinosaur.getSyncedOwner()),
                        "A converted dinosaur does not tell its clients who owns it: " + dinosaur.getSyncedOwner());
                h.assertTrue(sendsOwner(dinosaur), "The owner is not among the data a new client is sent");

                CompoundTag saved = new CompoundTag();
                h.assertTrue(dinosaur.saveAsPassenger(saved), "fixture: the dinosaur could not be saved");
                Optional<Entity> loaded = EntityType.create(saved, h.getLevel());
                h.assertTrue(loaded.isPresent() && loaded.get() instanceof ScaryDinosaurEntity,
                        "fixture: the saved dinosaur could not be loaded");
                ScaryDinosaurEntity copy = (ScaryDinosaurEntity) loaded.get();
                h.assertTrue(f.owner.getUUID().equals(copy.getSyncedOwner()) && sendsOwner(copy),
                        "A dinosaur loaded from a save does not tell its clients who owns it");

                dinosaur.setOwnerUuid(null);
                h.assertTrue(dinosaur.getSyncedOwner() == null && !sendsOwner(dinosaur),
                        "A dinosaur without an owner still names one to its clients");
                LOGGER.info("R773_SCARY_P2_SYNCED_OWNER_PASS");
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    // What a client that starts tracking the dinosaur is sent: every value that differs from its default.
    private static boolean sendsOwner(ScaryDinosaurEntity dinosaur) {
        var values = dinosaur.getEntityData().getNonDefaultValues();
        if (values == null) return false;
        for (SynchedEntityData.DataValue<?> value : values) {
            if (value.value() instanceof Optional<?> held && held.isPresent()
                    && held.get().equals(dinosaur.getSyncedOwner())) {
                return true;
            }
        }
        return false;
    }
}
