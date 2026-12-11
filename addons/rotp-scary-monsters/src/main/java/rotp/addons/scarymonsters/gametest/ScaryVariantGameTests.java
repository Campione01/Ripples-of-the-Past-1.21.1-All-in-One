package rotp.addons.scarymonsters.gametest;

import java.util.LinkedHashMap;
import java.util.Map;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKinds;

/**
 * The coordinator's raptor_hybrid restyle (art v3, 2026-11-25): a raptor hybrid wears its source's clothes and skin -
 * villagers and traders, illagers, witches, zombies, piglins - and any other source the villager's; a kind without
 * variants has none. The variant is saved with the dinosaur.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryVariantGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 100;

    private ScaryVariantGameTests() {}

    @GameTest(template = "empty", batch = "scary_u_hybrid", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aRaptorHybridWearsItsSourcesLook(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "UHybrid");
            try {
                DinosaurKind hybrid = DinosaurKinds.get(false, DinosaurKinds.id("raptor_hybrid"));
                DinosaurKind raptor = DinosaurKinds.get(false, DinosaurKinds.id("velociraptor"));
                h.assertTrue(hybrid != null && raptor != null, "fixture: the kinds are not loaded");
                Map<EntityType<? extends Mob>, String> expected = new LinkedHashMap<>();
                expected.put(EntityType.VILLAGER, "villager");
                expected.put(EntityType.WANDERING_TRADER, "villager");
                expected.put(EntityType.PILLAGER, "illager");
                expected.put(EntityType.VINDICATOR, "illager");
                expected.put(EntityType.EVOKER, "illager");
                expected.put(EntityType.ILLUSIONER, "illager");
                expected.put(EntityType.WITCH, "witch");
                expected.put(EntityType.ZOMBIE, "zombie");
                expected.put(EntityType.ZOMBIE_VILLAGER, "zombie");
                expected.put(EntityType.HUSK, "zombie");
                expected.put(EntityType.DROWNED, "zombie");
                expected.put(EntityType.PIGLIN, "piglin");
                expected.put(EntityType.PIGLIN_BRUTE, "piglin");
                expected.put(EntityType.ZOMBIFIED_PIGLIN, "piglin");
                expected.put(EntityType.COW, "villager");
                int x = 0;
                for (Map.Entry<EntityType<? extends Mob>, String> entry : expected.entrySet()) {
                    Mob source = f.mob(entry.getKey(), f.at(-7.0D + 1.5D * (x % 10), 0.0D, 2.0D + 2.0D * (x / 10)));
                    x++;
                    ScaryMonstersService.convert(f.owner.getUUID(), source, hybrid);
                    ScaryDinosaurEntity dinosaur = f.dinosaurFrom(source);
                    h.assertTrue(entry.getValue().equals(dinosaur.getVariant()), "A raptor hybrid from "
                            + entry.getKey().getDescriptionId() + " wears " + dinosaur.getVariant() + ", not "
                            + entry.getValue());
                }
                Mob villager = f.mob(EntityType.VILLAGER, f.at(0.0D, 0.0D, -3.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), villager, raptor);
                ScaryDinosaurEntity plain = f.dinosaurFrom(villager);
                h.assertTrue(plain.getVariant().isEmpty(), "A kind without variants got one: " + plain.getVariant());

                Mob witch = f.mob(EntityType.WITCH, f.at(3.0D, 0.0D, -3.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), witch, hybrid);
                CompoundTag saved = new CompoundTag();
                f.dinosaurFrom(witch).saveWithoutId(saved);
                ScaryDinosaurEntity loaded = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
                h.assertTrue(loaded != null, "fixture: no dinosaur to load into");
                loaded.load(saved);
                h.assertTrue("witch".equals(loaded.getVariant()), "The variant was lost through a save: " + loaded.getVariant());
                LOGGER.info("R773_SCARY_U_HYBRID_PASS");
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }
}
