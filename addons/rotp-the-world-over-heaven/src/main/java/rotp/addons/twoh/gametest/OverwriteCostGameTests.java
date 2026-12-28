package rotp.addons.twoh.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.FormKind;
import rotp.addons.twoh.overwrite.OverwriteCost.IncomeFloors;
import rotp.addons.twoh.overwrite.OverwriteCost.IncomeKind;
import rotp.addons.twoh.overwrite.OverwriteCost.ItemRarity;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteCostGameTests {
    private static final OverwriteCost COST = OverwriteCost.DEFAULT;
    private static final IncomeFloors FLOORS = new IncomeFloors(12, 30, 200, 500);

    private OverwriteCostGameTests() {}

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void livingOverwritePrices(GameTestHelper helper) {
        double self = COST.livingFactor(LivingKind.STAND_USER, 20, true);
        double zombie = COST.livingFactor(LivingKind.MONSTER, 20, false);
        double player = COST.livingFactor(LivingKind.PLAYER, 20, false);
        double standUser = COST.livingFactor(LivingKind.STAND_USER, 20, false);
        double villager = COST.livingFactor(LivingKind.HUMANOID, 20, false);
        double golem = COST.livingFactor(LivingKind.OTHER, 100, false);
        quote(helper, "cleanse self", flat(1, self), 1);
        quote(helper, "heal 20 missing", COST.heal(0.5, 40, 0, 20, 1, 1), 10);
        quote(helper, "restore full", COST.restoreFull(0.5, 40, 0, 20, self, 1, 1), 15);
        equal(helper, "heal caps at the chosen amount", COST.heal(0.5, 5, 0, 20, 1, 1).souls(), 3);
        equal(helper, "heal caps at release health missing", COST.heal(0.5, 40, 17, 20, 1, 1).souls(), 2);
        equal(helper, "a point of health costs the same in a big body", COST.heal(0.5, 20, 280, 300, 1, 1).souls(), 10);
        quote(helper, "pull zombie", flat(5, zombie), 8);
        quote(helper, "harm zombie for 40", COST.harmLiving(LivingKind.MONSTER, 40, 20, 1, 1), 45);
        quote(helper, "harm player for 20", COST.harmLiving(LivingKind.PLAYER, 20, 20, 1, 1), 360);
        quote(helper, "harm wither for 20", COST.harmLiving(LivingKind.BOSS, 20, 300, 1, 1), 96);
        quote(helper, "his own life", COST.lifePrice(LivingKind.SELF, 80, 80, 1), 90);
        quote(helper, "recall Stand", flat(3, standUser), 18);
        quote(helper, "swap with a player", flat(7, player), 28);
        quote(helper, "negate field 8", COST.negateField(8, 1, 1), 50);
        quote(helper, "negate field 16", COST.negateField(16, 1, 1), 200);
        quote(helper, "negate self", COST.negateSelf(1, 1), 10);

        quote(helper, "night vision", flat(20, self), 20);
        quote(helper, "resistance I", flat(150, self), 150);
        quote(helper, "regeneration II", COST.price(100, 2, self, 1, false, 1, 1), 200);
        quote(helper, "strength II", COST.price(100, 2, self, 1, false, 1, 1), 200);
        quote(helper, "undying", flat(100, self), 100);
        quote(helper, "enrage zombie", flat(10, zombie), 15);
        quote(helper, "stop zombie", flat(50, zombie), 75);
        Price allyZombie = flat(75, zombie);
        quote(helper, "ally zombie", allyZombie, 113);
        quote(helper, "ally villager", flat(75, villager), 150);
        quote(helper, "ally golem", flat(75, golem), 150);
        equal(helper, "Over Heaven: three zombies", allyZombie.plus(allyZombie).plus(allyZombie).souls(), 338);
        equal(helper, "Over Heaven charge", COST.overHeavenRequiredTicks(), 60);
        quote(helper, "blind player", flat(20, player), 80);
        quote(helper, "slow player II", COST.price(10, 2, player, 1, false, 1, 1), 80);
        quote(helper, "pacify player", flat(25, player), 100);
        quote(helper, "forbid player break", flat(33, player), 132);
        quote(helper, "poison player", flat(42, player), 168);
        quote(helper, "wither player", COST.lifePrice(LivingKind.PLAYER, 20, 20, 1), 360);
        quote(helper, "forbid player move", flat(50, player), 200);
        quote(helper, "seal Stand ability", flat(25, standUser), 150);
        quote(helper, "anchor Stand user", flat(50, standUser), 300);
        quote(helper, "forbid Stand", flat(50, standUser), 300);
        quote(helper, "restore own truth", COST.restoreTruth(560), 0);
        equal(helper, "restore own minimum", COST.restoreTruth(1).souls(), 0);
        equal(helper, "configured restore factor", COST.restoreTruth(560, 0.5, 1, 1).souls(), 280);

        same(helper, "boss priority", OverwriteCost.livingKind(true, true, true, true, true), LivingKind.BOSS);
        same(helper, "Stand priority", OverwriteCost.livingKind(false, true, true, true, true), LivingKind.STAND_USER);
        same(helper, "humanoid priority", OverwriteCost.livingKind(false, false, false, true, true), LivingKind.HUMANOID);
        near(helper, "beneficial kind preserves mass", COST.livingFactor(LivingKind.BOSS, 300, true), 2);
        near(helper, "magnitude exponent", OverwriteCost.magnitudeFactor(-64, 16, 0.5), 2);
        equal(helper, "global and category multiplier", COST.price(8, 1, 1, 1, false, 1, 2 * 3).souls(), 48);
        equal(helper, "positive base minimum", COST.price(8, 0, 1, 1, false, 1, 0).souls(), 1);
        equal(helper, "free base stays free", COST.price(0, 1, 1, 1, false, 1, 3).souls(), 0);
        equal(helper, "saturating price", flat(Double.MAX_VALUE, 2).souls(), Long.MAX_VALUE);
        equal(helper, "saturating assignment sum", OverwriteCost.sumAssignmentSouls(Long.MAX_VALUE - 1, 2), Long.MAX_VALUE);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void eraseAndRevivePrices(GameTestHelper helper) {
        quote(helper, "erase arrow or item entity", COST.eraseEntity(1), 10);
        quote(helper, "erase held stack", COST.eraseItemStack(1), 5);
        quote(helper, "erase stone", COST.eraseBlock(1.5, 1, false, 1), 4);
        quote(helper, "erase obsidian", COST.eraseBlock(50, 1, false, 1), 52);
        quote(helper, "erase stone cube", COST.eraseBlock(1.5, 125, true, 1), 547);
        quote(helper, "erase chicken", COST.eraseLiving(LivingKind.OTHER, 4, 4, 1), 120);
        quote(helper, "erase full zombie", COST.eraseLiving(LivingKind.MONSTER, 20, 20, 1), 120);
        quote(helper, "erase 40 percent zombie", COST.eraseLiving(LivingKind.MONSTER, 8, 20, 1), 120);
        quote(helper, "erase villager", COST.eraseLiving(LivingKind.HUMANOID, 20, 20, 1), 120);
        quote(helper, "erase full player", COST.eraseLiving(LivingKind.PLAYER, 20, 20, 1), 720);
        quote(helper, "erase half health player", COST.eraseLiving(LivingKind.PLAYER, 10, 20, 1), 450);
        quote(helper, "erase full Stand user", COST.eraseLiving(LivingKind.STAND_USER, 20, 20, 1), 1080);
        quote(helper, "erase 30 percent Stand user", COST.eraseLiving(LivingKind.STAND_USER, 6, 20, 1), 514);
        quote(helper, "erase full wither", COST.eraseLiving(LivingKind.BOSS, 300, 300, 1), 2880);
        quote(helper, "erase quarter health wither", COST.eraseLiving(LivingKind.BOSS, 75, 300, 1), 1260);

        quote(helper, "revive zombie", COST.revive(LivingKind.MONSTER, 20, false, 1), 45);
        quote(helper, "revive villager", COST.revive(LivingKind.HUMANOID, 20, false, 1), 60);
        quote(helper, "revive iron golem", COST.revive(LivingKind.OTHER, 100, false, 1), 60);
        quote(helper, "revive own cat", COST.revive(LivingKind.OTHER, 10, true, 1), 22);
        quote(helper, "revive own maid", COST.revive(LivingKind.HUMANOID, 20, true, 1), 30);
        quote(helper, "revive own wolf", COST.revive(LivingKind.OTHER, 40, true, 1), 43);
        quote(helper, "revive player", COST.revive(LivingKind.PLAYER, 20, false, 1), 360);
        quote(helper, "revive Stand user", COST.revive(LivingKind.STAND_USER, 20, false, 1), 540);
        quote(helper, "revive wither", COST.revive(LivingKind.BOSS, 300, false, 1), 1440);
        quote(helper, "revive boss follower", COST.revive(LivingKind.BOSS, 300, true, 1), 1440);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void livingEraseCostsTwoLivesAndFloorsEachTarget(GameTestHelper helper) {
        // At 3x configured cost, round 166.5 to 167 before doubling. This stays above the floor.
        quote(helper, "rounded villager", COST.eraseLiving(LivingKind.HUMANOID, 18, 20, 3), 334);
        equal(helper, "configured multiplier", COST.eraseLiving(LivingKind.MONSTER, 20, 20, 4).souls(), 360);
        equal(helper, "minimum per target", COST.eraseLiving(LivingKind.OTHER, 4, 4, 1)
                .plus(COST.eraseLiving(LivingKind.MONSTER, 1, 20, 1)).souls(), 240);
        equal(helper, "saturating direct erasure", COST.eraseLiving(LivingKind.BOSS, 300, 300, Double.MAX_VALUE).souls(),
                Long.MAX_VALUE);
        near(helper, "conversion retains fractional source", COST.lifePrice(LivingKind.HUMANOID, 18, 20, 1).rawSouls(), 55.5);
        near(helper, "infusion takes the realm factor its data allows", COST.infuseLiving(LivingKind.HUMANOID, 18, 20, 0.1, 1).rawSouls(), 5.55);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void aShortWriteCostsLessAndAnotherOneIsNeverUnderHalf(GameTestHelper helper) {
        near(helper, "his own minute", OverwriteCost.timeFactor(60 * 20, false), 0.25);
        near(helper, "his own five minutes", OverwriteCost.timeFactor(300 * 20, false), 0.5);
        near(helper, "his own ten minutes", OverwriteCost.timeFactor(600 * 20, false), 0.75);
        near(helper, "his own last second under an hour", OverwriteCost.timeFactor(3599 * 20, false), 0.75);
        near(helper, "his own hour", OverwriteCost.timeFactor(3600 * 20, false), 1);
        near(helper, "another one's week", OverwriteCost.timeFactor(7 * 24 * 3600 * 20, true), 1);
        near(helper, "his own until restored", OverwriteCost.timeFactor(0, false), 1);
        near(helper, "another one's minute", OverwriteCost.timeFactor(60 * 20, true), 0.5);
        near(helper, "another one's ten minutes", OverwriteCost.timeFactor(600 * 20, true), 0.75);
        near(helper, "another one's until restored", OverwriteCost.timeFactor(0, true), 1);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void sendingAwayNeverCostsMoreThanErasingUntilItKills(GameTestHelper helper) {
        equal(helper, "zombie nearby", COST.banishLiving(20, 1, LivingKind.MONSTER, 20, 20, false, 1, 1).souls(), 30);
        equal(helper, "wither nearby", COST.banishLiving(20, 1, LivingKind.BOSS, 300, 300, false, 1, 1).souls(), 320);
        equal(helper, "player at the farthest", COST.banishLiving(20, 8, LivingKind.PLAYER, 20, 20, false, 1, 1).souls(), 640);
        equal(helper, "a zombie across the farthest way", COST.banishLiving(20, 16, LivingKind.MONSTER, 20, 20, false, 1, 1).souls(), 120);
        equal(helper, "player into the air", COST.banishLiving(20, 1, LivingKind.PLAYER, 20, 20, true, 1, 1).souls(), 440);
        equal(helper, "wither into the air", COST.banishLiving(20, 1, LivingKind.BOSS, 300, 300, true, 1, 1).souls(), 1760);
        equal(helper, "the life in his own Heaven", COST.banishLiving(20, 1, LivingKind.PLAYER, 20, 20, true, 0.1, 1).souls(), 368);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void formAndScarcityPrices(GameTestHelper helper) {
        FormKind matter = FormKind.MATTER;
        FormKind item = FormKind.ITEM;
        FormKind life = FormKind.LIFE;
        double cow = COST.entityScarcity(10, true, false);
        double zombie = COST.entityScarcity(20, true, false);
        double villager = COST.entityScarcity(20, false, false);
        double golem = COST.entityScarcity(100, false, false);
        double wither = COST.entityScarcity(300, false, true);
        double warden = COST.entityScarcity(500, false, true);
        near(helper, "cow scarcity", cow, 1.224744871391589);
        near(helper, "zombie scarcity", zombie, 1.414213562373095);
        near(helper, "villager scarcity", villager, 5.656854249492381);
        near(helper, "golem scarcity", golem, 9.797958971132712);
        near(helper, "wither scarcity", wither, 400);
        near(helper, "warden scarcity", warden, 509.9019513592785);
        near(helper, "familiar ore", COST.oreScarcity(4), 3);
        near(helper, "abundant ore floor", COST.oreScarcity(100), 2);
        near(helper, "rare ore cap", COST.oreScarcity(0.001), 300);
        near(helper, "rare loot cap", COST.lootScarcity(0.001, 1), 500);
        near(helper, "boss loot cap", COST.lootScarcity(0.2, wither), 1000);
        near(helper, "intrinsic rarity and hardness", COST.intrinsicScarcity(ItemRarity.RARE, 10, true, true), 12);
        near(helper, "unobtainable item penalty", COST.intrinsicScarcity(ItemRarity.EPIC, 0, false, false), 800);
        near(helper, "unobtainable block cap", COST.intrinsicScarcity(ItemRarity.COMMON, -1, true, false), 1000);
        near(helper, "block without item", COST.blockWithoutItemScarcity(), 3);
        near(helper, "object without matching item", COST.objectScarcity(), 5);

        quote(helper, "stone to dirt", creation(matter, matter, 1, 1, 1, false), 4);
        quote(helper, "air to water", creation(FormKind.VOID, matter, 1, 1, 1, false), 8);
        quote(helper, "air to lava", creation(FormKind.VOID, matter, 6, 1, 1, false), 48);
        quote(helper, "stone to fire", creation(matter, matter, 2, 1, 1, false), 8);
        quote(helper, "stone to obsidian", creation(matter, matter, 6, 1, 1, false), 24);
        quote(helper, "stone to TNT", creation(matter, matter, 19, 1, 1, false), 76);
        quote(helper, "stone to iron block", creation(matter, matter, 72, 1, 1, false), 288);
        quote(helper, "stone cube to glass", creation(matter, matter, 1, 125, 1, true), 625);
        quote(helper, "stone to diamond block", creation(matter, matter, 360, 1, 1, false), 1440);
        quote(helper, "held item to diamond", creation(item, item, 40, 1, 1, false), 160);
        quote(helper, "held stack to diamonds", creation(item, item, 40, 64, 1, false), 10240);
        quote(helper, "held item to totem", creation(item, item, 150, 1, 1, false), 600);
        quote(helper, "held item to netherite ingot", creation(item, item, 288, 1, 1, false), 1152);
        quote(helper, "held item to nether star", creation(item, item, 600, 1, 1, false), 2400);

        double cowFactor = COST.livingFactor(LivingKind.OTHER, 10, false);
        double zombieFactor = COST.livingFactor(LivingKind.MONSTER, 20, false);
        double villagerFactor = COST.livingFactor(LivingKind.HUMANOID, 20, false);
        double golemFactor = COST.livingFactor(LivingKind.OTHER, 100, false);
        double witherFactor = COST.livingFactor(LivingKind.BOSS, 300, false);
        double wardenFactor = COST.livingFactor(LivingKind.BOSS, 500, false);
        quote(helper, "stone to cow", creation(matter, life, cow, 1, cowFactor, false), 15);
        quote(helper, "stone to zombie", creation(matter, life, zombie, 1, zombieFactor, false), 26);
        quote(helper, "stone to villager", creation(matter, life, villager, 1, villagerFactor, false), 136);
        quote(helper, "stone to golem", creation(matter, life, golem, 1, golemFactor, false), 236);
        quote(helper, "stone to wither", creation(matter, life, wither, 1, witherFactor, false), 76800);
        quote(helper, "stone to warden", creation(matter, life, warden, 1, wardenFactor, false), 97902);

        Price fullZombie = COST.lifePrice(LivingKind.MONSTER, 20, 20, 1);
        Price hurtZombie = COST.lifePrice(LivingKind.MONSTER, 8, 20, 1);
        Price wholePlayer = COST.lifePrice(LivingKind.PLAYER, 20, 20, 1);
        quote(helper, "full zombie to cow", COST.form(life, life, cow, 1, cowFactor, false, fullZombie, 1, 1).total(), 50);
        quote(helper, "hurt zombie to cow", COST.form(life, life, cow, 1, cowFactor, false, hurtZombie, 1, 1).total(), 30);
        quote(helper, "zombie to diamond block", COST.form(life, matter, 360, 1, 1, false, fullZombie, 1, 1).total(), 4365);
        quote(helper, "player to stone", COST.form(life, matter, 1, 1, 1, false, wholePlayer, 1, 1).total(), 372);
        near(helper, "matter to item span", COST.formSpan(matter, item), 1.5);
        near(helper, "object to item span", COST.formSpan(FormKind.OBJECT, item), 2);
        near(helper, "air to living span", COST.formSpan(FormKind.VOID, life), 3);
        for (FormKind source : FormKind.values()) {
            for (FormKind result : FormKind.values()) {
                near(helper, "form span symmetry", COST.formSpan(source, result), COST.formSpan(result, source));
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void blockAndItemPrices(GameTestHelper helper) {
        double stone = COST.blockFactor(1.5);
        near(helper, "block hardness floor", COST.blockFactor(-1), 0.5);
        near(helper, "block hardness cap", COST.blockFactor(250), 13);
        quote(helper, "one unbreakable stone", COST.price(3, 1, stone, 1, false, 1, 1), 3);
        quote(helper, "75 unbreakable stone", COST.price(3, 1, stone, 75, true, 1, 1), 247);
        quote(helper, "lock chest", flat(80, 1), 80);
        quote(helper, "common item unbreakable", COST.unbreakableItem(ItemRarity.COMMON, 1), 250);
        quote(helper, "repair 1000 durability", COST.repairItem(ItemRarity.COMMON, 1000, 1), 25);
        quote(helper, "rare item uncurse", COST.uncurseItem(ItemRarity.RARE, 1), 50);
        enchant(helper, "sharpness I", 10, 1, false, 8);
        enchant(helper, "sharpness V", 10, 5, false, 200);
        enchant(helper, "sharpness X", 10, 10, false, 800);
        enchant(helper, "sharpness 20", 10, 20, false, 3200);
        enchant(helper, "sharpness 255", 10, 255, false, 520200);
        enchant(helper, "unbreaking III", 5, 3, false, 144);
        enchant(helper, "fortune III", 2, 3, false, 360);
        enchant(helper, "silk touch", 1, 1, false, 80);
        enchant(helper, "mending", 2, 1, true, 120);
        near(helper, "curse scarcity", COST.enchantmentScarcity(10, false, true), 0.5);
        quote(helper, "remove enchantment", COST.enchantItem(ItemRarity.EPIC, 20, 0, 1), 80);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void realmAndWorldPrices(GameTestHelper helper) {
        double event = OverwriteCost.realmFactor(RealmPrice.EVENT, true, true, false, 0.1);
        double bound = OverwriteCost.realmFactor(RealmPrice.BOUND, true, true, false, 0.1);
        double permanent = OverwriteCost.realmFactor(RealmPrice.BOUND, true, true, true, 0.1);
        near(helper, "(event) permanent preference leaves event pricing", OverwriteCost.realmFactor(RealmPrice.EVENT, true, true, true, 0.1), 0.1);
        near(helper, "another owner's realm", OverwriteCost.realmFactor(RealmPrice.BOUND, false, true, false, 0.1), 1);
        near(helper, "target outside", OverwriteCost.realmFactor(RealmPrice.BOUND, true, false, false, 0.1), 1);
        near(helper, "no discount", OverwriteCost.realmFactor(RealmPrice.NONE, true, true, false, 0.1), 1);
        near(helper, "realm factor one", OverwriteCost.realmFactor(RealmPrice.BOUND, true, true, false, 1), 1);
        quote(helper, "realm swap", COST.price(7, 1, 4, 1, false, event, 1), 3);
        quote(helper, "realm heal", COST.heal(0.5, 20, 0, 20, event, 1), 1);
        quote(helper, "realm restore own truth", COST.restoreTruth(560, event, 1), 0);
        quote(helper, "realm blind", COST.price(20, 1, 4, 1, false, bound, 1), 8);
        quote(helper, "realm forbid Stand", COST.price(50, 1, 6, 1, false, bound, 1), 30);
        Price ally = COST.price(75, 1, 1.5, 1, false, bound, 1);
        quote(helper, "realm ally zombie", ally, 12);
        equal(helper, "realm Over Heaven rounds after three targets", ally.plus(ally).plus(ally).souls(), 34);
        quote(helper, "realm bound", COST.price(25, 4, 1, 1, false, bound, 1), 10);
        quote(helper, "realm permanent", COST.price(25, 4, 1, 1, false, permanent, 1), 100);
        quote(helper, "realm erase full player", COST.eraseLiving(LivingKind.PLAYER, 20, 20, 1), 720);
        quote(helper, "realm revive zombie", COST.revive(LivingKind.MONSTER, 20, false, 1), 45);
        quote(helper, "realm drop to zombie", COST.form(FormKind.ITEM, FormKind.LIFE, COST.entityScarcity(20, true, false),
                1, 1.5, false, Price.FREE, bound, 1).total(), 3);
        quote(helper, "realm drop to wither", COST.form(FormKind.ITEM, FormKind.LIFE, 400,
                1, 16, false, Price.FREE, bound, 1).total(), 7680);
        quote(helper, "realm drop to diamond", COST.form(FormKind.ITEM, FormKind.ITEM, 40,
                1, 1, false, Price.FREE, bound, 1).total(), 160);
        var cow = COST.form(FormKind.LIFE, FormKind.LIFE, COST.entityScarcity(10, true, false), 1, 0.707,
                false, COST.lifePrice(LivingKind.MONSTER, 20, 20, 1), bound, 1);
        equal(helper, "realm cow creation rounds once with its erase", cow.erase().souls(), 45);
        near(helper, "realm cow creation debt", cow.creation().rawSouls(), 0.4898979485566356);
        quote(helper, "realm zombie to cow", cow.total(), 46);
        near(helper, "negate attacks opening", COST.negateAttacksOpening(1, 1), 5);
        near(helper, "negate attacks per second", COST.negateAttacksPerSecond(1, 1), 1);
        near(helper, "negate Stand attack fee", COST.negateAttacksHit(7, true, 1, 1), 36);
        near(helper, "realm process carries its fraction", COST.negateAttacksPerSecond(bound, 1), 0.1);
        near(helper, "realm caster's process fee", COST.negateAttacksHit(7, false, bound, 1), 2.4);

        world(helper, 16, 750, 15, 0.125, 465);
        world(helper, 32, 3000, 60, 0.5, 1860);
        world(helper, 64, 12000, 240, 2, 7440);
        world(helper, 128, 48000, 960, 8, 29760);
        double dimension = COST.dimensionScopeFactor();
        equal(helper, "dimension inscription", COST.worldInscribed(300, dimension, 1).souls(), 120000);
        equal(helper, "dimension opening", COST.worldHeld(300, dimension, 1).opening().souls(), 2400);
        near(helper, "dimension per second", COST.worldHeld(300, dimension, 1).perSecond(), 20);
        equal(helper, "universe three", COST.worldInscribed(300, COST.universeScopeFactor(3), 1).souls(), 180000);
        equal(helper, "universe four", COST.worldInscribed(300, COST.universeScopeFactor(4), 1).souls(), 240000);
        equal(helper, "universe five", COST.worldInscribed(300, COST.universeScopeFactor(5), 1).souls(), 300000);
        equal(helper, "universe five with base seven", COST.worldInscribed(7, COST.universeScopeFactor(5), 1).souls(), 7000);
        equal(helper, "universe three opening with base one", COST.worldHeld(1, COST.universeScopeFactor(3), 1).opening().souls(), 12);
        equal(helper, "universe four opening", COST.worldHeld(300, COST.universeScopeFactor(4), 1).opening().souls(), 4800);
        near(helper, "universe four per second", COST.worldHeld(300, COST.universeScopeFactor(4), 1).perSecond(), 40);
        equal(helper, "inscribe no_block_break", COST.worldInscribed(400, COST.areaScopeFactor(32), 1).souls(), 4000);
        equal(helper, "inscribe sanctuary", COST.worldInscribed(1500, COST.areaScopeFactor(16), 1).souls(), 3750);
        equal(helper, "inscribe weather_hold", COST.worldInscribed(120, dimension, 1).souls(), 48000);
        equal(helper, "held weather_hold", COST.worldHeld(120, dimension, 1).opening().souls(), 960);
        equal(helper, "realm no_projectile_damage", COST.worldRealm(350, bound, 1).souls(), 35);
        equal(helper, "realm sanctuary", COST.worldRealm(1500, bound, 1).souls(), 150);
        equal(helper, "world restore truth", COST.restoreTruth(3000).souls(), 0);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_cost")
    public static void soulIncomeWorkedValues(GameTestHelper helper) {
        income(helper, IncomeKind.OTHER, 4, 0, 0, 1);
        income(helper, IncomeKind.OTHER, 10, 0, 0, 1);
        income(helper, IncomeKind.MONSTER, 20, 2, 3, 14);
        income(helper, IncomeKind.MONSTER, 20, 0, 0, 12);
        income(helper, IncomeKind.MONSTER, 20, 0, 2, 13);
        income(helper, IncomeKind.MONSTER, 40, 0, 7, 20);
        income(helper, IncomeKind.MONSTER, 100, 0, 12, 35);
        income(helper, IncomeKind.MONSTER, 400, 10, 20, 101);
        income(helper, IncomeKind.HUMANOID, 20, 0, 0, 16);
        income(helper, IncomeKind.SINNER, 24, 0, 0, 26);
        income(helper, IncomeKind.SINNER, 26, 0, 0, 27);
        income(helper, IncomeKind.SINNER, 24, 0, 5, 30);
        income(helper, IncomeKind.SINNER, 24, 0, 13, 35);
        income(helper, IncomeKind.CONSTRUCT, 100, 0, 15, 0);
        income(helper, IncomeKind.PLAYER, 20, 0, 1, 31);
        income(helper, IncomeKind.PLAYER, 20, 20, 8, 54);
        income(helper, IncomeKind.PLAYER, 40, 20, 10, 80);
        standIncome(helper, IncomeKind.STAND_USER, 20, 0, 1, 10, 0, 226);
        standIncome(helper, IncomeKind.STAND_USER, 1, 0, 0, 10, 0, 220);
        standIncome(helper, IncomeKind.STAND_USER, 20, 0, 1, 21, 2, 372);
        standIncome(helper, IncomeKind.STAND_USER, 20, 20, 8, 35, 4, 972);
        standIncome(helper, IncomeKind.STAND_USER, 40, 0, 7, 21, 0, 402);
        income(helper, IncomeKind.BOSS, 10, 0, 0, 500);
        income(helper, IncomeKind.BOSS, 80, 0, 8, 1200);
        income(helper, IncomeKind.BOSS, 200, 0, 0, 1581);
        income(helper, IncomeKind.BOSS, 300, 4, 0, 2130);
        income(helper, IncomeKind.BOSS, 500, 0, 30, 4375);
        income(helper, IncomeKind.BOSS, 2000, 20, 50, 16875);
        standIncome(helper, IncomeKind.BOSS, 300, 0, 0, 30, 0, 2517);
        same(helper, "boss income kind wins", OverwriteCost.incomeKind(true, true, true, true, true, true, true), IncomeKind.BOSS);
        same(helper, "Stand user precedes player", OverwriteCost.incomeKind(false, true, true, true, true, true, true), IncomeKind.STAND_USER);
        same(helper, "sinner precedes monster", OverwriteCost.incomeKind(false, false, false, true, false, false, true), IncomeKind.SINNER);
        same(helper, "construct precedes other mobs", OverwriteCost.incomeKind(false, false, false, false, true, true, true), IncomeKind.CONSTRUCT);
        equal(helper, "configured monster floor", COST.soulIncome(IncomeKind.MONSTER, 10, 0, 0, false, 0, 0,
                new IncomeFloors(19, 30, 200, 500)), 19);
        equal(helper, "non-Stand ignores Stand stats", COST.soulIncome(IncomeKind.MONSTER, 20, 2, 3, false, 100, 4, FLOORS), 14);
        equal(helper, "uncapped health strength", COST.soulIncome(IncomeKind.BOSS, 200000, 20, 50, false, 0, 0, FLOORS), 168750);
        equal(helper, "saturating income", COST.soulIncome(IncomeKind.BOSS, Double.MAX_VALUE, 20, 50, false, 0, 0, FLOORS), Long.MAX_VALUE);
        equal(helper, "harm kill has no erase cap", COST.creditedIncome(3, true, false, 1), 5);
        equal(helper, "a bonus never passes the largest balance", COST.creditedIncome(Long.MAX_VALUE, true, false, 1), Long.MAX_VALUE);
        equal(helper, "realm-bound yields zero", COST.creditedIncome(2130, true, true, 5), 0);
        helper.succeed();
    }

    private static Price flat(double base, double target) {
        return COST.price(base, 1, target, 1, false, 1, 1);
    }

    private static Price creation(FormKind source, FormKind result, double scarcity, int units,
            double resultFactor, boolean multiBlock) {
        return COST.form(source, result, scarcity, units, resultFactor, multiBlock, Price.FREE, 1, 1).total();
    }

    private static void enchant(GameTestHelper helper, String name, int weight, int level, boolean treasure,
            long souls) {
        double scarcity = COST.enchantmentScarcity(weight, treasure, false);
        quote(helper, name, COST.enchantItem(ItemRarity.COMMON, scarcity, level, 1), souls);
    }

    private static void world(GameTestHelper helper, int radius, long inscribed, long opening, double rate, long hour) {
        double scope = COST.areaScopeFactor(radius);
        var held = COST.worldHeld(300, scope, 1);
        equal(helper, "inscribe radius " + radius, COST.worldInscribed(300, scope, 1).souls(), inscribed);
        equal(helper, "hold opening radius " + radius, held.opening().souls(), opening);
        near(helper, "hold rate radius " + radius, held.perSecond(), rate);
        near(helper, "hold one hour radius " + radius, held.opening().souls() + 3600 * held.perSecond(), hour);
    }

    private static void income(GameTestHelper helper, IncomeKind kind, double health, double armor, double damage, long expected) {
        long actual = COST.soulIncome(kind, health, armor, damage, false, 0, 0, FLOORS);
        equal(helper, kind + " " + health + "/" + armor + "/" + damage, actual, expected);
    }

    private static void standIncome(GameTestHelper helper, IncomeKind kind, double health, double armor, double damage,
            double power, int resolve, long expected) {
        long actual = COST.soulIncome(kind, health, armor, damage, true, power, resolve, FLOORS);
        equal(helper, kind + " with Stand power " + power + " and resolve " + resolve, actual, expected);
    }

    private static void quote(GameTestHelper helper, String name, Price price, long souls) {
        equal(helper, name + " souls", price.souls(), souls);
    }

    private static void equal(GameTestHelper helper, String name, long actual, long expected) {
        helper.assertTrue(actual == expected, name + " expected " + expected + ", got " + actual);
    }

    private static void near(GameTestHelper helper, String name, double actual, double expected) {
        helper.assertTrue(Math.abs(actual - expected) < 1e-8, name + " expected " + expected + ", got " + actual);
    }

    private static void same(GameTestHelper helper, String name, Enum<?> actual, Enum<?> expected) {
        helper.assertTrue(actual == expected, name + " expected " + expected + ", got " + actual);
    }
}
