package net.runelite.mobilemenus;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Draws the replacement menu above the game. The native menu is drawn by the
 * client below overlays, so ALWAYS_ON_TOP lets the larger menu cover it fully.
 */
final class MobileMenusOverlay extends Overlay
{
	private final Client client;
	private final MobileMenusPlugin plugin;
	private final MobileMenusConfig config;

	@Inject
	MobileMenusOverlay(Client client, MobileMenusPlugin plugin, MobileMenusConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ALWAYS_ON_TOP);
		setPriority(Overlay.PRIORITY_HIGH);
	}

	private boolean wasMenuOpen;

	@Override
	public Dimension render(Graphics2D graphics)
	{
		MenuLayout layout;
		if (client.isMenuOpen())
		{
			if (plugin.isSuppressing())
			{
				wasMenuOpen = true;
				return null;
			}
			// Freeze the menu at the moment it opens. Rebuilding it every frame while the
			// finger moves changed the row order/height under the finger and could make the
			// native menu close.
			if (!wasMenuOpen || plugin.getLayout() == null)
			{
				plugin.setLayout(MenuLayout.from(client, config, graphics));
			}
			wasMenuOpen = true;
			layout = plugin.getLayout();
		}
		else
		{
			plugin.clearSuppress();
			wasMenuOpen = false;
			layout = plugin.isLayoutFresh() ? plugin.getLayout() : null;
		}
		if (layout == null)
		{
			plugin.clearLayout();
			return null;
		}
		Point mouse = client.getMouseCanvasPosition();
		int mx = mouse == null ? -1 : mouse.getX();
		int my = mouse == null ? -1 : mouse.getY();
		MenuPainter.paint(graphics, layout, config, mx, my);
		return null;
	}
}
