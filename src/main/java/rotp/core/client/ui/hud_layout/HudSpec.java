package rotp.core.client.ui.hud_layout;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

/**
 * A HUD element as the layout knows it: its persistent id, the module it belongs to, where it hangs, its box at the
 * default place, when it shows, and where it packs. Immutable; made with {@link #builder}.
 * <p>
 * {@link Builder#visible} must be the very test the element's drawer makes, so that what the layout keeps room for is
 * what is drawn (CS-21).
 */
public final class HudSpec {
	public static final String CORE = "jojo_ripples";
	private static final BooleanSupplier NEVER = () -> false;
	private static final BooleanSupplier ALWAYS = () -> true;

	private final String id;
	private final String module;
	private final String nameKey;
	@Nullable private final String hintKey;
	private final HudAnchor anchor;
	private final HudBoxSource box;
	private final HudBoxSource reserved;
	@Nullable private final HudBoxSource compact;
	private final BooleanSupplier visible;
	private final BooleanSupplier relevant;
	@Nullable private final HudStack stack;
	private final HudTier tier;
	private final int xpSlot;
	@Nullable private final HudRef statusRow;
	private final Set<String> tags;
	@Nullable private final HudPreview preview;
	private final boolean scalable;
	private final boolean bossBarRows;
	private final List<String> aliases;

	private HudSpec(Builder builder) {
		this.id = builder.id;
		this.module = builder.module;
		this.nameKey = builder.nameKey != null ? builder.nameKey : defaultNameKey(builder.id);
		this.hintKey = builder.hintKey;
		this.anchor = builder.anchor;
		this.box = builder.box;
		this.reserved = builder.reserved != null ? builder.reserved : builder.box;
		this.compact = builder.compact;
		this.visible = builder.visible;
		this.relevant = builder.relevant;
		this.stack = builder.stack;
		this.tier = builder.tier;
		this.xpSlot = builder.xpSlot;
		this.statusRow = builder.statusRow;
		this.tags = Set.copyOf(builder.tags);
		this.preview = builder.preview;
		this.scalable = builder.scalable;
		this.bossBarRows = builder.bossBarRows;
		this.aliases = List.copyOf(builder.aliases);
	}

	/** {@code id} is {@code namespace:path}, never renamed once players may have saved it; {@code module} is a mod id. */
	public static Builder builder(String id, String module) {
		return new Builder(id, module);
	}

	public Builder toBuilder() {
		Builder builder = new Builder(id, module);
		builder.nameKey = nameKey;
		builder.hintKey = hintKey;
		builder.anchor = anchor;
		builder.box = box;
		builder.reserved = reserved;
		builder.compact = compact;
		builder.visible = visible;
		builder.relevant = relevant;
		builder.stack = stack;
		builder.tier = tier;
		builder.xpSlot = xpSlot;
		builder.statusRow = statusRow;
		builder.tags.addAll(tags);
		builder.preview = preview;
		builder.scalable = scalable;
		builder.bossBarRows = bossBarRows;
		builder.aliases.addAll(aliases);
		return builder;
	}

	/** {@code namespace.hud_layout.element.path}, the name the settings list shows. */
	public static String defaultNameKey(String id) {
		int colon = id.indexOf(':');
		return id.substring(0, colon) + ".hud_layout.element." + id.substring(colon + 1).replace('/', '.');
	}

	/** Lowercase {@code namespace:path}, as resource locations are: what storage accepts as a key. */
	public static boolean isValidId(@Nullable String id) {
		if (id == null) {
			return false;
		}
		int colon = id.indexOf(':');
		if (colon <= 0 || colon == id.length() - 1 || id.indexOf(':', colon + 1) >= 0) {
			return false;
		}
		for (int i = 0; i < id.length(); i++) {
			char c = id.charAt(i);
			boolean plain = c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '-';
			if (!plain && !(c == '/' && i > colon) && i != colon) {
				return false;
			}
		}
		return true;
	}

	public String id() {
		return id;
	}

	public String module() {
		return module;
	}

	public boolean isCore() {
		return CORE.equals(module);
	}

	public String nameKey() {
		return nameKey;
	}

	@Nullable
	public String hintKey() {
		return hintKey;
	}

	public HudAnchor anchor() {
		return anchor;
	}

	public HudBox box(HudFrame frame) {
		return box.box(frame);
	}

	public HudBox reserved(HudFrame frame) {
		return reserved.box(frame);
	}

	/** Its other shape this frame ({@link Builder#compact}), or null for none. */
	@Nullable
	public HudBox compact(HudFrame frame) {
		return compact != null ? compact.box(frame) : null;
	}

	public boolean visible() {
		return visible.getAsBoolean();
	}

	public boolean relevant() {
		return relevant.getAsBoolean();
	}

	@Nullable
	public HudStack stack() {
		return stack;
	}

	public HudTier tier() {
		return tier;
	}

	/** The XP slot priority, 1 highest; 0 for an element that does not take the slot. */
	public int xpSlot() {
		return xpSlot;
	}

	@Nullable
	public HudRef statusRow() {
		return statusRow;
	}

	public Set<String> tags() {
		return tags;
	}

	@Nullable
	public HudPreview preview() {
		return preview;
	}

	public boolean scalable() {
		return scalable;
	}

	/** Whether it draws boss bars that continue vanilla's ({@link Builder#bossBarRows}). */
	public boolean bossBarRows() {
		return bossBarRows;
	}

	/** Ids an entry may have been saved under before this one (an add-on's element before it was migrated). */
	public List<String> aliases() {
		return aliases;
	}

	@Override
	public String toString() {
		return "HudSpec[" + id + "]";
	}

	public static final class Builder {
		private final String id;
		private final String module;
		@Nullable private String nameKey;
		@Nullable private String hintKey;
		private HudAnchor anchor = HudAnchor.TOP_LEFT;
		private HudBoxSource box = frame -> HudBox.EMPTY;
		@Nullable private HudBoxSource reserved;
		@Nullable private HudBoxSource compact;
		private BooleanSupplier visible = NEVER;
		private BooleanSupplier relevant = ALWAYS;
		@Nullable private HudStack stack;
		private HudTier tier = HudTier.PERSISTENT;
		private int xpSlot;
		@Nullable private HudRef statusRow;
		private final Set<String> tags = new LinkedHashSet<>();
		@Nullable private HudPreview preview;
		private boolean scalable = true;
		private boolean bossBarRows;
		private final List<String> aliases = new ArrayList<>();

		private Builder(String id, String module) {
			if (!isValidId(id)) {
				throw new IllegalArgumentException("A HUD element id is a lowercase namespace:path: " + id);
			}
			this.id = id;
			this.module = Objects.requireNonNull(module);
		}

		public Builder name(String langKey) {
			this.nameKey = langKey;
			return this;
		}

		public Builder hint(@Nullable String langKey) {
			this.hintKey = langKey;
			return this;
		}

		public Builder anchor(HudAnchor anchor) {
			this.anchor = Objects.requireNonNull(anchor);
			return this;
		}

		public Builder box(HudBoxSource box) {
			this.box = Objects.requireNonNull(box);
			return this;
		}

		/** A box larger than the drawn one that packing keeps free, so that a part that flickers moves nothing. */
		public Builder reserved(@Nullable HudBoxSource reserved) {
			this.reserved = reserved;
			return this;
		}

		/**
		 * Another shape of a member of a stack that goes down, for a wide part that something at the top would push down with
		 * the whole member. Packing takes it, drawn and kept free, where the member then ends higher
		 * ({@link HudLayout#compacted}); a member the player placed keeps its first shape. The source may give null for none.
		 */
		public Builder compact(@Nullable HudBoxSource compact) {
			this.compact = compact;
			return this;
		}

		public Builder visible(BooleanSupplier visible) {
			this.visible = Objects.requireNonNull(visible);
			return this;
		}

		/** Whether this player can ever see it (owns the power, the Stand...); the editor previews only these. */
		public Builder relevant(BooleanSupplier relevant) {
			this.relevant = Objects.requireNonNull(relevant);
			return this;
		}

		public Builder stack(@Nullable HudStack stack, HudTier tier) {
			this.stack = stack;
			this.tier = Objects.requireNonNull(tier);
			return this;
		}

		public Builder xpSlot(int priority) {
			if (priority < 1) {
				throw new IllegalArgumentException("XP slot priorities start at 1: " + priority);
			}
			this.xpSlot = priority;
			return this;
		}

		/** A member of a vanilla status column ({@link HudRef#STATUS_LEFT} or {@link HudRef#STATUS_RIGHT}). */
		public Builder statusRow(@Nullable HudRef side) {
			this.statusRow = side;
			return this;
		}

		/** Who can see it, for the contract test only: {@code any}, {@code stand}, {@code stand:x}, {@code power:x}. */
		public Builder tags(String... tags) {
			this.tags.addAll(List.of(tags));
			return this;
		}

		public Builder preview(@Nullable HudPreview preview) {
			this.preview = preview;
			return this;
		}

		public Builder scalable(boolean scalable) {
			this.scalable = scalable;
			return this;
		}

		/**
		 * A {@link HudStack#TOP_CENTRE} member that draws boss bars under vanilla's: its rows are placed first, right under
		 * them (vanilla's never move), and everything else keeps off them; only where the bars' column at the top left would
		 * then have no room do they stand aside, so they are drawn at their placement.
		 */
		public Builder bossBarRows() {
			this.bossBarRows = true;
			return this;
		}

		public Builder aliases(String... ids) {
			for (String alias : ids) {
				if (isValidId(alias)) {
					this.aliases.add(alias);
				}
			}
			return this;
		}

		public HudSpec build() {
			if (bossBarRows && stack != HudStack.TOP_CENTRE) {
				throw new IllegalArgumentException("Boss bar rows are a TOP_CENTRE member: " + id);
			}
			if (compact != null && (stack == null || stack.direction() != HudStack.Direction.DOWN)) {
				throw new IllegalArgumentException("Only a member of a stack that goes down has a compact shape: " + id);
			}
			return new HudSpec(this);
		}
	}
}
