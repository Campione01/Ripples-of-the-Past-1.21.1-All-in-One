package rotp.core.api.creature;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import rotp.core.network.s2c.TrTargetMarksPacket;
import rotp.core.subsystems.creature.CoreBondProviders;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The owner's view of his creatures (owner: 「被玩家創造的生物/轉化的恐龍在未永久存在前在黃體/駭人惡獸玩家眼裏自帶相應主題色輪廓且可穿牆顯示」):
 * a creature whose bond source has a theme colour here is drawn, for its owner only, with an outline of that colour
 * through walls while its bond lasts; while it hides (Disguise) its icon floats over its hiding place instead. Register
 * the colour of a bond source on both sides, before the creatures exist (the mod's constructor). Other beings may be
 * marked for one player alone ({@link #markFor}: what his scouts spotted), outlined the same way for a while.
 */
public final class CreatureOutlines {
	/** Gold Experience's gold. */
	public static final int GOLD_EXPERIENCE_RGB = 0xF5C542;
	/** The red of the foes a player's creatures spotted for him (Scout). */
	public static final int FOE_RGB = 0xE03C3C;
	/** At most this many beings in one {@link #markFor}; the rest are left out. */
	public static final int MAX_MARKS = 64;
	/** A mark lasts at most this long (ticks). */
	public static final int MAX_MARK_TICKS = 1200;
	private static final Map<ResourceLocation, Integer> THEMES = new ConcurrentHashMap<>();

	static {
		registerTheme(CoreBondProviders.GOLD_EXPERIENCE, GOLD_EXPERIENCE_RGB);
	}

	private CreatureOutlines() {}

	/** @throws IllegalStateException for a bond source that has a colour already */
	public static void registerTheme(ResourceLocation bondSource, int rgb) {
		Objects.requireNonNull(bondSource, "bondSource");
		if (THEMES.putIfAbsent(bondSource, rgb & 0xFFFFFF) != null) {
			throw new IllegalStateException("Duplicate creature outline theme: " + bondSource);
		}
	}

	@Nullable
	public static Integer themeOf(ResourceLocation bondSource) {
		return THEMES.get(bondSource);
	}

	/**
	 * On the server: outlines these beings for the viewer alone, through walls, in the colour for the ticks (at most
	 * {@link #MAX_MARKS} of them and {@link #MAX_MARK_TICKS}); nobody else sees it and the beings are not changed.
	 */
	public static void markFor(ServerPlayer viewer, Collection<? extends Entity> beings, int ticks, int rgb) {
		if (beings.isEmpty() || ticks <= 0) {
			return;
		}
		int[] ids = beings.stream().limit(MAX_MARKS).mapToInt(Entity::getId).toArray();
		PacketDistributor.sendToPlayer(viewer, new TrTargetMarksPacket(ids, Math.min(ticks, MAX_MARK_TICKS), rgb & 0xFFFFFF));
	}
}
