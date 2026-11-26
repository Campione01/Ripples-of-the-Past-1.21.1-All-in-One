package rotp.core.api.creature;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.VariantHolder;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.UserStandEffects;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

/** Server-owned gene library operations. Range and aim are checked by the extraction ability. */
public final class LifeformGenes {
	public static final int MAX_GENES = 32;
	private static final List<String> VARIANT_KEYS = List.of("variant", "Variant", "Color", "Type", "RabbitType");
	private LifeformGenes() {}

	@Nullable
	public static String refusal(LivingEntity user, @Nullable Entity target) {
		StandPower power = StandPower.get(user);
		if (!(user instanceof Player player) || !(user.level() instanceof ServerLevel level)) return "ge_gene_unavailable";
		String unavailable = LifeformCopies.availabilityRefusal(power);
		if (unavailable != null) return unavailable;
		if (!(target instanceof Mob mob) || !mob.isAlive() || mob.level() != level || mob == user) return "ge_gene_target";
		boolean boss = BossLikeEntities.is(mob);
		StandPower targetPower = StandPower.get(mob);
		if (mob.getType().is(EntityTypeTags.UNDEAD) && (!boss || targetPower != null && targetPower.hasPower())) return "ge_gene_undead";
		if (LifeformCopies.isCopy(mob) || GECreatedLifeformEffect.hasBirthStamp(mob)
				|| UserStandEffects.isTargetedBy(mob, ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())) return "ge_gene_copy_target";
		var signs = LifeClassifier.signs(mob.getType(), level);
		if (signs.verdict() != LifeClassifier.Verdict.LIFE || signs.decisiveRow().equals("SCARY_PENDING")) return "ge_gene_target";
		LifeformKindRule rule = LifeformKindRules.ruleFor(mob.getType());
		if (rule != null && !rule.isCreature(mob)) return "ge_gene_target";
		if (boss && !LifeformCopies.profile(power).requiem()) return "ge_gene_boss";
		return library(player).size() < LifeformCopies.profile(power).libraryCap() ? null : "ge_gene_library_full";
	}

	public static Optional<LifeformGene> extract(LivingEntity user, Entity target) {
		if (refusal(user, target) != null || !(user instanceof Player player) || !(target instanceof Mob mob)) return Optional.empty();
		var kind = EntitySubtype.getMatchingSubtypes(mob).reduce((base, match) -> match).orElseThrow();
		StandPower stand = StandPower.get(mob);
		boolean hasStand = stand != null && stand.hasPower();
		Component name = mob.hasCustomName() ? shortName(mob.getCustomName().getString()) : kind.getDescription();
		LifeformGene gene = new LifeformGene(UUID.randomUUID(), kind.getId().toString(), name,
				hasStand ? stand.getPowerType().getId() : null, hasStand ? stand.getResolveLevel() : 0,
				appearance(mob), user.level().getGameTime());
		GoldExperienceLifeformState state = GoldExperienceLifeformState.get(player);
		state.rememberGene(gene);
		state.learnLifeformsForEntity(mob, user.level());
		return Optional.of(gene);
	}

	public static List<LifeformGene> library(Player player) {
		return GoldExperienceLifeformState.get(player).genes();
	}

	public static boolean forget(Player player, UUID id) {
		return !player.level().isClientSide() && GoldExperienceLifeformState.get(player).forgetGene(id);
	}

	private static Component shortName(String text) {
		return Component.literal(text.substring(0, Math.min(text.length(), 256)));
	}

	private static boolean vanillaVariant(Mob mob) {
		return mob instanceof VariantHolder<?> && EntityType.getKey(mob.getType()).getNamespace().equals("minecraft");
	}

	private static CompoundTag appearance(Mob mob) {
		CompoundTag data = new CompoundTag();
		if (mob instanceof AgeableMob ageable && ageable.isBaby()) data.putBoolean("Baby", true);
		if (vanillaVariant(mob)) {
			CompoundTag own = mob.saveWithoutId(new CompoundTag());
			CompoundTag variant = new CompoundTag();
			for (String key : VARIANT_KEYS) {
				var value = own.get(key);
				if (value instanceof NumericTag || value instanceof StringTag && value.getAsString().length() <= 256) {
					variant.put(key, value.copy());
				}
			}
			if (!variant.isEmpty()) data.put("Variant", variant);
		}
		LifeformKindRule rule = LifeformKindRules.ruleFor(mob.getType());
		if (rule != null) {
			CompoundTag extra = rule.copyData(mob);
			if (extra != null && !extra.isEmpty()) {
				data.put("ModAppearance", extra.copy());
				if (data.sizeInBytes() > LifeformGene.MAX_APPEARANCE_BYTES) data.remove("ModAppearance");
			}
		}
		return data;
	}

	public static void applyAppearance(Mob mob, LifeformGene gene) {
		CompoundTag data = gene.appearance();
		CompoundTag variant = data.getCompound("Variant");
		if (vanillaVariant(mob) && !variant.isEmpty()) {
			CompoundTag own = mob.saveWithoutId(new CompoundTag());
			for (String key : VARIANT_KEYS) {
				var value = variant.get(key);
				if (value instanceof NumericTag || value instanceof StringTag) own.put(key, value.copy());
			}
			mob.load(own);
		}
		if (mob instanceof AgeableMob ageable) ageable.setBaby(data.getBoolean("Baby"));
		LifeformKindRule rule = LifeformKindRules.ruleFor(mob.getType());
		if (rule != null) rule.applyCopyData(mob, data.getCompound("ModAppearance"));
		mob.setCustomName(gene.name().copy());
	}
}
