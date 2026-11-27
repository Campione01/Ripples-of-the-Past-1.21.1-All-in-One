package rotp.core.mechanics;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.entity.EntityWeaknesses.Definition;
import rotp.core.api.entity.EntityWeaknesses.Grade;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.impl.powers.vampirism.VampirismUtil;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;

/** Weaknesses whose effects are implemented by the core. */
public final class CoreWeaknesses {
	public static final ResourceLocation SUNLIGHT = JojoMod.resLoc("sunlight");
	public static final ResourceLocation ULTRAVIOLET = JojoMod.resLoc("ultraviolet");
	public static final ResourceLocation HAMON = JojoMod.resLoc("hamon");
	public static final ResourceLocation IRON_GOLEM_AGGRO = JojoMod.resLoc("iron_golem_aggro");
	public static final ResourceLocation RESOLVE_VULNERABILITY = JojoMod.resLoc("resolve_vulnerability");
	public static final ResourceLocation HALF = JojoMod.resLoc("half");
	public static final ResourceLocation FULL = JojoMod.resLoc("full");
	private static final Grade REMOVE = new Grade(FULL, Component.translatable("weakness.jojo_ripples.grade.full"));

	private CoreWeaknesses() {}

	public static void register() {
		String attachment = JojoMod.resLoc("weakness_suppressions").toString();
		HistoryPreservation.keepPlayerAttachments(attachment);
		HistoryPreservation.keepEntityAttachments(attachment);
		EntityWeaknesses.register(new Definition(SUNLIGHT, name(SUNLIGHT), SunWeakness::hasSunWeakness,
				List.of(REMOVE), (entity, grade) -> entity.removeEffect(ModStatusEffects.VAMPIRE_SUN_BURN)));
		registerFull(ULTRAVIOLET, JojoDefinitions::isUndeadOrVampiric);
		EntityWeaknesses.register(new Definition(HAMON, name(HAMON), JojoDefinitions::hasHamonWeakness, List.of(
				new Grade(HALF, Component.translatable("weakness.jojo_ripples.grade.half")),
				new Grade(FULL, Component.translatable("weakness.jojo_ripples.grade.hamon_full"))),
				(entity, grade) -> {
					if (FULL.equals(grade)) {
						entity.removeEffect(ModStatusEffects.HAMON_SPREAD);
					}
				}));
		registerFull(IRON_GOLEM_AGGRO, VampirismUtil::hasIronGolemWeakness);
		registerFull(RESOLVE_VULNERABILITY, CoreWeaknesses::hasResolveVulnerability);
	}

	private static void registerFull(ResourceLocation id, Predicate<LivingEntity> applies) {
		EntityWeaknesses.register(new Definition(id, name(id), applies, List.of(REMOVE)));
	}

	private static Component name(ResourceLocation id) {
		return Component.translatable("weakness.jojo_ripples." + id.getPath());
	}

	public static boolean isRemoved(LivingEntity entity, ResourceLocation id) {
		return FULL.equals(EntityWeaknesses.activeGrade(entity, id));
	}

	public static boolean hasResolveVulnerability(LivingEntity entity) {
		PlayerPower playerPower = PlayerPower.get(entity);
		return playerPower != null && playerPower.getPowerType() == ModPlayerPowers.VAMPIRISM.get();
	}
}
