package rotp.addons.spin.ability;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.Vec3;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.entity.SpinShardShooting;
import rotp.addons.spin.entity.SpunBlockEntity;
import rotp.addons.spin.entity.SteelBallEntity;
import rotp.addons.spin.item.SteelBallDyeRecipe;
import rotp.addons.spin.item.SteelBallItem;
import rotp.core.impl.stands.crazydiamond.CrazyDBlockBulletAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;

public final class SpinBallCreation extends SpinActionAbility {
    private static final int CARVE_TICKS = 40;
    private static final float STEEL_COST = 40;
    private static final float STONE_COST = 20;

    public SpinBallCreation(AbilityType<?> type, AbilityId id) {
        super(type, id, 3, CarvingAction::new);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setButtonHoldPhase(ActionPhase.PERFORM);
        setDefaultPhaseLength(ActionPhase.PERFORM, CARVE_TICKS);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        setCancelHeldOnGettingAttacked();
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive()) {
            return check;
        }
        if (!(context.getUser() instanceof Player player) || player.isSpectator()) {
            return ConditionCheck.NEGATIVE;
        }
        float cost = carvingCost(player.getMainHandItem());
        return cost == 0 ? ConditionCheck.createNegative("rotp_spin.ball_creation_material") : checkEnergy(player, cost);
    }

    private static ConditionCheck checkEnergy(Player player, float cost) {
        return hasEnergy(player, cost) ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("no_energy_spin");
    }

    private static float carvingCost(ItemStack material) {
        if (material.is(Items.IRON_BLOCK)) return STEEL_COST;
        if (material.is(Items.STONE) || material.is(Items.COBBLESTONE)) return STONE_COST;
        return 0;
    }

    public static final class CarvingAction extends EntityActionInstance {
        private ItemStack material = ItemStack.EMPTY;
        private ItemStack dye = ItemStack.EMPTY;
        private boolean finished;

        public CarvingAction(EntityActionType type) {
            super(type);
        }

        @Override
        public void onActionSet(EntityActionInstance previousAction) {
            if (getPowerUser() instanceof ServerPlayer player) {
                material = player.getMainHandItem();
                if (material.is(Items.IRON_BLOCK) && player.getOffhandItem().getItem() instanceof DyeItem) {
                    dye = player.getOffhandItem();
                }
            }
        }

        @Override
        public void actionTick() {
            if (getPhase() == ActionPhase.PERFORM && getPowerUser() instanceof ServerPlayer player
                    && (!hasIngredients(player) || !hasEnergy(player, carvingCost(material)))) {
                onButtonStopHold();
            }
        }

        @Override
        public void actionPerformEnd() {
            if (finished || isOver() || !(level() instanceof ServerLevel level)
                    || !(getPowerUser() instanceof ServerPlayer player) || !hasIngredients(player)) {
                return;
            }
            boolean steel = material.is(Items.IRON_BLOCK);
            ItemStack product = new ItemStack(steel ? SpinAddon.STEEL_BALL.get() : SpinAddon.STONE_SPHERE.get());
            if (dye.getItem() instanceof DyeItem color) {
                SteelBallDyeRecipe.dye(product, color);
            }
            if (!spend(player, carvingCost(material))) {
                return;
            }
            finished = true;
            material.consume(1, player);
            if (!dye.isEmpty()) dye.consume(1, player);
            for (int i = 0; i < (steel ? 2 : 3); i++) {
                player.getInventory().placeItemBackInInventory(product.copy(), false);
            }
            level.playSound(null, player, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.7F, 1.1F);
        }

        private boolean hasIngredients(ServerPlayer player) {
            return player.isAlive() && !player.isSpectator() && player.getMainHandItem() == material
                    && carvingCost(material) > 0 && (dye == ItemStack.EMPTY || player.getOffhandItem() == dye && !dye.isEmpty());
        }

        @Override
        public void onButtonStopHold() {
            forceStop();
            syncPhaseChanges();
        }
    }

    public static final class BallBarrage extends SpinActionAbility {
        private static final float ENERGY_PER_VOLLEY = 3;
        private static final int SHARDS_PER_VOLLEY = 3;
        private static final int COOLDOWN_TICKS = 60;

        public BallBarrage(AbilityType<?> type, AbilityId id) {
            super(type, id, 3, BarrageAction::new);
            usageGroup = AbilityUsageGroup.COMBAT;
            setDefaultPhaseLength(ActionPhase.WINDUP, 0);
            setButtonHoldPhase(ActionPhase.PERFORM);
            setDefaultPhaseLength(ActionPhase.RECOVERY, 6);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            ConditionCheck check = super.checkSpecificConditions(context);
            return check.isPositive() ? requirements(context.getUser()) : check;
        }

        @Override
        protected ConditionCheck checkHeldSpecificConditions(EntityActionInstance action, Power<?> context) {
            return requirements(context.getUser());
        }

        private static ConditionCheck requirements(LivingEntity user) {
            if (!(user instanceof Player player) || player.isSpectator()) return ConditionCheck.NEGATIVE;
            if (!player.getMainHandItem().is(SpinAddon.STEEL_BALL.get())) return ConditionCheck.createNegative("rotp_spin.no_steel_ball");
            ItemStack source = player.getOffhandItem();
            if (source.isEmpty() || !(source.getItem() instanceof BlockItem block)) return ConditionCheck.createNegative("block_offhand");
            if (!CrazyDBlockBulletAbility.hardMaterial(block.getBlock().defaultBlockState())
                    || !source.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).equals(ItemContainerContents.EMPTY)
                    || source.has(DataComponents.BLOCK_ENTITY_DATA)) {
                return ConditionCheck.createNegative("item_hard_material");
            }
            return checkEnergy(player, ENERGY_PER_VOLLEY);
        }

        public static final class BarrageAction extends EntityActionInstance {
            private boolean fired;

            public BarrageAction(EntityActionType type) {
                super(type);
            }

            @Override
            public void actionTick() {
                if (!(level() instanceof ServerLevel level) || !(getPowerUser() instanceof ServerPlayer player)
                        || getPhase() != ActionPhase.PERFORM || curPhaseTick % 3 != 0 || !requirements(player).isPositive()) {
                    return;
                }
                ItemStack source = player.getOffhandItem();
                var state = ((BlockItem) source.getItem()).getBlock().defaultBlockState();
                List<SpunBlockEntity> volley = new ArrayList<>(SHARDS_PER_VOLLEY);
                for (int i = 0; i < SHARDS_PER_VOLLEY; i++) {
                    SpunBlockEntity shard = SpunBlockEntity.shard(level, player, player, state);
                    if (!level.addFreshEntity(shard)) {
                        volley.forEach(SpunBlockEntity::discard);
                        onButtonStopHold();
                        return;
                    }
                    volley.add(shard);
                }
                if (player.getOffhandItem() != source || !requirements(player).isPositive() || !spend(player, ENERGY_PER_VOLLEY)) {
                    volley.forEach(SpunBlockEntity::discard);
                    onButtonStopHold();
                    return;
                }
                source.consume(1, player);
                fired = true;
                SpinBlockThrowAbility.playBlockThrow(level, player);
            }

            @Override
            public void onButtonStopHold() {
                if (getPhase() != ActionPhase.RECOVERY) {
                    setPhaseStart(ActionPhase.RECOVERY);
                    syncPhaseChanges();
                }
            }

            @Override
            public void onActionCleared(EntityActionInstance next) {
                if (fired && ability instanceof BallBarrage barrage && getPowerUser() instanceof ServerPlayer player) {
                    barrage.beginCooldown(player, COOLDOWN_TICKS);
                }
            }
        }
    }

    public static final class DropShardShooting extends SpinActionAbility {
        public DropShardShooting(AbilityType<?> type, AbilityId id) {
            super(type, id, 3, DropAction::new);
            usageGroup = AbilityUsageGroup.COMBAT;
            setDefaultPhaseLength(ActionPhase.WINDUP, 4);
            setDefaultPhaseLength(ActionPhase.PERFORM, 1);
            setDefaultPhaseLength(ActionPhase.RECOVERY, 8);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            ConditionCheck check = super.checkSpecificConditions(context);
            if (!check.isPositive()) return check;
            if (!(context.getUser() instanceof Player player) || player.isSpectator()) return ConditionCheck.NEGATIVE;
            if (SteelBallItem.handWithBall(player, true) == null) return ConditionCheck.createNegative("rotp_spin.no_steel_ball");
            return checkEnergy(player, SpinShardShooting.MIN_SHARD_COST);
        }

        public static final class DropAction extends EntityActionInstance {
            public DropAction(EntityActionType type) {
                super(type);
            }

            @Override
            public void actionPerformStart() {
                if (!(level() instanceof ServerLevel level) || !(getPowerUser() instanceof ServerPlayer player)
                        || !(ability instanceof DropShardShooting drop) || !player.isAlive() || player.isSpectator()
                        || !hasEnergy(player, SpinShardShooting.MIN_SHARD_COST)) {
                    return;
                }
                InteractionHand hand = SteelBallItem.handWithBall(player, true);
                if (hand == null) return;
                ItemStack held = player.getItemInHand(hand);
                ItemStack payload = held.copyWithCount(1);
                SteelBallEntity ball = new SteelBallEntity(level, player, payload, false);
                Vec3 pos = player.blockPosition().getBottomCenter().add(0, 0.5, 0);
                ball.moveTo(pos.x, pos.y, pos.z, player.getYHeadRot(), player.getXRot());
                ball.startShardDrop();
                if (!level.addFreshEntity(ball)) return;
                if (player.getItemInHand(hand) != held || !ItemStack.isSameItemSameComponents(held, payload)) {
                    ball.discard();
                    return;
                }
                held.consume(1, player);
                drop.beginCooldown(player, 100);
                player.swing(hand, true);
            }
        }
    }
}
