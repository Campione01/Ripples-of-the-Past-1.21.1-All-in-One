package rotp.core.impl.stands.goldexperience;

import com.mojang.blaze3d.platform.InputConstants;

import rotp.core.api.creature.CreatureAim;
import rotp.core.api.creature.CreatureSquads;
import rotp.core.client.creature.ClientCreatureSquad;
import rotp.core.client.input.InputHandler;
import rotp.core.client.ui.screen.follower.FollowerRosterScreen;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.subsystems.creature.CreatureMark;

import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.settings.KeyModifier;

/*
 * 指令 (Order), the Shift press of Choose Lifeform: where its user aims, up to CreatureSquads.REACH blocks. Aimed at a
 * creature of his, it joins his squad or leaves it; aimed at another being, the squad attacks it (guards it when it is
 * his or a friend); aimed at a block, the squad goes there. Aimed at nothing, or with no squad at anything but a
 * creature of his, his client opens the follower panel. Sneaking while using Order can open it from any aim. The
 * client sends the aim and whether this press is for the panel; the server checks the aim before giving squad orders.
 */
public class GoldExperienceCommandLifeformAbility extends GoldExperienceUtilityAbility {
    public GoldExperienceCommandLifeformAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        usageGroup = AbilityUsageGroup.UTILITY;
    }

    @Override
    public void writeExtraInput(FriendlyByteBuf serverboundBuf, LivingEntity user, boolean isClientPlayer) {
        writeAim(serverboundBuf, aim(user));
        serverboundBuf.writeBoolean(isClientPlayer && panelShortcut(user));
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        HitResult hit = readAim(extraClientInput, user);
        boolean panelOnly = extraClientInput != null && extraClientInput.isReadable() && extraClientInput.readBoolean();
        if (level.isClientSide()) {
            if (GoldExperienceLifeforms.pressedOnThisClient(user) && (panelOnly || opensPanel(hit, user))) {
                FollowerRosterScreen.openOnOrder();
            }
            return;
        }
        if (!panelOnly && user instanceof ServerPlayer player) {
            CreatureSquads.aim(player, hit);
        }
    }

    /** Where the user aims, up to the reach: the first being on the line before any block, else the block, else a miss. */
    public static HitResult aim(LivingEntity user) {
        return CreatureAim.aim(user);
    }

    public static void writeAim(FriendlyByteBuf buf, HitResult hit) {
        CreatureAim.writeAim(buf, hit);
    }

    /** The aim as the user's client sent it, kept to a being or a loaded block of his level within the reach. */
    public static HitResult readAim(FriendlyByteBuf buf, LivingEntity user) {
        return CreatureAim.readAim(buf, user);
    }

    private static boolean panelShortcut(LivingEntity user) {
        if (!user.isShiftKeyDown()) {
            return false;
        }
        InputConstants.Key sneak = Minecraft.getInstance().options.keyShift.getKey();
        InputConstants.Key variation = InputHandler.getInstance().vanillaKeybinds.variationKey.getKey();
        KeyModifier modifier = KeyModifier.getKeyModifier(variation);
        // If Sneak and Variation share a key, a normal Order press must still give a squad order.
        return !sneak.equals(variation) && (modifier == KeyModifier.NONE || KeyModifier.getKeyModifier(sneak) != modifier);
    }

    // his client: a miss, or no squad to order and no creature of his aimed at
    private static boolean opensPanel(HitResult hit, LivingEntity user) {
        if (hit.getType() == HitResult.Type.MISS) {
            return true;
        }
        if (!ClientCreatureSquad.isEmpty()) {
            return false;
        }
        CreatureMark mark = hit instanceof EntityHitResult entity
                ? entity.getEntity().getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_MARK) : null;
        return mark == null || !user.getUUID().equals(mark.owner());
    }
}
