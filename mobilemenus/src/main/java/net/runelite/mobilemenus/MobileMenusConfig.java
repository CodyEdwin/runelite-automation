package net.runelite.mobilemenus;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

/**
 * Settings for the mobile-style context menu. The native RuneLite menu is rendered
 * by the game client at a fixed 15 px row height, so this plugin draws a larger
 * replacement overlay and routes clicks to the native entries.
 */
@ConfigGroup(MobileMenusConfig.GROUP)
public interface MobileMenusConfig extends Config
{
	String GROUP = "mobilemenus";

	@ConfigItem(
		keyName = "scale",
		name = "Menu scale (%)",
		description = "How much larger to draw the right-click menu. 100% matches the native size.",
		position = 0
	)
	@Range(min = 100, max = 300)
	default int scale()
	{
		return 175;
	}

	@ConfigItem(
		keyName = "backgroundOpacity",
		name = "Background opacity",
		description = "Opacity of the replacement menu background (255 = fully opaque).",
		position = 1
	)
	@Range(min = 120, max = 255)
	default int backgroundOpacity()
	{
		return 248;
	}

	@ConfigItem(
		keyName = "showHeader",
		name = "Show header",
		description = "Draw the 'Choose Option' header above the menu entries.",
		position = 2
	)
	default boolean showHeader()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightHovered",
		name = "Highlight hovered row",
		description = "Highlight the row under the mouse pointer.",
		position = 3
	)
	default boolean highlightHovered()
	{
		return true;
	}

	@ConfigItem(
		keyName = "closeOnSelect",
		name = "Close after selecting",
		description = "Consume the click after running the selected option so the native menu closes.",
		position = 4
	)
	default boolean closeOnSelect()
	{
		return true;
	}
}
