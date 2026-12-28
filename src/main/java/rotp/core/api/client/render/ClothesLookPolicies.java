package rotp.core.api.client.render;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesLayer;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesRSExtension;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * Owner-keyed policies on whose clothes a wearer is drawn in. The clothes layer draws on every humanoid by itself, so a
 * disguise without a policy still shows the wearer's own clothes and gives him away. The first policy with an answer
 * decides, for the body and for the sleeve of the first-person arm; an armor piece the wearer's hidden clothes would have
 * covered is drawn again.
 */
public final class ClothesLookPolicies {
	private static final Object LOCK = new Object();
	private static final Map<ResourceLocation, Entry> REGISTERED = new LinkedHashMap<>();
	private static volatile List<Entry> snapshot = List.of();
	private static final Map<ResourceLocation, ClothesCoverPolicy> COVERS = new ConcurrentHashMap<>();

	private ClothesLookPolicies() {}

	/**
	 * Client setup. Registers what lies over the clothes of a wearer who is drawn as himself. The clothes under it are not
	 * drawn, on the body and on the first-person arm, and no longer hide the armor worn in their slot.
	 *
	 * @throws IllegalStateException if the owner has registered one already
	 */
	public static void registerCover(ResourceLocation owner, ClothesCoverPolicy policy) {
		if (COVERS.putIfAbsent(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(policy, "policy")) != null) {
			throw new IllegalStateException("A clothes cover policy is already registered as " + owner);
		}
	}

	/** The slots whose clothes are not drawn because something covers them; none on a disguise, which wears its own. */
	@ApiStatus.Internal
	public static Set<ClothesSlotType> covered(LivingEntity wearer, boolean firstPerson) {
		if (COVERS.isEmpty() || resolve(wearer, firstPerson) != null) return Set.of();
		Set<ClothesSlotType> covered = EnumSet.noneOf(ClothesSlotType.class);
		COVERS.forEach((owner, policy) -> {
			try {
				covered.addAll(policy.covered(wearer, firstPerson));
			}
			catch (RuntimeException | LinkageError error) {
				JojoMod.getLogger().error("Clothes cover policy {} failed; asking the others.", owner, error);
			}
		});
		return covered;
	}

	/** @throws IllegalStateException if the owner is already registered */
	public static Registration register(ResourceLocation owner, ClothesLookPolicy policy) {
		Entry entry = new Entry(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(policy, "policy"));
		synchronized (LOCK) {
			if (REGISTERED.putIfAbsent(owner, entry) != null) {
				throw new IllegalStateException("A clothes look policy is already registered as " + owner);
			}
			snapshot = List.copyOf(REGISTERED.values());
		}
		return new Registration(entry);
	}

	/**
	 * Hides the outer skin layer of a disguise's own model where the clothes drawn now cover it, as the core does with the
	 * wearer's model, and the parts that are away from the wearer's body. Call it from a render layer, after making the
	 * model's parts visible.
	 */
	public static void hideCoveredOuterLayer(PlayerModel<?> disguise) {
		HumanoidClothesLayer.disablePlayerOuterLayer(disguise, HumanoidClothesRSExtension.getCurRenderData());
		for (ScopedHumanoidArmorVisibility.Part part : ScopedHumanoidArmorVisibility.Part.values()) {
			if (ScopedHumanoidArmorVisibility.isPartAway(part)) {
				part.setVisible(disguise, false);
			}
		}
		disguise.jacket.visible &= disguise.body.visible;
		disguise.leftSleeve.visible &= disguise.leftArm.visible;
		disguise.rightSleeve.visible &= disguise.rightArm.visible;
		disguise.leftPants.visible &= disguise.leftLeg.visible;
		disguise.rightPants.visible &= disguise.rightLeg.visible;
	}

	/**
	 * The skin others see on that player: of the player a disguise makes him look like, else his own. Also his own once
	 * the other one has left the server, whose skin this client then no longer knows. For the render thread, for a part
	 * drawn away from the body.
	 */
	public static PlayerSkin shownSkin(AbstractClientPlayer wearer) {
		ClothesLook look = resolve(wearer, false);
		var connection = Minecraft.getInstance().getConnection();
		var shown = look != null && look.player() != null && connection != null ? connection.getPlayerInfo(look.player()) : null;
		return shown != null ? shown.getSkin() : wearer.getSkin();
	}

	/** @return null if the wearer is drawn in his own clothes */
	@ApiStatus.Internal
	@Nullable
	public static ClothesLook resolve(LivingEntity wearer, boolean firstPerson) {
		for (Entry entry : snapshot) {
			try {
				ClothesLook look = entry.policy().look(wearer, firstPerson);
				if (look != null) {
					return look;
				}
			}
			catch (RuntimeException | LinkageError error) {
				JojoMod.getLogger().error("Clothes look policy {} failed; asking the later ones.", entry.owner(), error);
			}
		}
		return null;
	}

	/** The entity whose clothes are drawn on that body, or null for none. */
	@ApiStatus.Internal
	@Nullable
	public static LivingEntity shownOwner(LivingEntity wearer) {
		ClothesLook look = resolve(wearer, false);
		return look != null ? look.owner() : wearer;
	}

	static void resetForTests() {
		synchronized (LOCK) {
			REGISTERED.clear();
			snapshot = List.of();
		}
		COVERS.clear();
	}

	public static final class Registration implements AutoCloseable {
		private final Entry entry;

		private Registration(Entry entry) {
			this.entry = entry;
		}

		public ResourceLocation owner() {
			return entry.owner();
		}

		@Override
		public void close() {
			synchronized (LOCK) {
				REGISTERED.remove(entry.owner(), entry);
				snapshot = List.copyOf(REGISTERED.values());
			}
		}
	}

	private record Entry(ResourceLocation owner, ClothesLookPolicy policy) {}
}
