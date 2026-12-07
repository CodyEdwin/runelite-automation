package net.runelite.mobilemenus;

import com.google.inject.Provides;
import java.awt.Canvas;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import javax.inject.Inject;
import net.runelite.api.Client;
import java.util.Objects;
import net.runelite.api.MenuEntry;
import net.runelite.api.MenuAction;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.input.MouseWheelListener;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Replaces the native right-click menu with a larger, touch-friendly menu.
 *
 * <p>The game still owns the menu entries. This plugin draws a scaled copy over
 * the native menu and, when a row is clicked, maps the click back to the exact
 * native menu row. That preserves every plugin's menu entries and click logic
 * while only changing what the player sees and touches.</p>
 */
@PluginDescriptor(
	name = "Mobile Menus",
	description = "Enlarges the right-click context menu into a touch-friendly mobile-style menu",
	tags = {"menu", "context", "right-click", "mobile", "touch", "scale", "ui"}
)
public class MobileMenusPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private MobileMenusConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ClientThread clientThread;

	private MobileMenusOverlay overlay;
	private Input input;
	private Wheel wheel;
	private volatile MenuLayout layout;
	private volatile long layoutAt;
	private volatile boolean synthetic;
	private volatile boolean swallowClick;
	private int dragY = Integer.MIN_VALUE;
	private int scrollAccum;
	private volatile boolean suppressUntilClosed;

	@Provides
	MobileMenusConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(MobileMenusConfig.class);
	}

	@Override
	protected void startUp()
	{
		// The old default (175%) was too large on phones; move that value down once.
		Integer storedScale = configManager.getConfiguration(MobileMenusConfig.GROUP, "scale", Integer.class);
		if (storedScale != null && storedScale == 175)
		{
			configManager.setConfiguration(MobileMenusConfig.GROUP, "scale", "120");
		}
		overlay = new MobileMenusOverlay(client, this, config);
		overlayManager.add(overlay);
		input = new Input();
		wheel = new Wheel();
		// Append rather than insert at 0 so Stretched Mode has already translated the
		// event into real game coordinates before this listener sees it.
		mouseManager.registerMouseListener(input);
		mouseManager.registerMouseWheelListener(wheel);
	}

	@Override
	protected void shutDown()
	{
		if (overlay != null)
		{
			overlayManager.remove(overlay);
			overlay = null;
		}
		if (input != null)
		{
			mouseManager.unregisterMouseListener(input);
			input = null;
		}
		if (wheel != null)
		{
			mouseManager.unregisterMouseWheelListener(wheel);
			wheel = null;
		}
		layout = null;
	}

	void setLayout(MenuLayout layout)
	{
		this.layout = layout;
		if (layout != null)
		{
			this.layoutAt = System.currentTimeMillis();
			this.dragY = Integer.MIN_VALUE;
			this.scrollAccum = 0;
		}
	}

	MenuLayout getLayout()
	{
		return layout;
	}

	/** The native menu closes when the finger leaves its small area; keep drawing our copy for a while. */
	boolean isLayoutFresh()
	{
		return layout != null && System.currentTimeMillis() - layoutAt < 120_000L;
	}

	void clearLayout()
	{
		layout = null;
	}

	/** Close both the replacement menu and the native menu when the pointer leaves. */
	void autoClose()
	{
		if (client.isMenuOpen())
		{
			clientThread.invokeLater(() ->
				client.menuAction(-1, -1, MenuAction.CANCEL, -1, -1, "", ""));
		}
		dismissLayout();
	}

	/** Drops the menu and ignores the native menu until it has fully closed (after a selection). */
	void dismissLayout()
	{
		layout = null;
		suppressUntilClosed = true;
	}

	boolean isSuppressing()
	{
		return suppressUntilClosed;
	}

	void clearSuppress()
	{
		suppressUntilClosed = false;
	}

	/**
	 * Execute a row. Prefer a synthetic click on the native row so the client also
	 * closes its menu and fires the normal MenuOptionClicked / onClick pipeline.
	 */
	private void select(MenuLayout.Item item)
	{
		MenuEntry entry = item.entry;
		// "Cancel" is a menu-closing entry. Do not synthesize a click at its row: at the
		// edge of the menu that lands in the world and clicks whatever is underneath.
		if (item.type == net.runelite.api.MenuAction.CANCEL || item.option.equalsIgnoreCase("cancel"))
		{
			// Same call GameInput uses to dismiss a menu without touching the world.
			clientThread.invokeLater(() ->
				client.menuAction(-1, -1, net.runelite.api.MenuAction.CANCEL, -1, -1, "", ""));
			return;
		}
		if (config.closeOnSelect() && client.isMenuOpen() && nativeClick(item))
		{
			return;
		}
		System.out.println("[MobileMenus] select '" + item.option + "' '" + item.target + "' type="
			+ item.type + " p0=" + item.param0 + " p1=" + item.param1 + " id=" + item.identifier
			+ " item=" + item.itemId + " menuOpen=" + client.isMenuOpen()
			+ " clientThread=" + client.isClientThread());
		clientThread.invokeLater(() -> client.menuAction(item.param0, item.param1, item.type,
			item.identifier, item.itemId, item.option, item.target));
	}

	private boolean nativeClick(MenuLayout.Item item)
	{
		MenuEntry wanted = item.entry;
		MenuEntry[] entries = client.getMenu().getMenuEntries();
		int index = -1;
		// Menu entries can be rebuilt while the menu is open, so use the index captured
		// by the layout first, then identity, then the stable entry fields.
		if (item.nativeIndex >= 0 && item.nativeIndex < entries.length
			&& sameEntry(entries[item.nativeIndex], wanted))
		{
			index = item.nativeIndex;
		}
		if (index < 0)
		{
			for (int i = 0; i < entries.length; i++)
			{
				if (entries[i] == wanted)
				{
					index = i;
					break;
				}
			}
		}
		if (index < 0)
		{
			for (int i = 0; i < entries.length; i++)
			{
				if (sameEntry(entries[i], wanted))
				{
					index = i;
					break;
				}
			}
		}
		if (index < 0)
		{
			return false;
		}
		int nativeRows = Math.max(0,
			(client.getMenuHeight() - MenuLayout.NATIVE_HEADER_HEIGHT) / MenuLayout.NATIVE_ROW_HEIGHT);
		int row = (entries.length - 1 - client.getMenuScroll()) - index;
		if (row < 0 || row >= nativeRows)
		{
			return false;
		}
		Canvas canvas = client.getCanvas();
		if (canvas == null)
		{
			return false;
		}
		int x = client.getMenuX() + Math.max(1, client.getMenuWidth() / 2);
		int y = client.getMenuY() + MenuLayout.NATIVE_HEADER_HEIGHT
			+ row * MenuLayout.NATIVE_ROW_HEIGHT + MenuLayout.NATIVE_ROW_HEIGHT / 2;
		java.awt.Dimension real = client.getRealDimensions();
		java.awt.Dimension stretched = client.getStretchedDimensions();
		if (client.isStretchedEnabled() && real != null && stretched != null
			&& real.width > 0 && real.height > 0)
		{
			x = (int) Math.round(x * (stretched.width / (double) real.width));
			y = (int) Math.round(y * (stretched.height / (double) real.height));
		}
		synthetic = true;
		try
		{
			long when = System.currentTimeMillis();
			canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, when,
				InputEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1));
			canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, when + 1,
				0, x, y, 1, false, MouseEvent.BUTTON1));
		}
		finally
		{
			synthetic = false;
		}
		return true;
	}

	private static boolean sameEntry(MenuEntry a, MenuEntry b)
	{
		return a != null && b != null
			&& Objects.equals(a.getOption(), b.getOption())
			&& Objects.equals(a.getTarget(), b.getTarget())
			&& Objects.equals(a.getType(), b.getType())
			&& a.getIdentifier() == b.getIdentifier()
			&& a.getParam0() == b.getParam0()
			&& a.getParam1() == b.getParam1()
			&& a.getItemId() == b.getItemId();
	}

	/** Layouts use real game coordinates; input may arrive stretched or already translated. */
	private boolean inside(MenuLayout layout, int x, int y)
	{
		if (layout.bounds.contains(x, y))
		{
			return true;
		}
		java.awt.Dimension real = client.getRealDimensions();
		java.awt.Dimension stretched = client.getStretchedDimensions();
		if (client.isStretchedEnabled() && real != null && stretched != null
			&& real.width > 0 && real.height > 0 && stretched.width > 0 && stretched.height > 0)
		{
			int rx = (int) (x * (real.width / (double) stretched.width));
			int ry = (int) (y * (real.height / (double) stretched.height));
			return layout.bounds.contains(rx, ry);
		}
		return false;
	}

	private MenuLayout.Item itemAt(MenuLayout layout, int x, int y)
	{
		MenuLayout.Item item = layout.itemAt(x, y);
		if (item != null)
		{
			return item;
		}
		java.awt.Dimension real = client.getRealDimensions();
		java.awt.Dimension stretched = client.getStretchedDimensions();
		if (client.isStretchedEnabled() && real != null && stretched != null
			&& real.width > 0 && real.height > 0 && stretched.width > 0 && stretched.height > 0)
		{
			int rx = (int) (x * (real.width / (double) stretched.width));
			int ry = (int) (y * (real.height / (double) stretched.height));
			return layout.itemAt(rx, ry);
		}
		return null;
	}

	private final class Input extends MouseAdapter
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			if (synthetic)
			{
				return e;
			}
			// A click from the previous selection can leave the release/click sequence
			// pending. A fresh unrelated press clears it.
			swallowClick = false;
			dragY = Integer.MIN_VALUE;
			scrollAccum = 0;
			MenuLayout l = layout;
			if (l == null || !isLayoutFresh())
			{
				return e;
			}
			boolean inside = inside(l, e.getX(), e.getY());
			MenuLayout.Item item = inside ? itemAt(l, e.getX(), e.getY()) : null;
			if (!inside)
			{
				dismissLayout();
				return e;
			}
			if (e.getButton() == MouseEvent.BUTTON1)
			{
				if (item != null)
				{
					System.out.println("[MobileMenus] click " + e.getX() + "," + e.getY() + " -> '"
						+ item.option + "' + '" + item.target + "' menuOpen=" + client.isMenuOpen());
					swallowClick = true;
					e.consume();
					select(item);
					dismissLayout();
				}
				else
				{
					// Header area: swallow so the tiny native menu does not open/close unexpectedly.
					e.consume();
				}
			}
			else if (e.getButton() == MouseEvent.BUTTON3)
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			if (synthetic)
			{
				return e;
			}
			if (swallowClick)
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseDragged(MouseEvent e)
		{
			if (closeIfOutside(e))
			{
				return e;
			}
			return dragScroll(e);
		}

		@Override
		public MouseEvent mouseMoved(MouseEvent e)
		{
			if (closeIfOutside(e))
			{
				return e;
			}
			return dragScroll(e);
		}

		/** With a real mouse (and when the finger leaves the menu) the menu should close. */
		private boolean closeIfOutside(MouseEvent e)
		{
			if (synthetic)
			{
				return false;
			}
			MenuLayout l = layout;
			if (l != null && isLayoutFresh() && !inside(l, e.getX(), e.getY()))
			{
				autoClose();
				return true;
			}
			return false;
		}

		/** Finger movement over a too-long menu scrolls the list instead of hovering. */
		private MouseEvent dragScroll(MouseEvent e)
		{
			MenuLayout l = layout;
			if (synthetic || l == null || !isLayoutFresh() || !l.scrollable()
				|| !inside(l, e.getX(), e.getY()))
			{
				dragY = Integer.MIN_VALUE;
				return e;
			}
			if (dragY == Integer.MIN_VALUE)
			{
				dragY = e.getY();
				scrollAccum = 0;
				return e;
			}
			int step = Math.max(10, l.rowHeight);
			scrollAccum += e.getY() - dragY;
			dragY = e.getY();
			int rows = scrollAccum / step;
			if (rows != 0)
			{
				scrollAccum -= rows * step;
				// Finger up = reveal lower options.
				l.scrollBy(-rows);
			}
			return e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			if (synthetic)
			{
				return e;
			}
			if (swallowClick)
			{
				swallowClick = false;
				e.consume();
			}
			return e;
		}
	}

	private final class Wheel implements MouseWheelListener
	{
		@Override
		public MouseWheelEvent mouseWheelMoved(MouseWheelEvent e)
		{
			if (synthetic || !client.isMenuOpen())
			{
				return e;
			}
			MenuLayout l = layout;
			if (l == null || !inside(l, e.getX(), e.getY()))
			{
				return e;
			}
			l.scrollBy(e.getWheelRotation() > 0 ? 1 : -1);
			e.consume();
			return e;
		}
	}
}
