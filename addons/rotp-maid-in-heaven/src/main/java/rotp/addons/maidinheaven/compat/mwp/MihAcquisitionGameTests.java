package rotp.addons.maidinheaven.compat.mwp;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.*;

import java.util.List;
import java.util.Optional;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.core.JojoModConfig;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standarrow.StandArrowEntity;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusEffect;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihAcquisitionGameTests {
    private MihAcquisitionGameTests() {}

    @GameTest(template = "empty", batch = "mih_owner_insert")
    public static void ownerInsertsStandDisc(GameTestHelper helper) {
        disc(helper, false, true);
    }

    @GameTest(template = "empty", batch = "mih_owner_extract")
    public static void ownersMaidKeepsHerStand(GameTestHelper helper) {
        disc(helper, true, true);
    }

    @GameTest(template = "empty", batch = "mih_other_extract")
    public static void anotherPlayersMaidKeepsHerStand(GameTestHelper helper) {
        disc(helper, true, false);
    }

    private static void disc(GameTestHelper helper, boolean extract, boolean own) {
        var caster = recorder(helper, "mih-disc-user", OWNER_AT);
        var owner = own ? caster : recorder(helper, "mih-disc-owner", OWNER_AT);
        try {
            EntityMaid target = maid(helper, owner, MAID_AT, true);
            clearStand(target);
            var power = give(caster, WHITESNAKE);
            helper.assertTrue(WhitesnakeAddon.WHITESNAKE.get().summon(caster, power), "Whitesnake did not summon");
            var standEntity = power.getSummonedStandEntity();
            standEntity.setPos(caster.position());
            if (extract) {
                give(target, STAR_PLATINUM);
            }
            else {
                caster.setItemInHand(InteractionHand.MAIN_HAND, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))));
            }
            LivingComponentAction.getComponent(caster);
            LivingComponentAction.getAim(caster).setTarget(new ActionTarget(target));
            var ability = power.getAbility("whitesnake_remove_stand_disc");
            helper.assertTrue(ability != null, "Missing Stand disc ability");
            boolean admitted = AbilityInput.withConditionCheck(ability, caster);
            helper.assertTrue(admitted == !extract, "Unexpected disc permission for own=" + own + ", extract=" + extract);
            if (admitted) {
                var action = ((EntityActionType) ability).initActionOnAbilityUse(caster.level(), caster, standEntity, null);
                var component = LivingComponentAction.getComponent(standEntity);
                component.setAction(action, caster, SyncType.NO_SYNC);
                try {
                    action.actionPerformStart();
                }
                finally {
                    component.setAction(null, caster, SyncType.NO_SYNC);
                }
            }
            helper.assertTrue(STAR_PLATINUM.equals(MihMaids.standIdOf(target)), "Unexpected maid Stand after disc action");
            helper.succeed();
        }
        finally {
            clearStand(caster);
            disconnect(caster);
            if (!own) {
                disconnect(owner);
            }
        }
    }

    @GameTest(template = "empty", batch = "mih_owner_arrow")
    public static void plainOwnerArrowReachesMobRoll(GameTestHelper helper) {
        var owner = recorder(helper, "mih-arrow-user", OWNER_AT);
        double arrowChance = MihConfig.OWNER_ARROW_AWAKEN_CHANCE.get();
        try {
            give(owner, STAR_PLATINUM);
            MihConfig.OWNER_ARROW_AWAKEN_CHANCE.set(1.0D);
            helper.assertTrue(ownerRoll(helper, owner, 12L),
                    "The owner's Arrow did not awaken a Stand");
            helper.succeed();
        }
        finally {
            MihConfig.OWNER_ARROW_AWAKEN_CHANCE.set(arrowChance);
            clearStand(owner);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", batch = "mih_owner_arrow_chance")
    public static void ownerArrowUsesFifteenPercent(GameTestHelper helper) {
        var owner = recorder(helper, "mih-owner-roll", OWNER_AT);
        var chance = MihConfig.OWNER_ARROW_AWAKEN_CHANCE;
        double previous = chance.get();
        try {
            give(owner, STAR_PLATINUM);
            helper.assertTrue(chance.getDefault() == 0.15D, "Owner Arrow default must be 15%");
            chance.set(chance.getDefault());
            helper.assertTrue(ownerRoll(helper, owner, 7900L), "14.985% should awaken a Stand");
            helper.assertFalse(ownerRoll(helper, owner, 7897L), "15.012% should fail the roll");
            helper.succeed();
        }
        finally {
            chance.set(previous);
            clearStand(owner);
            disconnect(owner);
        }
    }

    private static boolean ownerRoll(GameTestHelper helper, ServerPlayer owner, long seed) {
        EntityMaid target = maid(helper, owner, MAID_AT, true);
        clearStand(target);
        target.setHealth(6.0F);
        new TestArrow(owner).hit(target);
        var virus = StandVirusEffect.getActualVirusEffect(target, false);
        helper.assertTrue(virus != null, "The Arrow did not infect the maid");
        var hit = virus.toNBT();
        helper.assertTrue(hit.hasUUID("StandArrowShooter") && owner.getUUID().equals(hit.getUUID("StandArrowShooter"))
                        && owner.getUUID().equals(target.getOwnerUUID()) && hit.contains("StandArrowItem"),
                "The maid's virus did not retain the owner's Arrow");
        // Resolve at the giver's stop health, even if the effective virus level changes.
        target.setHealth(2.0F);
        // Seed after the projectile hit so the first float is the virus survival draw.
        target.getRandom().setSeed(seed);
        for (int tick = 0; tick < 10; tick++) {
            virus.onTick();
        }
        helper.assertTrue(virus.toNBT().getBoolean("MobGiverResolutionHandled"),
                "The virus did not resolve the mob roll for seed " + seed);
        return target.isAlive() && MihMaids.hasStand(target);
    }

    @GameTest(template = "empty", batch = "mih_arrow_world")
    public static void theWorldArrowAwakensWhitesnake(GameTestHelper helper) {
        arrowCase(helper, THE_WORLD, false, false, true);
    }

    @GameTest(template = "empty", batch = "mih_arrow_twoh")
    public static void overHeavenArrowAwakensWhitesnake(GameTestHelper helper) {
        arrowCase(helper, ResourceLocation.parse("rotp_twoh:the_world_over_heaven"), false, false, true);
    }

    @GameTest(template = "empty", batch = "mih_arrow_held")
    public static void heldWhitesnakeLeavesOrdinaryArrow(GameTestHelper helper) {
        arrowCase(helper, THE_WORLD, true, false, false);
    }

    @GameTest(template = "empty", batch = "mih_arrow_other")
    public static void otherShooterLeavesOrdinaryArrow(GameTestHelper helper) {
        arrowCase(helper, STAR_PLATINUM, false, false, false);
    }

    @GameTest(template = "empty", batch = "mih_arrow_banned")
    public static void bannedWhitesnakeLeavesOrdinaryArrow(GameTestHelper helper) {
        arrowCase(helper, THE_WORLD, false, true, false);
    }

    private static void arrowCase(GameTestHelper helper, ResourceLocation shooterStand, boolean occupied,
            boolean banned, boolean guaranteed) {
        var shooter = recorder(helper, "mih-shooter", OWNER_AT);
        var owner = recorder(helper, "mih-maid-owner", OWNER_AT);
        ModConfigSpec.ConfigValue<List<? extends String>> bans =
                JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "bannedStands"));
        var previous = bans.get();
        double chance = MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.get();
        try {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(0.0D);
            if (banned) {
                bans.set(List.of(WHITESNAKE.toString()));
            }
            give(shooter, shooterStand);
            if (occupied) {
                give(owner, WHITESNAKE);
            }
            EntityMaid target = maid(helper, owner, MAID_AT, true);
            clearStand(target);
            target.getRandom().setSeed(12L);
            float health = target.getHealth();
            new TestArrow(shooter).hit(target);
            var virus = StandVirusEffect.getActualVirusEffect(target, false);
            if (guaranteed) {
                helper.assertTrue(WHITESNAKE.equals(MihMaids.standIdOf(target))
                        && target.getHealth() == health && virus == null, "Expected damage-free Whitesnake");
                if (THE_WORLD.equals(shooterStand)) {
                    clearStand(target);
                    helper.assertTrue(StandArrowItem.onPiercedByArrow(target, new ItemStack(ModItems.STAND_ARROW.get()),
                            target.level(), Optional.of(shooter)) && WHITESNAKE.equals(MihMaids.standIdOf(target))
                            && target.getHealth() == health && StandVirusEffect.getActualVirusEffect(target, false) == null,
                            "Direct piercing missed the guarantee");
                }
            }
            else {
                helper.assertTrue(!MihMaids.hasStand(target) && virus != null && target.getHealth() < health,
                        "The normal Arrow hit and virus roll were bypassed");
            }
            helper.succeed();
        }
        finally {
            bans.set(previous);
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(chance);
            clearStand(owner);
            clearStand(shooter);
            disconnect(owner);
            disconnect(shooter);
        }
    }

    private static final class TestArrow extends StandArrowEntity {
        TestArrow(ServerPlayer owner) {
            super(owner, owner.level(), new ItemStack(ModItems.STAND_ARROW.get()), null);
            setDeltaMovement(0, 0, -3);
        }

        void hit(EntityMaid target) {
            onHitEntity(new EntityHitResult(target));
        }
    }
}
