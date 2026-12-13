package rotp.core.gametest;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.CatVariant;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformTier;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceVariantGameTests {
    private static final String BATCH = "ge_variants";

    private GoldExperienceVariantGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void geCreatesBlackCat(GameTestHelper helper) {
        press(helper, 410, EntityType.CAT, "minecraft:black", true,
                body -> body instanceof Cat cat && cat.isBaby() && cat.getVariant().is(CatVariant.BLACK));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void geCreatesBabyCowAtBaseCost(GameTestHelper helper) {
        press(helper, 411, EntityType.COW, null, true, body -> body instanceof Cow cow && cow.isBaby());
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void geCreatesRedSheep(GameTestHelper helper) {
        press(helper, 412, EntityType.SHEEP, "red", false,
                body -> body instanceof Sheep sheep && sheep.getColor() == DyeColor.RED);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void geCreatesDesertVillager(GameTestHelper helper) {
        var ge = JojoMod.resLoc("gold_experience");
        LifeformTier.register(ge, power -> new LifeformTier(36, 128, 1, 1, 1, 20, 0, 1, 1, true));
        try {
            press(helper, 413, EntityType.VILLAGER, "minecraft:desert", false,
                    body -> body instanceof Villager villager && villager.getVillagerData().getType() == VillagerType.DESERT
                            && villager.getVillagerData().getProfession() == VillagerProfession.NONE);
        }
        finally {
            LifeformTier.forget(ge);
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void geRefusesUnknownAppearance(GameTestHelper helper) {
        press(helper, 414, EntityType.CAT, "minecraft:desert", false, null);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void geRefusesUnsupportedBaby(GameTestHelper helper) {
        press(helper, 415, EntityType.BAT, null, true, null);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void geOffersRegisteredVariantHolder(GameTestHelper helper) {
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(GoldExperienceRosterFixtures.MARKED));
        press(helper, 416, type, "white_splotched", true,
                body -> body instanceof Rabbit rabbit && rabbit.isBaby() && rabbit.getVariant() == Rabbit.Variant.WHITE_SPLOTCHED);
    }

    private static void press(GameTestHelper helper, int lane, EntityType<?> type, @Nullable String appearance,
            boolean baby, @Nullable Predicate<Entity> expected) {
        var scene = CreatureScene.open(helper, lane);
        var owner = scene.player("VariantOwner", scene.at(0, 0));
        var power = scene.goldExperience(owner, false);
        power.setResolveLevel(4);
        owner.getAbilities().instabuild = false;
        var state = GoldExperienceLifeformState.get(owner);
        String kind = EntityType.getKey(type).toString();
        Entity seen = type.create(scene.level);
        state.learnLifeformsForEntity(seen, scene.level);
        seen.discard();
        state.setSelected(kind);
        helper.assertTrue(kind.equals(state.selectedLifeformId()), "Could not select " + kind);
        var options = state.variants(kind);
        if (kind.equals(GoldExperienceRosterFixtures.MARKED)) {
            var ids = options.appearances().stream().map(option -> option.id()).toList();
            helper.assertTrue(ids.size() == Rabbit.Variant.values().length && java.util.Arrays.stream(Rabbit.Variant.values())
                    .allMatch(value -> ids.contains(value.getSerializedName())), "Incomplete registered rabbit variants " + ids);
            helper.assertTrue(state.variants("minecraft:zombie").supportsBaby(), "A working non-ageable baby form is missing");
        }
        boolean listed = (!baby || options.supportsBaby()) && (appearance == null || options.appearances().stream()
                .anyMatch(option -> option.id().equals(appearance) && !option.displayName().getString().isBlank()));
        helper.assertTrue(listed == (expected != null), "Picker and Create disagree for " + kind);
        owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COBBLESTONE));
        var create = (GoldExperienceCreateLifeformAbility) power.getAbility("create_lifeform");
        FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var request = state.selectionRequest(kind, appearance, baby);
            helper.assertTrue(kind.equals(request.selectedLifeformId()), "The selection request lost the base kind");
            create.writeExtraInput(input, owner, true);
            create.onClick(scene.level, owner, input);
        }
        finally {
            input.release();
        }
        var made = scene.level.getEntitiesOfClass(GETransformationEntity.class, owner.getBoundingBox().inflate(8));
        scene.onClose(() -> made.forEach(Entity::discard));
        int spent = LifeformBudgets.of(power).used();
        if (expected == null) {
            helper.assertTrue(made.isEmpty() && !owner.getOffhandItem().isEmpty() && spent == 0
                    && owner.lastToldKey("jojo.message.action_condition.ge_lifeform_spawn"),
                    "Invalid variant must refuse without spending material or points for " + kind);
        }
        else {
            helper.assertTrue(made.size() == 1, "Expected one transformation for " + kind);
            Entity body = made.getFirst().getTransformationTarget();
            helper.assertTrue(body.getType() == type && expected.test(body), "Wrong appearance or age for " + kind);
            helper.assertTrue(spent == LifeformPoints.of(EntitySubtype.base(type), scene.level), "Wrong cost for " + kind);
            Entity restored = type.create(scene.level);
            restored.load(body.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
            helper.assertTrue(expected.test(restored), "Normal saving lost the variant for " + kind);
        }
        helper.succeed();
    }
}
