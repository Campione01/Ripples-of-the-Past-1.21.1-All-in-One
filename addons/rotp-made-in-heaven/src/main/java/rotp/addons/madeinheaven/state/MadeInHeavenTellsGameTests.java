package rotp.addons.madeinheaven.state;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.CatVariant;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.TropicalFish;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.Markings;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.api.UniverseEvent;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;

/**
 * The tells of a new universe on the server (DESIGN E.1 and E.3): every re-rolled animal takes exactly the look the
 * rules draw for it, through the cut's event and at a later load, once per universe; what must never change does not;
 * and the dopamine mark reaches the viewers and ends with its universe. Each test works inside one callback on mobs it
 * made itself (not through GameTestHelper.spawn, which marks them persistent) and leaves no universe behind.
 */
@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class MadeInHeavenTellsGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;
    private static final int EACH = 6;

    private MadeInHeavenTellsGameTests() {}

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihTellsReroll", timeoutTicks = 40)
    public static void everyPickedAnimalTakesTheLookItsRulesDrawAtTheCut(GameTestHelper helper) {
        List<Entity> made = new ArrayList<>();
        MinecraftServer server = helper.getLevel().getServer();
        UniverseSavedData data = UniverseSavedData.get(server);
        data.wipe();
        MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withRerollShare(1.0D));
        try {
            List<Mob> mobs = new ArrayList<>();
            for (EntityType<? extends Mob> type : List.<EntityType<? extends Mob>>of(EntityType.CAT, EntityType.HORSE,
                    EntityType.LLAMA, EntityType.PARROT, EntityType.RABBIT, EntityType.AXOLOTL, EntityType.SHEEP,
                    EntityType.PANDA, EntityType.TROPICAL_FISH)) {
                for (int i = 0; i < EACH; i++) {
                    Vec3 at = new Vec3(1.5D + i, 2.0D, 1.5D + mobs.size() % 6);
                    mobs.add(i < 2 ? summoned(helper, type, at, made) : mob(helper, type, at, made));
                }
            }
            List<Holder<CatVariant>> cats = NatureRerollService.catVariants();
            helper.assertTrue(!cats.isEmpty(), "Setup: the cats' default_spawns tag is empty");
            List<RerollRules.Look> expected = new ArrayList<>();
            List<String> before = new ArrayList<>();
            for (Mob mob : mobs) {
                RerollRules.Kind kind = NatureRerollService.kindOf(mob);
                helper.assertTrue(kind != null && NatureRerollService.guard(mob).allows()
                                && !mob.getPersistentData().contains(NatureRerollService.STAMP),
                        "Setup: a wild, unmarked " + mob.getType() + (mob.isNoAi() ? " (NoAI)" : ""));
                expected.add(RerollRules.draw(kind, RerollRules.seed(mob.getUUID(), 1),
                        NatureRerollService.currentLook(mob, cats), NatureRerollService.rabbitBiome(mob), cats.size()));
                before.add(describe(mob));
            }

            NeoForge.EVENT_BUS.post(new UniverseEvent.Cut(server, 1, 1L));

            int markingsChanged = 0;
            for (int i = 0; i < mobs.size(); i++) {
                Mob mob = mobs.get(i);
                RerollRules.Look look = expected.get(i);
                helper.assertTrue(mob.getPersistentData().getInt(NatureRerollService.STAMP) == 1,
                        "The cut stamps every mob it reached with the new epoch: " + mob.getType());
                helper.assertTrue(look != null, "Every wild mob of a rerollable type gets a look: " + mob.getType());
                String got = describe(mob);
                String want = describe(mob, look, cats);
                helper.assertTrue(got.equals(want), mob.getType() + " took " + got + ", its rules drew " + want);
                helper.assertTrue(!got.equals(before.get(i)), "A picked " + mob.getType() + (i % EACH < 2
                        ? " summoned with NoAI" : " with NoAI") + " takes another look than its own, kept " + got);
                if (mob instanceof Horse horse && horse.getMarkings() != Markings.NONE) {
                    markingsChanged++;
                }
                if (mob instanceof Panda panda) {
                    double health = panda.getAttribute(Attributes.MAX_HEALTH).getBaseValue();
                    helper.assertTrue(health == (panda.isWeak() ? 10.0D : 20.0D) && panda.getHealth() <= health,
                            "A re-rolled panda's health follows its genes: " + health + " weak " + panda.isWeak());
                }
            }
            helper.assertTrue(markingsChanged > 0, "Horses take new markings as well as new coats");
            for (Mob mob : mobs) {
                String once = describe(mob);
                helper.assertTrue(!NatureRerollService.visit(mob, 1, 1.0D) && describe(mob).equals(once),
                        "A mob is decided once per universe: " + mob.getType());
            }
        }
        finally {
            made.forEach(Entity::discard);
            MadeInHeavenServerConfig.overrideUniverse(null);
            data.wipe();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihTellsGuard", timeoutTicks = 40)
    public static void tameNamedLeashedBucketRidingRareAndDyedAnimalsNeverChange(GameTestHelper helper) {
        List<Entity> made = new ArrayList<>();
        try {
            Cat tame = mob(helper, EntityType.CAT, new Vec3(1.5D, 2.0D, 1.5D), made);
            tame.setTame(true, false);
            tame.setOwnerUUID(UUID.randomUUID());
            Sheep named = mob(helper, EntityType.SHEEP, new Vec3(2.5D, 2.0D, 1.5D), made);
            named.setCustomName(Component.literal("Dolly"));
            Llama leashed = mob(helper, EntityType.LLAMA, new Vec3(3.5D, 2.0D, 1.5D), made);
            Pig holder = mob(helper, EntityType.PIG, new Vec3(3.5D, 2.0D, 3.5D), made);
            leashed.setLeashedTo(holder, false);
            Axolotl bucket = mob(helper, EntityType.AXOLOTL, new Vec3(4.5D, 2.0D, 1.5D), made);
            bucket.setFromBucket(true);
            Parrot persistent = mob(helper, EntityType.PARROT, new Vec3(5.5D, 2.0D, 1.5D), made);
            persistent.setPersistenceRequired();
            Horse ridden = mob(helper, EntityType.HORSE, new Vec3(1.5D, 2.0D, 4.5D), made);
            Rabbit rider = mob(helper, EntityType.RABBIT, new Vec3(1.5D, 2.0D, 4.5D), made);
            helper.assertTrue(rider.startRiding(ridden, true), "Setup: the rabbit rides the horse");
            Horse tamedHorse = mob(helper, EntityType.HORSE, new Vec3(2.5D, 2.0D, 4.5D), made);
            tamedHorse.setTamed(true);
            Axolotl blue = mob(helper, EntityType.AXOLOTL, new Vec3(3.5D, 2.0D, 4.5D), made);
            blue.setVariant(Axolotl.Variant.BLUE);
            Rabbit killer = mob(helper, EntityType.RABBIT, new Vec3(4.5D, 2.0D, 4.5D), made);
            killer.setVariant(Rabbit.Variant.EVIL);
            killer.setCustomName(null);
            Sheep dyed = mob(helper, EntityType.SHEEP, new Vec3(5.5D, 2.0D, 4.5D), made);
            dyed.setColor(DyeColor.BLUE);
            Wolf wolf = mob(helper, EntityType.WOLF, new Vec3(6.5D, 2.0D, 4.5D), made);
            List<Mob> kept = List.of(tame, named, leashed, bucket, persistent, ridden, rider, tamedHorse, blue, killer,
                    dyed, wolf);
            List<String> before = new ArrayList<>();
            for (Mob mob : kept) {
                before.add(describe(mob));
            }
            for (int i = 0; i < kept.size(); i++) {
                Mob mob = kept.get(i);
                helper.assertTrue(!NatureRerollService.visit(mob, 1, 1.0D) && describe(mob).equals(before.get(i)),
                        mob.getType() + " must keep its look: " + before.get(i) + " -> " + describe(mob));
            }
        }
        finally {
            made.forEach(Entity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihTellsLoad", timeoutTicks = 40)
    public static void anAnimalLoadedAfterTheCutChangesOnceAndOneBornAfterItNever(GameTestHelper helper) {
        List<Entity> made = new ArrayList<>();
        UniverseSavedData data = UniverseSavedData.get(helper.getLevel().getServer());
        data.wipe();
        MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withRerollShare(1.0D));
        try {
            Sheep old = mob(helper, EntityType.SHEEP, new Vec3(1.5D, 2.0D, 1.5D), made);
            NatureRerollService.onJoin(old, true, data);
            helper.assertTrue(!old.getPersistentData().contains(NatureRerollService.STAMP),
                    "In the first universe nothing is stamped or changed");
            data.advanceEpoch(1L, 0L, System.currentTimeMillis());
            DyeColor born = old.getColor();
            RerollRules.Look look = RerollRules.draw(RerollRules.Kind.SHEEP, RerollRules.seed(old.getUUID(), 1),
                    RerollRules.Look.of(born.name()), RerollRules.RabbitBiome.OTHER, 0);
            NatureRerollService.onJoin(old, true, data);
            helper.assertTrue(old.getPersistentData().getInt(NatureRerollService.STAMP) == 1
                            && old.getColor().name().equals(look.first()) && old.getColor() != born,
                    "A sheep of the old universe loaded after the cut takes its drawn colour " + look.first()
                            + ", another than its own " + born + ", got " + old.getColor());
            DyeColor once = old.getColor();
            old.setColor(once == DyeColor.WHITE ? DyeColor.BLACK : DyeColor.WHITE);
            DyeColor later = old.getColor();
            NatureRerollService.onJoin(old, true, data);
            helper.assertTrue(old.getColor() == later, "Loaded again in the same universe it is left as it is");

            Sheep newborn = mob(helper, EntityType.SHEEP, new Vec3(3.5D, 2.0D, 1.5D), made);
            helper.assertTrue(newborn.getPersistentData().getInt(NatureRerollService.STAMP) == 1,
                    "An animal born in the new universe is stamped at birth (EntityJoinLevelEvent)");
            newborn.setColor(DyeColor.WHITE);
            NatureRerollService.onJoin(newborn, true, data);
            helper.assertTrue(newborn.getColor() == DyeColor.WHITE,
                    "and is not re-rolled when it next loads in that universe");
        }
        finally {
            made.forEach(Entity::discard);
            MadeInHeavenServerConfig.overrideUniverse(null);
            data.wipe();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihTellsMark", timeoutTicks = 40)
    public static void theDopamineMarkReachesEveryViewerAndEndsWithItsUniverse(GameTestHelper helper) {
        UniversePlayerData reborn = new UniversePlayerData();
        reborn.markReborn(3);
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        try {
            UniversePlayerData.SYNC.encode(buffer, reborn);
            UniversePlayerData seen = UniversePlayerData.SYNC.decode(buffer);
            helper.assertTrue(seen.reborn() && seen.rebornEpoch() == 3,
                    "A viewer's copy carries the reborn mark and its universe");
        }
        finally {
            buffer.release();
        }
        helper.assertTrue(!reborn.clearRebornBefore(3) && reborn.reborn(), "The mark stays for the rest of its universe");
        helper.assertTrue(reborn.clearRebornBefore(4) && !reborn.reborn() && reborn.rebornEpoch() == -1,
                "and goes at the next universe's cut");
        helper.succeed();
    }

    /** A mob made as pass 4d made its herd: the summon command with NoAI, so without finalizeSpawn's random look. */
    static Mob summoned(GameTestHelper helper, EntityType<?> type, Vec3 relative, List<Entity> made) {
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(relative);
        String tag = "mih_summoned_" + UUID.randomUUID().toString().substring(0, 8);
        String command = String.format(Locale.ROOT, "summon %s %.2f %.2f %.2f {NoAI:1b,Tags:[\"%s\"]}",
                BuiltInRegistries.ENTITY_TYPE.getKey(type), at.x, at.y, at.z, tag);
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack()
                .withLevel(level).withPosition(at).withPermission(4).withSuppressedOutput(), command);
        List<? extends Entity> found = level.getEntities(type, new AABB(at, at).inflate(1.0D),
                entity -> entity.getTags().contains(tag));
        helper.assertTrue(found.size() == 1 && found.get(0) instanceof Mob, "Setup: " + command + " made " + found);
        Mob mob = (Mob) found.get(0);
        helper.assertTrue(mob.isNoAi() && !mob.isPersistenceRequired(), "Setup: a summoned NoAI " + type);
        made.add(mob);
        return mob;
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, Vec3 relative, List<Entity> made) {
        ServerLevel level = helper.getLevel();
        T mob = type.create(level);
        helper.assertTrue(mob != null, "Setup: could not make a " + type);
        Vec3 at = helper.absoluteVec(relative);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setNoAi(true);
        helper.assertTrue(level.addFreshEntity(mob), "Setup: could not add a " + type);
        made.add(mob);
        return mob;
    }

    /** The look the rules drew, written as describe(mob) writes a mob's. */
    private static String describe(Mob mob, RerollRules.Look look, List<Holder<CatVariant>> cats) {
        if (mob instanceof Cat) {
            return key(cats.get(look.index()));
        }
        if (mob instanceof TropicalFish) {
            TropicalFish.Variant variant = look.index() >= 0
                    ? TropicalFish.COMMON_VARIANTS.get(look.index())
                    : new TropicalFish.Variant(TropicalFish.Pattern.values()[look.pattern()],
                            DyeColor.values()[look.base()], DyeColor.values()[look.patternColour()]);
            return variant.pattern() + "/" + variant.baseColor() + "/" + variant.patternColor();
        }
        return look.second() != null ? look.first() + "/" + look.second() : look.first();
    }

    private static String describe(Mob mob) {
        if (mob instanceof Cat cat) {
            return key(cat.getVariant());
        }
        if (mob instanceof Horse horse) {
            return horse.getVariant().name() + "/" + horse.getMarkings().name();
        }
        if (mob instanceof Llama llama) {
            return llama.getVariant().name();
        }
        if (mob instanceof Parrot parrot) {
            return parrot.getVariant().name();
        }
        if (mob instanceof Rabbit rabbit) {
            return rabbit.getVariant().name();
        }
        if (mob instanceof Axolotl axolotl) {
            return axolotl.getVariant().name();
        }
        if (mob instanceof Sheep sheep) {
            return sheep.getColor().name();
        }
        if (mob instanceof Panda panda) {
            return panda.getMainGene().name() + "/" + panda.getHiddenGene().name();
        }
        if (mob instanceof TropicalFish fish) {
            return fish.getVariant() + "/" + fish.getBaseColor() + "/" + fish.getPatternColor();
        }
        if (mob instanceof Wolf wolf) {
            return key(wolf.getVariant());
        }
        return mob.getType().toString();
    }

    private static String key(Holder<?> holder) {
        return holder.unwrapKey().map(key -> key.location().toString()).orElse("?");
    }
}
