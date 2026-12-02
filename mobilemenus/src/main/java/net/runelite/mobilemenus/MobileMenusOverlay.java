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

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!client.isMenuOpen())
		{
			plugin.setLayout(null);
			return null;
		}
		MenuLayout layout = MenuLayout.from(client, config, graphics);
		plugin.setLayout(layout);
		if (layout == null)
		{
			return null;
		}
		Point mouse = client.getMouseCanvasPosition();
		int mx = mouse == null ? -1 : mouse.getX();
		int my = mouse == null ? -1 : mouse.getY();
		MenuPainter.paint(graphics, layout, config, mx, my);
		return null;
	}
}
