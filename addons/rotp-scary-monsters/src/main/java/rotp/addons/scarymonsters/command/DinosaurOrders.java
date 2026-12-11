package rotp.addons.scarymonsters.command;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.object.SourcePose;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.core.JojoRegistries;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.FollowerRules;
import rotp.core.api.creature.OrderLimits;

/**
 * Who orders the dinosaurs, and with which numbers: their owner, while he has Scary Monsters, gives them the core's
 * orders (Follow, Stay, Go to, Attack, Guard, Stance, Recall, Clear, Hunt, and Disguise for the small class), its kind's
 * own, and the core's standing settings (follow, fight, pick up); the numbers are the server's ({@code orders} in the
 * config).
 */
public final class DinosaurOrders {
    public static final ResourceLocation PROFILE = ScaryMonstersAddon.id("dinosaurs");

    public static final DeferredRegister<CreatureOrderType> TYPES =
            DeferredRegister.create(JojoRegistries.CREATURE_ORDERS_REG_KEY, ScaryMonstersAddon.MOD_ID);
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> POSE_AS_SOURCE = TYPES.register(
            "pose_as_source", () -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new SourcePose())
                    .param(OrderParamKind.MODE)
                    .modes(SourcePose.ON_USE, SourcePose.ON_APPROACH, SourcePose.ON_ORDER).build());

    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> SELF_DESTRUCT = TYPES.register(
            "self_destruct", () -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new SelfDestructOrder())
                    .param(OrderParamKind.ENTITY).build());

    private DinosaurOrders() {}

    /** In the mod constructor; the numbers are read from the config each time an order is given. */
    public static void register() {
        CommanderProfile.Builder profile = CommanderProfile.builder(PROFILE)
                .issuer(DinosaurOrders::mayOrder)
                .appliesTo(ScaryMonstersAddon::isUser)
                .maxCreaturesPerOrder(player -> ScaryMonstersConfig.MAX_DINOSAURS_PER_ORDER.get())
                .orderList(DinosaurOrders::ordersFor)
                .followerRules(FollowerRules.DEFAULT)
                .creaturePage(true);
        for (var order : List.of(CoreOrders.FOLLOW, CoreOrders.STAY, CoreOrders.GO_TO, CoreOrders.ATTACK,
                CoreOrders.GUARD, CoreOrders.STANCE, CoreOrders.RECALL, CoreOrders.CLEAR, CoreOrders.HUNT)) {
            profile.order(order.getId(), player -> OrderLimits.seconds(ScaryMonstersConfig.ORDER_SECONDS.get(),
                    ScaryMonstersConfig.ORDER_COOLDOWN_SECONDS.get(), ScaryMonstersConfig.ORDER_STAMINA.get().floatValue()));
        }
        profile.order(CoreOrders.DISGUISE.getId(), player -> OrderLimits.seconds(ScaryMonstersConfig.DISGUISE_SECONDS.get(),
                ScaryMonstersConfig.DISGUISE_COOLDOWN_SECONDS.get(), ScaryMonstersConfig.DISGUISE_STAMINA.get().floatValue()));
        profile.order(POSE_AS_SOURCE.getId(), player -> OrderLimits.seconds(ScaryMonstersConfig.POSE_SECONDS.get(),
                ScaryMonstersConfig.POSE_COOLDOWN_SECONDS.get(), ScaryMonstersConfig.POSE_STAMINA.get().floatValue()));
        profile.order(SELF_DESTRUCT.getId(), player -> OrderLimits.seconds(0, 0.0D, 0.0F));
        CreatureOrders.registerProfile(profile.build());
    }

    /**
     * One dinosaur's orders (design 0.6.8): the core's, Disguise for the small class only (owner: 「比中型小」), and its
     * kind's own; the core keeps them to those the profile offers.
     */
    static Collection<ResourceLocation> ordersFor(ServerPlayer player, Mob creature) {
        if (!(creature instanceof ScaryDinosaurEntity dinosaur)) return List.of();
        List<ResourceLocation> orders = new ArrayList<>();
        for (var order : List.of(CoreOrders.FOLLOW, CoreOrders.STAY, CoreOrders.GO_TO, CoreOrders.ATTACK,
                CoreOrders.GUARD, CoreOrders.STANCE, CoreOrders.RECALL, CoreOrders.CLEAR, CoreOrders.HUNT)) {
            orders.add(order.getId());
        }
        if (dinosaur.getDinosaurType() == ScaryDinosaurType.SMALL) orders.add(CoreOrders.DISGUISE.getId());
        orders.addAll(dinosaur.getKind().profile().orders());
        orders.remove(POSE_AS_SOURCE.getId());
        if (SourcePose.canPose(dinosaur)) orders.add(POSE_AS_SOURCE.getId());
        orders.remove(SELF_DESTRUCT.getId());
        if (SelfDestructOrder.supports(dinosaur)) orders.add(SELF_DESTRUCT.getId());
        return orders;
    }

    /** The owner, while he has Scary Monsters; the full form's ridden body is nobody's to order. */
    static boolean mayOrder(ServerPlayer player, Mob creature) {
        return creature instanceof ScaryDinosaurEntity dinosaur && !dinosaur.isPlayerControlled() && !dinosaur.isAttackBorn()
                && player.getUUID().equals(dinosaur.getOwnerUuid()) && ScaryMonstersAddon.isUser(player);
    }
}
