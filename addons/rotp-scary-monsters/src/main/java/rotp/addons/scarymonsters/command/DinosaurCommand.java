package rotp.addons.scarymonsters.command;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.OrderView;

/**
 * Scary Monsters' own order panel: the user's nearby dinosaurs, nearest first, and an order for those he picks.
 * What an order needs comes from the panel (a stance) or from where he aims as he opened it (a target, a point,
 * a hiding place).
 */
public final class DinosaurCommand {
    /** The refusal of an order that needs a target or a place when the user aims at none. */
    public static final String NO_AIM = "scary_monsters.orders.no_aim";

    /** One dinosaur in the panel. */
    public record Row(int entityId, UUID uuid, ResourceLocation kind, String size, float health, float maxHealth,
            boolean hidden, List<Active> orders) {}

    /** One of its live orders; {@code mode} is the stance's, empty for any other order; an unlimited one has no countdown. */
    public record Active(ResourceLocation id, int ticksLeft, String mode, boolean unlimited) {}

    private DinosaurCommand() {}

    public static List<Row> roster(ServerPlayer player) {
        List<ScaryDinosaurEntity> own = new ArrayList<>(player.serverLevel().getEntitiesOfClass(ScaryDinosaurEntity.class,
                player.getBoundingBox().inflate(CreatureOrders.MAX_PARAM_DISTANCE),
                dinosaur -> dinosaur.isAlive() && DinosaurOrders.mayOrder(player, dinosaur)));
        own.sort(Comparator.<ScaryDinosaurEntity>comparingDouble(player::distanceToSqr)
                .thenComparingInt(Entity::getId));
        List<Row> rows = new ArrayList<>(own.size());
        for (ScaryDinosaurEntity dinosaur : own) {
            List<Active> orders = new ArrayList<>();
            for (OrderView order : CreatureOrders.active(dinosaur)) {
                orders.add(new Active(order.id(), order.ticksLeft(),
                        order.param().shape() == OrderParam.Shape.MODE ? order.param().mode() : "", order.isUnlimited()));
            }
            rows.add(new Row(dinosaur.getId(), dinosaur.getUUID(), dinosaur.getKind().id(), dinosaur.getDinosaurType().id(),
                    dinosaur.getHealth(), dinosaur.getMaxHealth(), CreatureDisguise.isDisguised(dinosaur),
                    List.copyOf(orders)));
        }
        return rows;
    }

    /** Tells the player why an order was refused; one that was taken shows in what the dinosaurs do. */
    public static void tellRefusal(ServerPlayer player, OrderResult result) {
        if (!result.isOrdered()) player.displayClientMessage(result.message(), true);
    }

    /** The order for the dinosaurs of these ids that are the user's to order; the others are left out. */
    public static OrderResult order(ServerPlayer player, List<Integer> ids, ResourceLocation orderId, String mode) {
        CommanderProfile profile = CreatureOrders.profile(DinosaurOrders.PROFILE);
        CreatureOrderType type = CreatureOrders.type(orderId);
        if (profile == null || type == null || !profile.offers(orderId)) {
            return OrderResult.refused(CreatureOrders.REFUSED_NOT_IN_PROFILE);
        }
        List<Mob> dinosaurs = new ArrayList<>();
        for (int id : new LinkedHashSet<>(ids)) {
            if (dinosaurs.size() >= CreatureOrders.MAX_CREATURES_PER_ORDER) break;
            if (player.serverLevel().getEntity(id) instanceof ScaryDinosaurEntity dinosaur && dinosaur.isAlive()
                    && DinosaurOrders.mayOrder(player, dinosaur)) {
                dinosaurs.add(dinosaur);
            }
        }
        if (dinosaurs.isEmpty()) return OrderResult.refused(CreatureOrders.REFUSED_NO_CREATURE);
        OrderParam param = param(player, type.param(), mode);
        boolean selfDestruct = orderId.equals(DinosaurOrders.SELF_DESTRUCT.getId());
        if (param == null) return OrderResult.refused(selfDestruct ? SelfDestructOrder.NO_TARGET : NO_AIM);
        OrderResult result = CreatureOrders.issue(player, dinosaurs, type, param);
        return selfDestruct && (OrderResult.REFUSAL_PREFIX + CreatureOrders.REFUSED_NO_TARGET).equals(result.refusalKey())
                ? OrderResult.refused(SelfDestructOrder.NO_TARGET) : result;
    }

    @Nullable
    static OrderParam param(ServerPlayer player, OrderParamKind kind, String mode) {
        return switch (kind) {
            case NONE, TICKS -> OrderParam.none();
            case MODE -> mode.isEmpty() ? null : OrderParam.mode(mode);
            case ENTITY -> aimedCreature(player);
            case OPTIONAL_ENTITY -> Objects.requireNonNullElse(aimedCreature(player), OrderParam.none());
            case POSITION -> aimedPoint(player);
            case OPTIONAL_POSITION -> Objects.requireNonNullElse(aimedPoint(player), OrderParam.none());
            case HIDING_PLACE -> OrderAim.hidingPlace(player);
        };
    }

    @Nullable
    private static OrderParam aimedCreature(ServerPlayer player) {
        Entity entity = OrderAim.entity(player, target -> target instanceof LivingEntity && !(target instanceof ArmorStand));
        return entity != null ? OrderParam.entity(entity) : null;
    }

    // a point to stand on: the top of the block aimed at
    @Nullable
    private static OrderParam aimedPoint(ServerPlayer player) {
        BlockPos block = OrderAim.block(player);
        return block != null ? OrderParam.position(player.level().dimension(), Vec3.atBottomCenterOf(block.above())) : null;
    }
}
