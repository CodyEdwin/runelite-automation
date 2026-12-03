package net.runelite.fpsmode;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;

/**
 * The Black Ops style start/pause menu. It is drawn by the plugin overlay and is only about
 * presentation plus settings: it never touches the game or the camera directly.
 */
final class GameMenu
{
	static final int ACT_NONE = 0, ACT_START = 1, ACT_NEW = 2, ACT_QUIT = 3, ACT_CLOSE = 4, ACT_LOBBY = 5;

	private static final int A_MODE = 100, A_BOSS = 110, A_POINTS = 111, A_MAX = 112, A_BLOOD = 113, A_HOLES = 114;
	private static final String[] MODES = {"CASUAL", "NORMAL", "HARDCORE", "SANDBOX"};
	private static final String[] MODE_DESC = {
		"150 HP. Zombies hit softer and die faster.",
		"Classic survival. Balanced health and damage.",
		"100 HP. Tougher and faster zombies.",
		"All guns unlocked, unlimited ammo, 200 HP.",
	};
	private static final Color RED = new Color(180, 20, 25);
	private static final Color GOLD = new Color(255, 210, 90);
	private static final Color GREEN = new Color(90, 200, 100);
	private static final Color GREY = new Color(150, 150, 160);

	private static final class Button
	{
		int x, y, w, h, action;
		String label;
		Color accent;
	}

	private final Client client;
	private final ShooterGame game;
	private final List<Button> buttons = new ArrayList<>();
	final ShooterGame.Settings settings = new ShooterGame.Settings();

	volatile int mouseX = -1, mouseY = -1;
	private String autoProfile = "AUTO: DESKTOP";
	private boolean canResume, dead, hasGame;
	private double anim;

	GameMenu(Client client, ShooterGame game)
	{
		this.client = client;
		this.game = game;
	}

	void setAutoProfile(String profile)
	{
		autoProfile = profile;
	}

	void state(boolean canResume, boolean dead, boolean hasGame)
	{
		this.canResume = canResume;
		this.dead = dead;
		this.hasGame = hasGame;
	}

	void tick(double dt)
	{
		anim += dt;
	}

	void render(Graphics2D g, int ox, int oy, int vw, int vh)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		float u = Math.max(0.62f, Math.min(1.25f, vh / 720f));
		g.setColor(new Color(5, 2, 9, 240));
		g.fillRect(ox, oy, vw, vh);

		// Bloody smoke stains behind the panel.
		g.setColor(new Color(90, 0, 0, 45));
		g.fillOval(ox + (int) (vw * 0.04), oy + (int) (vh * 0.1), (int) (vw * 0.35), (int) (vh * 0.5));
		g.setColor(new Color(70, 0, 0, 35));
		g.fillOval(ox + (int) (vw * 0.66), oy + (int) (vh * 0.35), (int) (vw * 0.36), (int) (vh * 0.6));
		g.setColor(new Color(220, 30, 30, 160));
		g.fillRect(ox, oy, vw, (int) (3 * u));
		g.fillRect(ox, oy + vh - (int) (3 * u), vw, (int) (3 * u));

		int pad = (int) (18 * u);
		int pw = Math.min(vw - 2 * pad, (int) (860 * u));
		int ph = Math.min(vh - 2 * pad, (int) (580 * u));
		int px = ox + (vw - pw) / 2, py = oy + (vh - ph) / 2;

		g.setColor(new Color(10, 6, 14, 235));
		g.fillRect(px, py, pw, ph);
		g.setColor(new Color(120, 20, 24, 220));
		g.setStroke(new BasicStroke(2));
		g.drawRect(px, py, pw, ph);
		g.setColor(new Color(60, 8, 10, 200));
		g.drawRect(px + 4, py + 4, pw - 8, ph - 8);
		g.setStroke(new BasicStroke(1));

		Font base = g.getFont();
		g.setFont(base.deriveFont(Font.BOLD, 40f * u));
		center(g, "BLACK OPS", px + pw / 2 + (int) (2 * u), py + (int) (52 * u),
			new Color(120, 0, 0), new Color(0, 0, 0, 0));
		center(g, "BLACK OPS", px + pw / 2, py + (int) (50 * u), Color.WHITE, null);
		g.setFont(base.deriveFont(Font.BOLD, 15f * u));
		center(g, "ZOMBIE SURVIVAL", px + pw / 2, py + (int) (72 * u), new Color(235, 60, 60), null);

		if (dead)
		{
			g.setFont(base.deriveFont(Font.BOLD, 22f * u));
			center(g, "YOU DIED", px + pw / 2, py + (int) (98 * u), new Color(255, 40, 40),
				new Color(80, 0, 0, 120));
		}
		else if (hasGame)
		{
			g.setFont(base.deriveFont(Font.BOLD, 13f * u));
			String stats = "ROUND " + game.round + "     POINTS " + game.points + "     KILLS " + game.kills
				+ "     BEST ROUND " + Math.max(game.bestRound, game.round);
			center(g, stats, px + pw / 2, py + (int) (98 * u), GOLD, null);
		}

		int contentTop = py + (int) (112 * u);
		int colGap = (int) (30 * u);
		int colW = (pw - 2 * (int) (30 * u) - colGap) / 2;
		int lx = px + (int) (30 * u);
		int rx = lx + colW + colGap;
		int rowH = Math.max((int) (28 * u), Math.min((int) (38 * u), (ph - (contentTop - py) - (int) (130 * u)) / 5));
		int rowGap = (int) (7 * u);

		layout(ox, oy, vw, vh);

		g.setFont(base.deriveFont(Font.BOLD, 12f * u));
		text(g, "GAME MODE", lx, contentTop - (int) (8 * u), new Color(220, 220, 220));
		for (int i = 0; i < 4; i++)
		{
			int by = contentTop + i * (rowH + rowGap);
			Button b = find(A_MODE + i);
			boolean hover = b != null && inside(b, mouseX, mouseY);
			boolean selected = settings.mode == i;
			Color accent = selected ? GOLD : new Color(80, 80, 90);
			panel(g, lx, by, colW, rowH, accent, hover, selected);
			g.setFont(base.deriveFont(Font.BOLD, 14f * u));
			text(g, MODES[i], lx + (int) (12 * u), by + rowH / 2 + (int) (5 * u),
				selected ? GOLD : Color.WHITE);
			if (selected)
			{
				g.setColor(new Color(180, 30, 30, 180));
				g.fillRect(lx, by, (int) (4 * u), rowH);
			}
		}
		g.setFont(base.deriveFont(Font.PLAIN, 11f * u));
		text(g, MODE_DESC[settings.mode], lx, contentTop + 4 * (rowH + rowGap) + (int) (12 * u),
			new Color(185, 185, 195));

		g.setFont(base.deriveFont(Font.BOLD, 12f * u));
		text(g, "SETTINGS", rx, contentTop - (int) (8 * u), new Color(220, 220, 220));
		String[] labels = {
			"Boss every: " + settings.bossEvery + " rounds",
			"Start points: " + settings.startPoints,
			"Max zombies: " + settings.maxZombies,
			"Gore: " + (settings.blood ? "ON" : "OFF"),
			"Bullet holes: " + (settings.holes ? "ON" : "OFF"),
		};
		int[] actions = {A_BOSS, A_POINTS, A_MAX, A_BLOOD, A_HOLES};
		for (int i = 0; i < labels.length; i++)
		{
			int by = contentTop + i * (rowH + rowGap);
			Button b = find(actions[i]);
			boolean hover = b != null && inside(b, mouseX, mouseY);
			panel(g, rx, by, colW, rowH, new Color(80, 80, 90), hover, false);
			g.setFont(base.deriveFont(Font.PLAIN, 13f * u));
			text(g, labels[i], rx + (int) (12 * u), by + rowH / 2 + (int) (5 * u), new Color(235, 235, 235));
			g.setFont(base.deriveFont(Font.BOLD, 12f * u));
			right(g, ">", rx + colW - (int) (12 * u), by + rowH / 2 + (int) (5 * u), new Color(160, 160, 170));
		}

		g.setFont(base.deriveFont(Font.PLAIN, 10f * u));
		text(g, autoProfile, rx, contentTop + 5 * (rowH + rowGap) + (int) (12 * u),
			new Color(150, 190, 150));

		// Bottom controls.
		Button start = find(ACT_START);
		Button newGame = find(ACT_NEW);
		Button lobby = find(ACT_LOBBY);
		Button quit = find(ACT_QUIT);
		drawAction(g, start, base, u, GREEN, mouseX, mouseY);
		drawAction(g, newGame, base, u, new Color(210, 120, 60), mouseX, mouseY);
		drawAction(g, lobby, base, u, new Color(90, 170, 230), mouseX, mouseY);
		drawAction(g, quit, base, u, GREY, mouseX, mouseY);

		g.setFont(base.deriveFont(Font.PLAIN, 10f * u));
		center(g, "PARTY CO-OP: join a RuneLite party, then start together (lowest member hosts).",
			px + pw / 2, py + ph - (int) (128 * u), new Color(150, 200, 160), null);
		String help = "WASD move   SHIFT run   SPACE jump   CLICK fire   R reload   E buy   "
			+ "1-7 or WHEEL switch gun   BACKTICK pause/resume";
		center(g, help, px + pw / 2, py + ph - (int) (112 * u), new Color(185, 185, 195), null);
		center(g, "Pause saves the game in memory; resume it later even after walking away.",
			px + pw / 2, py + ph - (int) (10 * u), new Color(130, 130, 140), null);

		g.setFont(base);
	}

	private void layout(int ox, int oy, int vw, int vh)
	{
		buttons.clear();
		float u = Math.max(0.62f, Math.min(1.25f, vh / 720f));
		int pad = (int) (18 * u);
		int pw = Math.min(vw - 2 * pad, (int) (860 * u));
		int ph = Math.min(vh - 2 * pad, (int) (580 * u));
		int px = ox + (vw - pw) / 2, py = oy + (vh - ph) / 2;
		int contentTop = py + (int) (112 * u);
		int colGap = (int) (30 * u);
		int colW = (pw - 2 * (int) (30 * u) - colGap) / 2;
		int lx = px + (int) (30 * u);
		int rx = lx + colW + colGap;
		int rowH = Math.max((int) (28 * u), Math.min((int) (38 * u), (ph - (contentTop - py) - (int) (130 * u)) / 5));
		int rowGap = (int) (7 * u);

		for (int i = 0; i < 4; i++)
		{
			add(lx, contentTop + i * (rowH + rowGap), colW, rowH, A_MODE + i, MODES[i], GOLD);
		}
		int[] actions = {A_BOSS, A_POINTS, A_MAX, A_BLOOD, A_HOLES};
		for (int i = 0; i < actions.length; i++)
		{
			add(rx, contentTop + i * (rowH + rowGap), colW, rowH, actions[i], "", GREY);
		}

		int fullW = colW * 2 + colGap;
		int startY = py + ph - (int) (100 * u);
		int smallY = py + ph - (int) (56 * u);
		int gap = (int) (10 * u);
		int bw = (fullW - 2 * gap) / 3;
		add(lx, startY, fullW, (int) (36 * u), ACT_START,
			canResume ? "RESUME GAME" : "START GAME", GREEN);
		add(lx, smallY, bw, (int) (30 * u), ACT_NEW, "NEW GAME", new Color(210, 120, 60));
		add(lx + bw + gap, smallY, bw, (int) (30 * u), ACT_LOBBY, "PARTY LOBBY", new Color(90, 170, 230));
		add(lx + 2 * (bw + gap), smallY, bw, (int) (30 * u), ACT_QUIT,
			hasGame ? "END GAME" : "CLOSE", GREY);
	}

	private void add(int x, int y, int w, int h, int action, String label, Color accent)
	{
		Button b = new Button();
		b.x = x;
		b.y = y;
		b.w = w;
		b.h = h;
		b.action = action;
		b.label = label;
		b.accent = accent;
		buttons.add(b);
	}

	private Button find(int action)
	{
		for (Button b : buttons)
		{
			if (b.action == action)
			{
				return b;
			}
		}
		return null;
	}

	private boolean inside(Button b, int mx, int my)
	{
		return mx >= b.x && mx <= b.x + b.w && my >= b.y && my <= b.y + b.h;
	}

	private void drawAction(Graphics2D g, Button b, Font base, float u, Color accent, int mx, int my)
	{
		if (b == null)
		{
			return;
		}
		boolean hover = inside(b, mx, my);
		panel(g, b.x, b.y, b.w, b.h, accent, hover, true);
		g.setFont(base.deriveFont(Font.BOLD, 13f * u));
		center(g, b.label, b.x + b.w / 2, b.y + b.h / 2 + (int) (5 * u), hover ? accent : Color.WHITE, null);
	}

	private void panel(Graphics2D g, int x, int y, int w, int h, Color accent, boolean hover, boolean bright)
	{
		int a = hover ? 245 : 215;
		g.setColor(new Color(16, 11, 20, a));
		g.fillRect(x, y, w, h);
		g.setColor(hover ? new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 230)
			: new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), bright ? 130 : 70));
		g.drawRect(x, y, w, h);
		if (hover)
		{
			g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 26));
			g.fillRect(x + 1, y + 1, w - 1, h - 1);
		}
	}

	int click(int mx, int my, int ox, int oy, int vw, int vh)
	{
		layout(ox, oy, vw, vh);
		for (Button b : buttons)
		{
			if (!inside(b, mx, my))
			{
				continue;
			}
			if (b.action >= A_MODE && b.action <= A_MODE + 3)
			{
				settings.mode = b.action - A_MODE;
				return ACT_NONE;
			}
			switch (b.action)
			{
				case A_BOSS:
					settings.bossEvery = settings.bossEvery == 5 ? 6 : settings.bossEvery == 6 ? 7 : 5;
					return ACT_NONE;
				case A_POINTS:
					settings.startPoints = settings.startPoints == 0 ? 500
						: settings.startPoints == 500 ? 1000 : settings.startPoints == 1000 ? 2500 : 0;
					return ACT_NONE;
				case A_MAX:
					settings.maxZombies = settings.maxZombies == 12 ? 18 : settings.maxZombies == 18 ? 24 : 12;
					return ACT_NONE;
				case A_BLOOD:
					settings.blood = !settings.blood;
					return ACT_NONE;
				case A_HOLES:
					settings.holes = !settings.holes;
					return ACT_NONE;
				default:
					return b.action;
			}
		}
		return ACT_NONE;
	}

	// ---- text helpers ----

	private static void text(Graphics2D g, String s, int x, int y, Color c)
	{
		g.setColor(new Color(0, 0, 0, 200));
		g.drawString(s, x + 1, y + 1);
		g.setColor(c);
		g.drawString(s, x, y);
	}

	private static void right(Graphics2D g, String s, int x, int y, Color c)
	{
		text(g, s, x - g.getFontMetrics().stringWidth(s), y, c);
	}

	private static void center(Graphics2D g, String s, int x, int y, Color c, Color glow)
	{
		int w = g.getFontMetrics().stringWidth(s);
		if (glow != null)
		{
			g.setColor(glow);
			g.fillRoundRect(x - w / 2 - 8, y - g.getFontMetrics().getAscent(), w + 16,
				g.getFontMetrics().getHeight(), 6, 6);
		}
		g.setColor(new Color(0, 0, 0, 210));
		g.drawString(s, x - w / 2 + 2, y + 2);
		g.setColor(c);
		g.drawString(s, x - w / 2, y);
	}

	private static void deco(Graphics2D g, int x, int y, int r, Color c)
	{
		Polygon p = new Polygon();
		for (int i = 0; i < 8; i++)
		{
			double a = i * Math.PI / 4;
			p.addPoint(x + (int) (Math.cos(a) * r), y + (int) (Math.sin(a) * r));
		}
		g.setColor(c);
		g.fillPolygon(p);
	}
}
