package net.runelite.fpsmode;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.client.party.PartyMember;
import net.runelite.client.party.PartyService;

/**
 * FPS Mode party lobby. It shows whether the local client is connected to a
 * RuneLite party, the party code, host and ready states, and coordinates the
 * host's START CO-OP with the other clients.
 */
final class LobbyScreen
{
	interface Actions
	{
		void joinLobby();

		void leaveParty();

		void ready(boolean ready);

		void start();

		void close();
	}

	private static final class Btn
	{
		int x, y, w, h;
		String label;
		String action;
		Color bright;
	}

	private final Client client;
	private final PartyService party;
	private final FpsMultiplayer multiplayer;
	private final Actions actions;
	private final List<Btn> buttons = new ArrayList<>();

	volatile int mouseX = -1, mouseY = -1;

	LobbyScreen(Client client, PartyService party, FpsMultiplayer multiplayer, Actions actions)
	{
		this.client = client;
		this.party = party;
		this.multiplayer = multiplayer;
		this.actions = actions;
	}

	void render(Graphics2D g, int ox, int oy, int vw, int vh)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		float u = Math.max(0.62f, Math.min(1.25f, vh / 720f));
		g.setColor(new Color(5, 2, 9, 245));
		g.fillRect(ox, oy, vw, vh);

		int pad = (int) (18 * u);
		int pw = Math.min(vw - 2 * pad, (int) (860 * u));
		int ph = Math.min(vh - 2 * pad, (int) (590 * u));
		int px = ox + (vw - pw) / 2, py = oy + (vh - ph) / 2;

		g.setColor(new Color(10, 6, 14, 240));
		g.fillRect(px, py, pw, ph);
		g.setColor(new Color(120, 20, 24, 220));
		g.setStroke(new BasicStroke(2));
		g.drawRect(px, py, pw, ph);
		g.setColor(new Color(60, 8, 10, 200));
		g.drawRect(px + 4, py + 4, pw - 8, ph - 8);
		g.setStroke(new BasicStroke(1));

		Font base = g.getFont();
		g.setFont(base.deriveFont(Font.BOLD, 34f * u));
		center(g, "PARTY LOBBY", px + pw / 2, py + (int) (46 * u), Color.WHITE);
		g.setFont(base.deriveFont(Font.PLAIN, 12f * u));
		center(g, "FPS MODE CO-OP", px + pw / 2, py + (int) (66 * u), new Color(235, 60, 60));

		boolean connected = party.isInParty();
		buttons.clear();
		int left = px + (int) (28 * u);
		int right = px + pw - (int) (28 * u);
		int top = py + (int) (88 * u);

		g.setFont(base.deriveFont(Font.BOLD, 15f * u));
		g.setColor(connected ? new Color(100, 230, 120) : new Color(255, 90, 90));
		g.drawString(connected ? "CONNECTED TO RUNELITE PARTY" : "NOT CONNECTED TO A PARTY", left, top);
		g.setFont(base.deriveFont(Font.PLAIN, 12f * u));
		g.setColor(new Color(190, 190, 200));

		if (!connected)
		{
			g.drawString("Click JOIN LOBBY to join this world's FPS co-op party. No passphrase is needed.",
				left, top + (int) (24 * u));
			g.drawString("Anyone using FPS Mode on this world can join the same lobby.", left, top + (int) (42 * u));

			add(left, py + ph - (int) (104 * u), (right - left) / 2 - (int) (6 * u), (int) (36 * u),
				"JOIN LOBBY", "join", new Color(80, 200, 110));
			add(left + (right - left) / 2 + (int) (6 * u), py + ph - (int) (104 * u),
				(right - left) / 2 - (int) (6 * u), (int) (36 * u),
				"CLOSE", "close", new Color(150, 150, 160));
		}
		else
		{
			PartyMember local = party.getLocalMember();
			String name = local == null ? "Player" : local.getDisplayName();
			long hostId = multiplayer.lobbyHostId();
			PartyMember host = hostId < 0 ? null : party.getMemberById(hostId);
			String hostName = host == null ? "?" : host.getDisplayName();
			int members = party.getMembers().size();
			String lobbyName = multiplayer.isAutoParty()
				? "WORLD " + client.getWorld()
				: "PRIVATE PARTY";

			drawInfo(g, "LOBBY", lobbyName, left, top + (int) (30 * u), u, new Color(255, 215, 110));
			drawInfo(g, "HOST", hostName, left, top + (int) (58 * u), u, new Color(255, 215, 110));
			drawInfo(g, "YOU", name, left, top + (int) (86 * u), u, new Color(225, 225, 235));
			drawInfo(g, "MEMBERS", String.valueOf(members), left, top + (int) (114 * u), u, new Color(190, 190, 200));

			int rowY = top + (int) (148 * u);
			g.setFont(base.deriveFont(Font.BOLD, 12f * u));
			g.setColor(new Color(210, 210, 220));
			g.drawString("PARTY MEMBERS", left, rowY);
			rowY += (int) (10 * u);

			int shown = 0;
			for (PartyMember member : party.getMembers())
			{
				if (shown >= 7)
				{
					break;
				}
				int ry = rowY + shown * (int) (27 * u);
				boolean isHost = member.getMemberId() == hostId;
				boolean isLocal = local != null && member.getMemberId() == local.getMemberId();
				boolean ready = isHost || multiplayer.isLobbyReady(member.getMemberId());
				g.setColor(new Color(20, 16, 24, 230));
				g.fillRect(left, ry, right - left, (int) (24 * u));
				g.setColor(isHost ? new Color(140, 110, 30) : new Color(70, 70, 80));
				g.drawRect(left, ry, right - left, (int) (24 * u));
				int textX = left + (int) (10 * u);
				BufferedImage avatar = member.getAvatar();
				if (avatar != null)
				{
					int avatarSize = (int) (20 * u);
					g.drawImage(avatar, left + (int) (3 * u), ry + (int) (2 * u),
						avatarSize, avatarSize, null);
					textX = left + (int) (28 * u);
				}
				else
				{
					// Fallback character portrait so every online member still has a visible icon.
					g.setColor(isHost ? new Color(200, 160, 60) : new Color(90, 110, 140));
					int head = (int) (7 * u);
					int hx = left + (int) (13 * u), hy = ry + (int) (12 * u);
					g.fillOval(hx - head, hy - head, head * 2, head * 2);
				}
				g.setFont(base.deriveFont(Font.PLAIN, 13f * u));
				g.setColor(isHost ? new Color(255, 220, 120) : new Color(235, 235, 240));
				String label = member.getDisplayName() + (isLocal ? " (you)" : "");
				g.drawString(label, textX, ry + (int) (16 * u));
				g.setFont(base.deriveFont(Font.BOLD, 11f * u));
				g.setColor(ready ? new Color(100, 230, 120) : new Color(160, 160, 170));
				String state = isHost ? "HOST" : ready ? "READY" : "NOT READY";
				int sw = g.getFontMetrics().stringWidth(state);
				g.drawString(state, right - (int) (10 * u) - sw, ry + (int) (16 * u));
				shown++;
			}

			int bottom = py + ph - (int) (104 * u);
			int bw = (right - left - (int) (20 * u)) / 3;
			if (multiplayer.isLobbyHost())
			{
				add(left, bottom, bw * 2 + (int) (10 * u), (int) (36 * u),
					"START CO-OP", "start", new Color(90, 210, 110));
				add(left + bw * 2 + (int) (20 * u), bottom, bw, (int) (36 * u),
					"LEAVE PARTY", "leave", new Color(200, 110, 60));
			}
			else
			{
				add(left, bottom, bw * 2 + (int) (10 * u), (int) (36 * u),
					multiplayer.isLocalLobbyReady() ? "UNREADY" : "READY", "ready", new Color(90, 180, 230));
				add(left + bw * 2 + (int) (20 * u), bottom, bw, (int) (36 * u),
					"LEAVE PARTY", "leave", new Color(200, 110, 60));
			}
			add(right - bw, bottom + (int) (44 * u), bw, (int) (30 * u),
				"CLOSE", "close", new Color(150, 150, 160));
		}

		for (Btn b : buttons)
		{
			boolean hover = mouseX >= b.x && mouseX <= b.x + b.w && mouseY >= b.y && mouseY <= b.y + b.h;
			g.setColor(new Color(16, 11, 20, hover ? 250 : 220));
			g.fillRect(b.x, b.y, b.w, b.h);
			g.setColor(hover ? b.bright : new Color(b.bright.getRed(), b.bright.getGreen(), b.bright.getBlue(), 150));
			g.drawRect(b.x, b.y, b.w, b.h);
			g.setFont(base.deriveFont(Font.BOLD, 13f * u));
			center(g, b.label, b.x + b.w / 2, b.y + b.h / 2 + (int) (5 * u), hover ? b.bright : Color.WHITE);
		}

		g.setFont(base.deriveFont(Font.PLAIN, 10f * u));
		String hint = !connected
			? "One-click world lobby. The first player becomes host until the game starts."
			: multiplayer.isAutoParty()
				? "World lobby: no passphrase needed. The host starts the game for everyone."
				: "Private party. The host starts the game for everyone.";
		center(g, hint, px + pw / 2, py + ph - (int) (12 * u), new Color(150, 150, 165));
		g.setFont(base);
	}

	private void drawInfo(Graphics2D g, String label, String value, int x, int y, float u, Color color)
	{
		Font base = g.getFont();
		g.setFont(base.deriveFont(Font.BOLD, 11f * u));
		g.setColor(new Color(150, 150, 165));
		g.drawString(label, x, y);
		g.setFont(base.deriveFont(Font.BOLD, 16f * u));
		g.setColor(color);
		g.drawString(value, x + (int) (110 * u), y);
		g.setFont(base);
	}

	private void add(int x, int y, int w, int h, String label, String action, Color bright)
	{
		Btn b = new Btn();
		b.x = x;
		b.y = y;
		b.w = w;
		b.h = h;
		b.label = label;
		b.action = action;
		b.bright = bright;
		buttons.add(b);
	}

	void click(int mx, int my)
	{
		for (Btn b : buttons)
		{
			if (mx >= b.x && mx <= b.x + b.w && my >= b.y && my <= b.y + b.h)
			{
				switch (b.action)
				{
					case "join":
						actions.joinLobby();
						break;
					case "leave":
						actions.leaveParty();
						break;
					case "ready":
						actions.ready(!multiplayer.isLocalLobbyReady());
						break;
					case "start":
						actions.start();
						break;
					case "close":
						actions.close();
						break;
					default:
						break;
				}
				return;
			}
		}
	}

	boolean key(int code)
	{
		if (code == java.awt.event.KeyEvent.VK_ESCAPE || code == java.awt.event.KeyEvent.VK_M
			|| code == java.awt.event.KeyEvent.VK_BACK_QUOTE)
		{
			actions.close();
			return true;
		}
		return false;
	}

	private static void center(Graphics2D g, String text, int x, int baseline, Color color)
	{
		int w = g.getFontMetrics().stringWidth(text);
		g.setColor(new Color(0, 0, 0, 180));
		g.drawString(text, x - w / 2 + 1, baseline + 1);
		g.setColor(color);
		g.drawString(text, x - w / 2, baseline);
	}
}
