package rotp.core.client.ui.hud_layout;

import java.util.List;

import org.jetbrains.annotations.ApiStatus;

/**
 * A module's element specs for the layout contract tests, found with ServiceLoader. The game itself registers specs
 * through {@link HudLayout#register}.
 */
@ApiStatus.Internal
public interface HudSpecProvider {
	List<HudSpec> specs();
}
