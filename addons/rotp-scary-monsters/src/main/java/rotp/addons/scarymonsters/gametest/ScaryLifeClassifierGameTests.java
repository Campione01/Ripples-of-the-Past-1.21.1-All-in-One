package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.attack.AttackBorn;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.core.api.creature.LifeformKindRules;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.entity.LifeClassifier.Verdict;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryLifeClassifierGameTests {
    private static final UUID PLAYER = new UUID(0L, 1L);
    private static final UUID SHOOTER = new UUID(0L, 2L);

    private ScaryLifeClassifierGameTests() {}

    @GameTest(template = "empty", batch = "scary_c11")
    public static void dinosaurLifeFollowsItsOwnOrigin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> failures = new ArrayList<>();
        checkBody(level, failures, ScaryMonstersAddon.DINOSAUR.get(), "velociraptor", "circuit_raptor");
        checkBody(level, failures, ScaryMonstersAddon.FLYING_DINOSAUR.get(), "pteranodon", "frame_ptero");
        checkBody(level, failures, ScaryMonstersAddon.AQUATIC_DINOSAUR.get(), "plesiosaurus", "boat_plesio");

        EntityType<ScaryDinosaurEntity> ground = ScaryMonstersAddon.DINOSAUR.get();
        ScaryDinosaurEntity dinosaur = dinosaur(level, ground, "circuit_raptor");
        expect(failures, "object kind without any source", dinosaur, Verdict.CONSTRUCT);
        dinosaur.setPlayerControlled(true);
        expect(failures, "player-controlled flag alone", dinosaur, Verdict.CONSTRUCT);
        dinosaur.setPlayerControlled(false);
        dinosaur.setObjectSource(ObjectSources.ITEM, new CompoundTag());
        dinosaur.setPossessedPlayerUuid(PLAYER);
        markAttackBorn(dinosaur);
        expect(failures, "possessed player in an object and attack-born body", dinosaur, Verdict.LIFE);
        dinosaur.setPossessedPlayerUuid(null);
        dinosaur.setSourceEntityNbt(snapshot(level, EntityType.COW));
        expect(failures, "saved cow in an object and attack-born body", dinosaur, Verdict.LIFE);
        dinosaur.setSourceEntityNbt(new CompoundTag());
        expect(failures, "empty source data", dinosaur, Verdict.CONSTRUCT);

        dinosaur = dinosaur(level, ground, "velociraptor");
        dinosaur.setObjectSource(ObjectSources.ENTITY, new CompoundTag());
        dinosaur.setSourceEntityNbt(snapshot(level, EntityType.MINECART));
        expect(failures, "living kind with a saved object entity", dinosaur, Verdict.CONSTRUCT);
        dinosaur.setSourceEntityNbt(snapshot(level, EntityType.ARMOR_STAND));
        expect(failures, "living kind with a saved armor stand", dinosaur, Verdict.CONSTRUCT);

        dinosaur = dinosaur(level, ground, "velociraptor");
        markAttackBorn(dinosaur);
        expect(failures, "attack-born state on a living kind", dinosaur, Verdict.CONSTRUCT);

        dinosaur = dinosaur(level, ground, "dart_raptor");
        expect(failures, "attack kind without saved attack state", dinosaur, Verdict.CONSTRUCT);

        dinosaur = dinosaur(level, ground, "circuit_raptor");
        dinosaur.setObjectSource(ObjectSources.ITEM, new CompoundTag());
        dinosaur.getPersistentData().putInt("jojo_ripples:ge_lifeform_born", 1);
        helper.assertTrue(!GECreatedLifeformEffect.hasBirthStamp(dinosaur), "Fixture has a partial GE birth stamp");
        expect(failures, "non-long GE birth stamp", dinosaur, Verdict.CONSTRUCT);
        // This is the serialized stamp written by the core when Gold Experience finishes a birth.
        dinosaur.getPersistentData().putLong("jojo_ripples:ge_lifeform_born", 1L);
        helper.assertTrue(GECreatedLifeformEffect.hasBirthStamp(dinosaur), "Fixture lacks the core's GE birth stamp");
        expect(failures, "Gold Experience birth on an object kind", dinosaur, Verdict.LIFE);

        helper.assertTrue(failures.isEmpty(), "C11 dinosaur classification: " +
                String.join(", ", failures.subList(0, Math.min(6, failures.size()))) +
                " (" + failures.size() + " mismatches)");
        helper.succeed();
    }

    private static void checkBody(ServerLevel level, List<String> failures,
            EntityType<? extends ScaryDinosaurEntity> type, String livingKind, String objectKind) {
        String id = EntityType.getKey(type).toString();
        if (!"7".equals(LifeClassifier.signs(type, level).decisiveRow())) {
            failures.add(id + " did not use row 7 (used " + LifeClassifier.signs(type, level).decisiveRow() + ")");
        }
        ScaryDinosaurEntity living = dinosaur(level, type, livingKind);
        expect(failures, id + " creature-derived", living, Verdict.LIFE);
        living.setObjectSource(ObjectSources.ITEM, new CompoundTag());
        expect(failures, id + " living kind with item source", living, Verdict.CONSTRUCT);
        ScaryDinosaurEntity item = dinosaur(level, type, objectKind);
        item.setObjectSource(ObjectSources.ITEM, new CompoundTag());
        expect(failures, id + " item-derived", item, Verdict.CONSTRUCT);

        var rule = LifeformKindRules.ruleFor(type);
        if (rule == null) {
            failures.add(id + " has no registered kind rule");
        } else if (!rule.recordable(dinosaur(level, type, livingKind))
                || rule.recordable(item) || !rule.listable(EntitySubtype.base(type))) {
            failures.add(id + " recordable/listable defaults changed");
        }
    }

    private static ScaryDinosaurEntity dinosaur(ServerLevel level, EntityType<? extends ScaryDinosaurEntity> type,
            String kindId) {
        var kind = Objects.requireNonNull(DinosaurKinds.get(false, ScaryMonstersAddon.id(kindId)), kindId);
        var dinosaur = Objects.requireNonNull(type.create(level), EntityType.getKey(type).toString());
        dinosaur.initialize(kind.sizes().contains(ScaryDinosaurType.MEDIUM)
                ? ScaryDinosaurType.MEDIUM : ScaryDinosaurType.SMALL, kind, 0, 0);
        return dinosaur;
    }

    private static CompoundTag snapshot(ServerLevel level, EntityType<?> type) {
        Entity source = Objects.requireNonNull(type.create(level), EntityType.getKey(type).toString());
        CompoundTag data = new CompoundTag();
        if (!source.saveAsPassenger(data)) {
            throw new IllegalStateException("Could not save " + EntityType.getKey(type) + " for C11");
        }
        return data;
    }

    private static void markAttackBorn(ScaryDinosaurEntity dinosaur) {
        CompoundTag data = new CompoundTag();
        data.putUUID("Shooter", SHOOTER);
        data.putLong("Expiry", Long.MAX_VALUE);
        data.putFloat("Damage", 1.0F);
        data.putInt("Strikes", 1);
        dinosaur.setAttackBorn(Objects.requireNonNull(AttackBorn.load(dinosaur, data)));
    }

    private static void expect(List<String> failures, String scenario, ScaryDinosaurEntity dinosaur, Verdict expected) {
        Verdict actual = LifeClassifier.of(dinosaur);
        if (actual != expected) {
            failures.add(scenario + " expected " + expected + " but got " + actual);
        }
    }
}
