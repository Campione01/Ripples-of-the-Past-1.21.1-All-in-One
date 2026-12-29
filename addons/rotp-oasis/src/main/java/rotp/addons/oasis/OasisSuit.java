package rotp.addons.oasis;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import rotp.addons.oasis.ability.DragUnderAbility;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.entity.SuitsInWorld;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;

/** What the suit gives its wearer. The controller puts it on each tick and takes it off when it goes. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class OasisSuit {
    private static final ResourceLocation ARMOR = OasisAddon.id("suit_armor");
    private static final ResourceLocation WALK = OasisAddon.id("suit_walk");
    private static final ResourceLocation JUMP = OasisAddon.id("suit_jump");
    private static final ResourceLocation SAFE_FALL = OasisAddon.id("suit_safe_fall");
    // Green Day need not be there, so its mould is known by name alone.
    private static final String GREEN_DAY = "rotp_zgd";

    private OasisSuit() {}

    public static void putOn(LivingEntity wearer) {
        double worn = 0;
        for (ItemStack stack : wearer.getArmorSlots()) {
            if (stack.getItem() instanceof ArmorItem armor) {
                worn += armor.getDefense();
            }
        }
        set(wearer, Attributes.ARMOR, ARMOR, Math.clamp(OasisSpec.ARMOR_WITH_WORN - worn, 0, OasisSpec.ARMOR_BONUS), Operation.ADD_VALUE);
        set(wearer, Attributes.MOVEMENT_SPEED, WALK, OasisSpec.WALK_BONUS, Operation.ADD_MULTIPLIED_BASE);
        set(wearer, Attributes.JUMP_STRENGTH, JUMP, OasisSpec.JUMP_BONUS, Operation.ADD_VALUE);
        set(wearer, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL, OasisSpec.SAFE_FALL_BONUS_BLOCKS, Operation.ADD_VALUE);
        for (Holder<MobEffect> effect : wearer.getActiveEffects().stream().map(active -> active.getEffect())
                .filter(OasisSuit::isMould).toList()) {
            wearer.removeEffect(effect);
        }
    }

    public static void takeOff(LivingEntity wearer) {
        remove(wearer, Attributes.ARMOR, ARMOR);
        remove(wearer, Attributes.MOVEMENT_SPEED, WALK);
        remove(wearer, Attributes.JUMP_STRENGTH, JUMP);
        remove(wearer, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL);
    }

    private static void set(LivingEntity wearer, Holder<Attribute> attribute, ResourceLocation id, double amount, Operation operation) {
        AttributeInstance instance = wearer.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier now = instance.getModifier(id);
        if (now == null || now.amount() != amount) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    private static void remove(LivingEntity wearer, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = wearer.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    private static boolean isMould(Holder<MobEffect> effect) {
        return effect.unwrapKey().map(key -> key.location().getNamespace().equals(GREEN_DAY)
                && key.location().getPath().startsWith("mold")).orElse(false);
    }

    @SubscribeEvent
    public static void onHurt(LivingDamageEvent.Post event) {
        OasisControllerEntity stand = OasisAddon.controller(event.getEntity());
        if (stand != null && LivingComponentAction.getCurEntityAction(stand) instanceof DragUnderAbility.DragUnder drag) {
            drag.onWearerHurt(event.getNewDamage());
        }
    }

    // As under White Album: the suit is taken off, and what it kept up ends with it.
    @SubscribeEvent
    public static void onNullification(StandNullificationEvent.Others event) {
        for (OasisControllerEntity stand : SuitsInWorld.of(event.getLevel()).now()) {
            LivingEntity wearer = stand.getUser();
            if (wearer != null && wearer.isAlive() && event.isInRange(wearer) && OasisAddon.controller(wearer) == stand
                    && !event.isCastersOwn(wearer)) {
                OasisAddon.OASIS.get().forceUnsummon(wearer, StandPower.get(wearer));
            }
        }
    }

    @SubscribeEvent
    public static void onEffect(MobEffectEvent.Applicable event) {
        if (isMould(event.getEffectInstance().getEffect()) && OasisAddon.controller(event.getEntity()) != null) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().typeHolder().unwrapKey().map(key -> key.location().getNamespace().equals(GREEN_DAY)
                && key.location().getPath().startsWith("mold")).orElse(false) && OasisAddon.controller(event.getEntity()) != null) {
            event.setCanceled(true);
        }
    }
}
