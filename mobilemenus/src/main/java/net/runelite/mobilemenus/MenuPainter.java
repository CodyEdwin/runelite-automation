package net.runelite.mobilemenus;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;

/** Draws the scaled context menu and the cover that hides the native menu underneath. */
final class MenuPainter
{
	private static final Color BACKGROUND = new Color(20, 22, 28);
	private static final Color HEADER_BACKGROUND = new Color(38, 42, 52);
	private static final Color BORDER = new Color(118, 124, 140);
	private static final Color TEXT = new Color(244, 245, 250);
	private static final Color TARGET = new Color(182, 188, 200);
	private static final Color HEADER_TEXT = new Color(242, 207, 116);
	private static final Color HOVER = new Color(54, 79, 116);
	private static final Color STRIPE = new Color(255, 255, 255, 9);
	private static final Color SUBMENU = new Color(150, 170, 205);

	private MenuPainter()
	{
	}

	static void paint(Graphics2D g, MenuLayout l, MobileMenusConfig config, int mouseX, int mouseY)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

		Color bg = new Color(BACKGROUND.getRed(), BACKGROUND.getGreen(), BACKGROUND.getBlue(),
			Math.max(120, config.backgroundOpacity()));

		// Hide the native menu and its shadow. The replacement is normally larger than the
		// native menu, so the union rectangle is only a few pixels wider.
		g.setColor(bg);
		g.fillRect(l.cover.x, l.cover.y, l.cover.width, l.cover.height);

		g.setColor(new Color(0, 0, 0, 120));
		g.fillRoundRect(l.x - 4, l.y - 4, l.width + 8, l.height + 8, 16, 16);
		g.setColor(bg);
		g.fillRoundRect(l.x, l.y, l.width, l.height, 12, 12);

		if (l.header)
		{
			g.setColor(new Color(HEADER_BACKGROUND.getRed(), HEADER_BACKGROUND.getGreen(),
				HEADER_BACKGROUND.getBlue(), Math.max(160, config.backgroundOpacity())));
			g.fillRoundRect(l.x, l.y, l.width, l.headerHeight, 12, 12);
			g.fillRect(l.x, l.y + l.headerHeight - 10, l.width, 10);
			g.setFont(l.headerFont);
			g.setColor(HEADER_TEXT);
			FontMetrics hm = g.getFontMetrics();
			String title = "Choose Option";
			g.drawString(title, l.x + (l.width - hm.stringWidth(title)) / 2,
				l.y + (l.headerHeight + hm.getAscent() - hm.getDescent()) / 2);
			g.setColor(new Color(255, 255, 255, 32));
			g.drawLine(l.x + 8, l.y + l.headerHeight - 1, l.x + l.width - 8, l.y + l.headerHeight - 1);
		}

		int hover = hoveredRow(l, config, mouseX, mouseY);
		for (int i = 0; i < l.items.size(); i++)
		{
			MenuLayout.Item item = l.items.get(i);
			int rowY = l.y + l.headerHeight + i * l.rowHeight;
			if (i == hover)
			{
				g.setColor(HOVER);
				g.fillRect(l.x + 2, rowY, l.width - 4, l.rowHeight);
			}
			else if (i % 2 == 1)
			{
				g.setColor(STRIPE);
				g.fillRect(l.x + 2, rowY, l.width - 4, l.rowHeight);
			}

			int textX = l.x + l.padding;
			int baseline = rowY + (l.rowHeight + g.getFontMetrics(l.optionFont).getAscent()
				- g.getFontMetrics(l.optionFont).getDescent()) / 2;
			if (item.option.isEmpty())
			{
				g.setFont(l.targetFont);
				g.setColor(TEXT);
				g.drawString(item.target, textX,
					rowY + (l.rowHeight + g.getFontMetrics(l.targetFont).getAscent()
						- g.getFontMetrics(l.targetFont).getDescent()) / 2);
				continue;
			}

			g.setFont(l.optionFont);
			g.setColor(TEXT);
			g.drawString(item.option, textX, baseline);

			int optionWidth = g.getFontMetrics(l.optionFont).stringWidth(item.option);
			int targetX = textX + optionWidth + l.gap;
			int submenuWidth = item.submenu ? l.gap + g.getFontMetrics(l.headerFont).stringWidth(">") : 0;
			int available = l.x + l.width - l.padding - submenuWidth - targetX;
			if (!item.target.isEmpty() && available > 0)
			{
				g.setFont(l.targetFont);
				String target = fit(g.getFontMetrics(l.targetFont), item.target, available);
				g.setColor(TARGET);
				g.drawString(target, targetX, baseline);
			}
			if (item.submenu)
			{
				g.setFont(l.headerFont);
				g.setColor(SUBMENU);
				g.drawString(">", l.x + l.width - l.padding - g.getFontMetrics(l.headerFont).stringWidth(">"),
					baseline);
			}
		}

		g.setStroke(new BasicStroke(2f));
		g.setColor(BORDER);
		g.drawRoundRect(l.x, l.y, l.width, l.height, 12, 12);
		g.setStroke(new BasicStroke(1f));

		// Scroll indicators use simple triangles so they render on every platform.
		if (l.scroll > 0)
		{
			Polygon up = new Polygon();
			up.addPoint(l.x + l.width - l.padding, l.y + l.headerHeight / 2 + 5);
			up.addPoint(l.x + l.width - l.padding - 8, l.y + l.headerHeight / 2 + 5);
			up.addPoint(l.x + l.width - l.padding - 4, l.y + l.headerHeight / 2 - 3);
			g.setColor(SUBMENU);
			g.fillPolygon(up);
		}
		if (l.totalEntries > l.scroll + l.items.size())
		{
			Polygon down = new Polygon();
			int by = l.y + l.height - 7;
			down.addPoint(l.x + l.width - l.padding, by);
			down.addPoint(l.x + l.width - l.padding - 8, by);
			down.addPoint(l.x + l.width - l.padding - 4, by + 7);
			g.setColor(SUBMENU);
			g.fillPolygon(down);
		}
	}

	private static int hoveredRow(MenuLayout l, MobileMenusConfig config, int mouseX, int mouseY)
	{
		if (!config.highlightHovered() || !l.bounds.contains(mouseX, mouseY) || mouseY < l.y + l.headerHeight)
		{
			return -1;
		}
		int row = (mouseY - l.y - l.headerHeight) / l.rowHeight;
		return row >= 0 && row < l.items.size() ? row : -1;
	}

	private static String fit(FontMetrics metrics, String text, int maxWidth)
	{
		if (metrics.stringWidth(text) <= maxWidth)
		{
			return text;
		}
		String ellipsis = "...";
		int available = Math.max(0, maxWidth - metrics.stringWidth(ellipsis));
		int end = text.length();
		while (end > 0 && metrics.stringWidth(text.substring(0, end)) > available)
		{
			end--;
		}
		return text.substring(0, Math.max(0, end)) + ellipsis;
	}
}
