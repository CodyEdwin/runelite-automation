package net.runelite.mobilemenus;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.client.util.Text;

/**
 * Geometry for one rendered mobile-style context menu.
 *
 * <p>The native menu is still the source of truth for entries; this layout is a
 * scaled projection of the same visible rows. Keeping the native order means a
 * click on a row can be mapped back to the exact native menu row and executed by
 * the client in the normal way.</p>
 */
final class MenuLayout
{
	static final int NATIVE_HEADER_HEIGHT = 19;
	static final int NATIVE_ROW_HEIGHT = 15;

	static final class Item
	{
		final MenuEntry entry;
		final int nativeIndex;
		final String option;
		final String target;
		final boolean submenu;
		final MenuAction type;
		final int identifier;
		final int param0;
		final int param1;
		final int itemId;

		Item(MenuEntry entry, int nativeIndex, String option, String target, boolean submenu)
		{
			this.entry = entry;
			this.nativeIndex = nativeIndex;
			this.option = option == null ? "" : option;
			this.target = target == null ? "" : target;
			this.submenu = submenu;
			// Snapshot the action fields: the client reuses/resets MenuEntry objects once
			// the native menu closes, and the sticky menu must still execute the action.
			this.type = entry.getType();
			this.identifier = entry.getIdentifier();
			this.param0 = entry.getParam0();
			this.param1 = entry.getParam1();
			this.itemId = entry.getItemId();
		}
	}

	final List<Item> items = new ArrayList<>();
	final Rectangle bounds;
	final Rectangle cover;
	final Rectangle nativeBounds;
	final Font optionFont, targetFont, headerFont;
	final int x, y, width, height, headerHeight, rowHeight, padding, gap;
	final int totalEntries, scroll;
	final boolean header;

	private MenuLayout(int x, int y, int width, int height, int headerHeight, int rowHeight,
		int padding, int gap, Font optionFont, Font targetFont, Font headerFont, boolean header,
		int totalEntries, int scroll, Rectangle nativeBounds)
	{
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.headerHeight = headerHeight;
		this.rowHeight = rowHeight;
		this.padding = padding;
		this.gap = gap;
		this.optionFont = optionFont;
		this.targetFont = targetFont;
		this.headerFont = headerFont;
		this.header = header;
		this.totalEntries = totalEntries;
		this.scroll = scroll;
		this.nativeBounds = nativeBounds;
		this.bounds = new Rectangle(x, y, width, height);
		int cx = Math.min(nativeBounds.x, x) - 6;
		int cy = Math.min(nativeBounds.y, y) - 6;
		int cx2 = Math.max(nativeBounds.x + nativeBounds.width, x + width) + 6;
		int cy2 = Math.max(nativeBounds.y + nativeBounds.height, y + height) + 6;
		this.cover = new Rectangle(cx, cy, Math.max(1, cx2 - cx), Math.max(1, cy2 - cy));
	}

	static MenuLayout from(Client client, MobileMenusConfig config, Graphics2D graphics)
	{
		MenuEntry[] entries = client.getMenu().getMenuEntries();
		if (entries.length == 0 || client.getCanvas() == null)
		{
			return null;
		}
		java.awt.Dimension real = client.getRealDimensions();
		int canvasW = Math.max(1, real != null && real.width > 0 ? real.width : client.getCanvas().getWidth());
		int canvasH = Math.max(1, real != null && real.height > 0 ? real.height : client.getCanvas().getHeight());
		float scale = Math.max(0.75f, Math.min(2.5f, config.scale() / 100f));

		int nativeX = client.getMenuX();
		int nativeY = client.getMenuY();
		int nativeW = Math.max(1, client.getMenuWidth());
		int nativeH = Math.max(1, client.getMenuHeight());
		Rectangle nativeBounds = new Rectangle(nativeX, nativeY, nativeW, nativeH);

		int nativeRows = Math.max(1, Math.min(entries.length,
			(nativeH - NATIVE_HEADER_HEIGHT) / NATIVE_ROW_HEIGHT));
		int scroll = Math.max(0, client.getMenuScroll());
		scroll = Math.min(scroll, Math.max(0, entries.length - nativeRows));
		int rows = Math.min(nativeRows, entries.length - scroll);
		if (rows <= 0)
		{
			return null;
		}

		int optionSize = Math.max(11, Math.round(14.5f * scale));
		int targetSize = Math.max(10, Math.round(13f * scale));
		int headerSize = Math.max(11, Math.round(12.5f * scale));
		Font optionFont = new Font(Font.SANS_SERIF, Font.BOLD, optionSize);
		Font targetFont = new Font(Font.SANS_SERIF, Font.PLAIN, targetSize);
		Font headerFont = new Font(Font.SANS_SERIF, Font.BOLD, headerSize);
		FontMetrics optionMetrics = graphics.getFontMetrics(optionFont);
		FontMetrics targetMetrics = graphics.getFontMetrics(targetFont);
		FontMetrics headerMetrics = graphics.getFontMetrics(headerFont);

		int padding = Math.max(7, Math.round(9f * scale));
		int gap = Math.max(4, Math.round(5f * scale));
		int rowHeight = Math.max(Math.round(14f * scale),
			Math.max(optionMetrics.getHeight(), targetMetrics.getHeight()) + Math.round(7f * scale));
		boolean showHeader = config.showHeader();
		int headerHeight = showHeader
			? Math.max(Math.round(17f * scale), headerMetrics.getHeight() + Math.round(6f * scale))
			: Math.max(3, Math.round(3f * scale));

		List<Item> visible = new ArrayList<>();
		int textWidth = 0;
		for (int r = 0; r < rows; r++)
		{
			int idx = entries.length - 1 - (scroll + r);
			if (idx < 0)
			{
				break;
			}
			MenuEntry e = entries[idx];
			String option = e.getOption() == null ? "" : Text.removeTags(e.getOption());
			String target = e.getTarget() == null ? "" : Text.removeTags(e.getTarget());
			boolean submenu = e.getSubMenu() != null;
			int w = optionMetrics.stringWidth(option);
			if (!target.isEmpty())
			{
				w += gap + targetMetrics.stringWidth(target);
			}
			if (submenu)
			{
				w += gap + headerMetrics.stringWidth(">");
			}
			textWidth = Math.max(textWidth, w);
			visible.add(new Item(e, idx, option, target, submenu));
		}
		if (visible.isEmpty())
		{
			return null;
		}

		int width = Math.max(Math.round(nativeW * scale), textWidth + padding * 2);
		width = Math.max(width, Math.round(140f * scale));
		width = Math.min(width, canvasW - 12);
		int height = headerHeight + visible.size() * rowHeight;
		int maxHeight = Math.max(rowHeight, canvasH - 12);
		if (height > maxHeight)
		{
			int fit = Math.max(1, (maxHeight - headerHeight) / rowHeight);
			while (visible.size() > fit)
			{
				visible.remove(visible.size() - 1);
			}
			height = headerHeight + visible.size() * rowHeight;
		}

		int x = nativeX;
		int y = nativeY;
		if (x + width > canvasW - 6)
		{
			x = canvasW - width - 6;
		}
		if (y + height > canvasH - 6)
		{
			y = canvasH - height - 6;
		}
		x = Math.max(6, x);
		y = Math.max(6, y);

		MenuLayout layout = new MenuLayout(x, y, width, height, headerHeight, rowHeight,
			padding, gap, optionFont, targetFont, headerFont, showHeader,
			entries.length, scroll, nativeBounds);
		layout.items.addAll(visible);
		return layout;
	}

	boolean contains(int px, int py)
	{
		return bounds.contains(px, py);
	}

	Item itemAt(int px, int py)
	{
		if (!bounds.contains(px, py) || py < y + headerHeight)
		{
			return null;
		}
		int row = (py - y - headerHeight) / rowHeight;
		return row >= 0 && row < items.size() ? items.get(row) : null;
	}

	boolean scrollable()
	{
		return totalEntries > items.size();
	}
}
