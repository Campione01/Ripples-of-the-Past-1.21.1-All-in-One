package rotp.addons.rokakaka;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

public final class WallEyesFusionState {
    static final ResourceLocation BONUS = RokakakaAddon.id("wall_eyes_fusion_max_health");
    boolean fused;
    long fusedGameTime;

    String partner;
    // An unnamed mob partner is kept as its type's translation key, so each viewer reads it in his own language.
    boolean partnerTranslated;

    public java.util.Optional<String> partnerName() {
        return java.util.Optional.ofNullable(partner);
    }

    public java.util.Optional<Component> partnerComponent() {
        return partnerName().map(name -> partnerTranslated ? Component.translatable(name) : Component.literal(name));
    }

    void partner(LivingEntity donor) {
        partnerTranslated = !(donor instanceof Player) && !donor.hasCustomName();
        partner = partnerTranslated ? donor.getType().getDescriptionId() : donor.getName().getString();
    }

    public static WallEyesFusionState get(LivingEntity entity) {
        return entity.getData(RokakakaState.FUSION);
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putBoolean("Fused", fused);
        tag.putLong("Time", fusedGameTime);
        if (partner != null) tag.putString("PartnerName", partner);
        if (partnerTranslated) tag.putBoolean("PartnerKey", true);
        return tag;
    }

    void load(CompoundTag tag) {
        fused = tag.getBoolean("Fused");
        fusedGameTime = tag.getLong("Time");
        partner = tag.contains("PartnerName") ? tag.getString("PartnerName") : null;
        partnerTranslated = partner != null && tag.getBoolean("PartnerKey");
    }

    static void reconcile(Player player) {
        var health = player.getAttribute(Attributes.MAX_HEALTH);
        boolean installed = health.getModifier(BONUS) != null;
        if (get(player).fused) {
            // Saved with the attributes, which load before health: a player at 24 health logs back in at 24.
            if (!installed) health.addPermanentModifier(new AttributeModifier(BONUS, 4, AttributeModifier.Operation.ADD_VALUE));
        } else if (installed) {
            health.removeModifier(BONUS);
            if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
        }
    }
}
