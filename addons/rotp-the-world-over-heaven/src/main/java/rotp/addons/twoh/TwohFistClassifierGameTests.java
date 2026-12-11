package rotp.addons.twoh;

import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class TwohFistClassifierGameTests {
    private static final ResourceLocation OWNED_CONSTRUCT = TheWorldOverHeavenAddon.id("test_fist_owned_construct");
    private static EntityType<OwnedConstruct> ownedConstructType;

    private TwohFistClassifierGameTests() {}

    @SubscribeEvent
    public static void registerOwnedConstruct(RegisterEvent event) {
        if (GameTestHooks.isGametestEnabled()) {
            event.register(Registries.ENTITY_TYPE, OWNED_CONSTRUCT,
                    () -> ownedConstructType = EntityType.Builder.<OwnedConstruct>of(OwnedConstruct::new, MobCategory.MISC)
                            .sized(0.5F, 0.5F).noSave().build(OWNED_CONSTRUCT.toString()));
        }
    }

    @SubscribeEvent
    public static void registerAttributes(EntityAttributeCreationEvent event) {
        if (GameTestHooks.isGametestEnabled()) {
            event.put(Objects.requireNonNull(ownedConstructType), Mob.createMobAttributes().build());
        }
    }

    @GameTest(template = "empty", batch = "twohFistClassifier")
    public static void o68OwnedConstructStillErases(GameTestHelper helper) {
        var attacker = new TwohMockPlayer(helper);
        var owner = new TwohMockPlayer(helper);
        var construct = Objects.requireNonNull(ownedConstructType.create(helper.getLevel()));
        construct.setPos(helper.absoluteVec(new Vec3(2.5, 4, 2.5)));
        try {
            construct.tame(owner);
            helper.assertTrue(helper.getLevel().addFreshEntity(construct), "O68 could not spawn the owned construct");
            helper.assertTrue(construct.isTame() && owner.getUUID().equals(construct.getOwnerUUID())
                            && CreatureBonds.isBondedTo(construct, owner.getUUID()),
                    "O68 construct lacked its vanilla owner UUID or core owned bond");
            helper.assertTrue(LifeClassifier.of(construct) == LifeClassifier.Verdict.CONSTRUCT,
                    "O68 core C11 did not classify the tamed construct as CONSTRUCT: "
                            + LifeClassifier.signs(ownedConstructType, helper.getLevel()));
            var stand = startFist(helper, attacker);
            helper.assertTrue(TwohFistErasure.entityHit(stand, construct) && construct.isRemoved(),
                    "O68 an explicitly owned C11 construct resisted fist erasure");
        } finally {
            TwohFistErasure.end(attacker, TwohFistErasure.processId(attacker));
            construct.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohFistClassifier")
    public static void o68ZombieRemainsLifeOutsideLifeformPage(GameTestHelper helper) {
        var attacker = new TwohMockPlayer(helper);
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 4, 2));
        try {
            var kind = EntitySubtype.base(EntityType.ZOMBIE);
            helper.assertTrue(GoldExperienceLifeforms.admission(kind, helper.getLevel())
                                    == GoldExperienceLifeforms.Admission.UNDEAD
                            && !GoldExperienceLifeforms.isValidLifeformId(kind.getId().toString(), helper.getLevel()),
                    "O68 Gold Experience did not refuse the real zombie subtype as undead");
            helper.assertTrue(LifeClassifier.of(zombie) == LifeClassifier.Verdict.LIFE,
                    "O68 core C11 did not classify an ordinary zombie as LIFE");
            var stand = startFist(helper, attacker);
            helper.assertTrue(!TwohFistErasure.entityHit(stand, zombie) && zombie.isAlive(),
                    "O68 the fist erased a C11 LIFE zombie excluded from the lifeform page");
        } finally {
            TwohFistErasure.end(attacker, TwohFistErasure.processId(attacker));
            zombie.discard();
        }
        helper.succeed();
    }

    private static StandEntity startFist(GameTestHelper helper, TwohMockPlayer attacker) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(attacker);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                        && type.summon(attacker, power),
                "O68 fixture could not summon TWOH");
        TwohSoulEnergy.set(attacker, 300);
        helper.assertTrue(TwohFistErasure.start(attacker) == TwohFistErasure.Start.STARTED,
                "O68 fixture could not start paid fist erasure");
        return Objects.requireNonNull(power.getSummonedStandEntity());
    }

    private static final class OwnedConstruct extends TamableAnimal {
        private OwnedConstruct(EntityType<? extends TamableAnimal> type, Level level) {
            super(type, level);
        }

        @Override
        public boolean isFood(ItemStack stack) {
            return false;
        }

        @Override
        public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) {
            return null;
        }
    }
}
