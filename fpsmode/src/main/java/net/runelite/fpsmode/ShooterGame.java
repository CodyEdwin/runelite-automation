package net.runelite.fpsmode;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.runelite.api.Actor;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.Hitsplat;
import net.runelite.api.HitsplatID;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.gameval.SoundEffectID;
import net.runelite.client.plugins.gpu.Mat4;

/** The shooter: client-side enemies that hunt you, guns, score and health. Client thread only. */
final class ShooterGame
{
	static final int MAX_HEALTH = 100;
	private static final double WALL = 260, REACH = 150, BODY = 55;

	private static final class Kind
	{
		final String name;
		final int npc, ready, walk, attack, death, hp, damage;
		final double speed;

		Kind(String name, int npc, int ready, int walk, int attack, int death, int hp, double speed, int damage)
		{
			this.name = name;
			this.npc = npc;
			this.ready = ready;
			this.walk = walk;
			this.attack = attack;
			this.death = death;
			this.hp = hp;
			this.speed = speed;
			this.damage = damage;
		}
	}

	private static final Kind[] KINDS = {
		// The animations these NPCs use in the cache (stand/walk from their definitions).
		new Kind("Zombie", NpcID.ZOMBIE_UNARMED, AnimationID.ZOMBIE_UPDATE_READY_NORMAL, AnimationID.ZOMBIE_UPDATE_WALK_NORMAL,
			AnimationID.ZOMBIE_UPDATE_ATTACK_NORMAL, AnimationID.ZOMBIE_UPDATE_DEATH_NORMAL, 100, 230, 9),
		new Kind("Skeleton", NpcID.SKELETON_UNARMED, AnimationID.SKELETON_UPDATE_READY, AnimationID.SKELETON_UPDATE_WALK_SHIELD,
			AnimationID.SKELETON_UPDATE_ATTACK_WEAPON, AnimationID.SKELETON_UPDATE_DEATH, 70, 330, 7),
	};

	static final class Gun
	{
		final String name;
		final int damage, pellets, mag;
		final double delay, spread, reload, kick;
		final boolean auto;
		final Mesh mesh;

		Gun(String name, int damage, int pellets, double delay, double spread, boolean auto, int mag, double reload, double kick, Mesh mesh)
		{
			this.name = name;
			this.damage = damage;
			this.pellets = pellets;
			this.delay = delay;
			this.spread = spread;
			this.auto = auto;
			this.mag = mag;
			this.reload = reload;
			this.kick = kick;
			this.mesh = mesh;
		}
	}

	private static final class Enemy
	{
		Kind kind;
		RuneLiteObject obj;
		double x, y;      // world units
		int hp, height;
		double attackCd = 0.8, animT, dyingT = -1;
		int anim = -1;
	}

	private static final class Splat
	{
		Actor actor;
		Enemy enemy;
		int amount, type, slot;
		double t = 1.2;
	}

	private final List<Splat> splats = new ArrayList<>();

	private final Client client;
	private final Random rnd = new Random();
	private final List<Enemy> enemies = new ArrayList<>();
	private final Map<Integer, Model> models = new HashMap<>();
	final Gun[] guns = buildGuns();

	int health = MAX_HEALTH, score, kills, best;
	int gun;
	private final int[] ammo = new int[guns.length];
	private double spawnCd, fireCd, reloadT, switchT, hurt, hitMark, recoil, flash, bobT, time;
	private boolean headMark, triggerWasDown;

	ShooterGame(Client client)
	{
		this.client = client;
	}

	void start()
	{
		stop();
		health = MAX_HEALTH;
		score = kills = 0;
		for (int i = 0; i < guns.length; i++)
		{
			ammo[i] = guns[i].mag;
		}
		spawnCd = 1.5;
		fireCd = reloadT = switchT = hurt = hitMark = recoil = flash = 0;
		triggerWasDown = false;
	}

	void stop()
	{
		for (Enemy e : enemies)
		{
			e.obj.setActive(false);
		}
		enemies.clear();
		splats.clear();
		best = Math.max(best, score);
	}

	void selectGun(int i)
	{
		if (i >= 0 && i < guns.length && i != gun)
		{
			gun = i;
			reloadT = 0;
			switchT = 0.35;
		}
	}

	void reload()
	{
		if (reloadT <= 0 && ammo[gun] < guns[gun].mag)
		{
			reloadT = guns[gun].reload;
		}
	}

	/** Advances everything one frame. Returns true when the player died. */
	boolean update(double dt, WorldView wv, double ex, double ey, double eyeH, double air, double yaw, double pitch, boolean trigger, boolean moving)
	{
		time += dt;
		hurt = Math.max(0, hurt - dt);
		hitMark = Math.max(0, hitMark - dt);
		flash = Math.max(0, flash - dt);
		recoil = Math.max(0, recoil - dt * 6 * Math.max(recoil, 0.15));
		switchT = Math.max(0, switchT - dt);
		if (moving)
		{
			bobT += dt;
		}

		Gun g = guns[gun];
		if (reloadT > 0 && (reloadT -= dt) <= 0)
		{
			ammo[gun] = g.mag;
		}
		fireCd -= dt;
		boolean pull = trigger && (g.auto || !triggerWasDown);
		triggerWasDown = trigger;
		if (pull && fireCd <= 0 && switchT <= 0 && reloadT <= 0)
		{
			if (ammo[gun] <= 0)
			{
				reload();
			}
			else
			{
				ammo[gun]--;
				fireCd = g.delay;
				recoil = Math.min(1.4, recoil + g.kick);
				flash = 0.06;
				client.playSoundEffect(SoundEffectID.FIRESTRIKE_HIT);
				for (int p = 0; p < g.pellets; p++)
				{
					shoot(wv, ex, ey, eyeH, yaw + rnd.nextGaussian() * g.spread, pitch + rnd.nextGaussian() * g.spread, g.damage);
				}
				if (ammo[gun] == 0)
				{
					reload();
				}
			}
		}

		if ((spawnCd -= dt) <= 0)
		{
			spawnCd = Math.max(1.2, 3.5 - kills * 0.08);
			int alive = 0;
			for (Enemy e : enemies)
			{
				alive += e.dyingT < 0 ? 1 : 0;
			}
			if (alive < Math.min(3 + kills / 4, 12))
			{
				spawn(wv, ex, ey);
			}
		}

		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		int maxX = wv.getSizeX() * 128, maxY = wv.getSizeY() * 128;
		for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); )
		{
			Enemy e = it.next();
			double lx = e.x - baseX, ly = e.y - baseY;
			if (lx < 128 || ly < 128 || lx >= maxX - 128 || ly >= maxY - 128)
			{
				e.obj.setActive(false);
				it.remove();
				continue;
			}
			if (e.dyingT >= 0)
			{
				if ((e.dyingT -= dt) < 0)
				{
					e.obj.setActive(false);
					it.remove();
				}
				continue;
			}
			double dx = ex - e.x, dy = ey - e.y, dist = Math.hypot(dx, dy);
			e.animT -= dt;
			if (dist > REACH)
			{
				if (e.animT <= 0)
				{
					play(e, e.kind.walk, true);
				}
				double step = e.kind.speed * dt / dist;
				double mx = dx * step, my = dy * step;
				if (FpsModePlugin.canMove(wv, lx, ly, lx + mx + Math.signum(mx) * 40, ly))
				{
					e.x += mx;
				}
				if (FpsModePlugin.canMove(wv, e.x - baseX, ly, e.x - baseX, ly + my + Math.signum(my) * 40))
				{
					e.y += my;
				}
			}
			else if (air < 170 && (e.attackCd -= dt) <= 0)
			{
				e.attackCd = 1.6;
				e.animT = play(e, e.kind.attack, true);
				health -= e.kind.damage + rnd.nextInt(5);
				hurt = 0.45;
				client.playSoundEffect(SoundEffectID.SWORD_HIT2);
			}
			else if (e.animT <= 0)
			{
				play(e, e.kind.ready, true);
			}
			e.obj.setLocation(new LocalPoint((int) (e.x - baseX), (int) (e.y - baseY), wv), wv.getPlane());
			e.obj.setOrientation((int) Math.round(Math.atan2(-dx, -dy) * 2048 / (2 * Math.PI)) & 2047);
		}
		for (Iterator<Splat> it = splats.iterator(); it.hasNext(); )
		{
			Splat sp = it.next();
			if ((sp.t -= dt) <= 0 || (sp.enemy != null && !enemies.contains(sp.enemy)))
			{
				it.remove();
			}
		}
		return health <= 0;
	}

	private void shoot(WorldView wv, double ex, double ey, double eyeH, double yaw, double pitch, int damage)
	{
		double cp = Math.cos(pitch);
		double hx = -Math.sin(yaw) * cp, hy = Math.cos(yaw) * cp, hz = Math.sin(pitch);
		double hl2 = hx * hx + hy * hy;
		if (hl2 < 1e-6)
		{
			return;
		}
		Enemy target = null;
		double bestT = Double.MAX_VALUE;
		boolean head = false;
		for (Enemy e : enemies)
		{
			if (e.dyingT >= 0)
			{
				continue;
			}
			double t = ((e.x - ex) * hx + (e.y - ey) * hy) / hl2;
			if (t <= 0 || t >= bestT)
			{
				continue;
			}
			if (Math.hypot(ex + hx * t - e.x, ey + hy * t - e.y) > BODY)
			{
				continue;
			}
			double ground = ground(wv, e.x, e.y);
			double h = eyeH + hz * t, top = ground - e.height;
			if (h < top - 15 || h > ground)
			{
				continue;
			}
			bestT = t;
			target = e;
			head = h < top + e.height * 0.22;
		}
		if (target == null || blocked(wv, ex, ey, eyeH, hx, hy, hz, bestT))
		{
			return;
		}
		int dealt = Math.min(Math.max(0, target.hp), head ? damage * 2 : damage);
		target.hp -= head ? damage * 2 : damage;
		Splat sp = new Splat();
		sp.enemy = target;
		sp.amount = dealt;
		sp.type = HitsplatID.DAMAGE_ME;
		addSplat(sp);
		hitMark = 0.18;
		headMark = head;
		if (target.hp <= 0)
		{
			// Non-looping: the object hides itself when the death animation ends.
			target.dyingT = play(target, target.kind.death, false) + 0.2;
			kills++;
			score += head ? 150 : 100;
			client.playSoundEffect(SoundEffectID.CRUMBLE_HIT);
		}
	}

	/** Terrain or a wall/object between the eye and the hit. */
	private boolean blocked(WorldView wv, double ex, double ey, double eyeH, double hx, double hy, double hz, double t)
	{
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		double px = ex - baseX, py = ey - baseY;
		for (double s = 48; s < t - 64; s += 48)
		{
			double x = ex - baseX + hx * s, y = ey - baseY + hy * s, h = eyeH + hz * s;
			double gr = ground(wv, x + baseX, y + baseY);
			if (h > gr)
			{
				return true;
			}
			if (gr - h < WALL && ((int) x >> 7 != (int) px >> 7 || (int) y >> 7 != (int) py >> 7)
				&& !FpsModePlugin.canMove(wv, px, py, x, y))
			{
				return true;
			}
			px = x;
			py = y;
		}
		return false;
	}

	private double ground(WorldView wv, double x, double y)
	{
		LocalPoint lp = new LocalPoint((int) (x - wv.getBaseX() * 128.0), (int) (y - wv.getBaseY() * 128.0), wv);
		return Perspective.getTileHeight(client, lp, wv.getPlane());
	}

	private void spawn(WorldView wv, double ex, double ey)
	{
		CollisionData[] maps = wv.getCollisionMaps();
		int[][] fl = maps == null || maps[wv.getPlane()] == null ? null : maps[wv.getPlane()].getFlags();
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		for (int tries = 0; tries < 25; tries++)
		{
			double a = rnd.nextDouble() * 2 * Math.PI, d = (7 + rnd.nextDouble() * 8) * 128;
			double x = ex + Math.cos(a) * d, y = ey + Math.sin(a) * d;
			int tx = (int) (x - baseX) >> 7, ty = (int) (y - baseY) >> 7;
			if (tx < 2 || ty < 2 || tx >= wv.getSizeX() - 2 || ty >= wv.getSizeY() - 2)
			{
				continue;
			}
			if (fl != null && (fl[tx][ty] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_FLOOR)) != 0)
			{
				continue;
			}
			Kind k = KINDS[rnd.nextInt(KINDS.length)];
			Model m = model(k.npc);
			if (m == null)
			{
				return;
			}
			Enemy e = new Enemy();
			e.kind = k;
			e.x = baseX + (tx << 7) + 64;
			e.y = baseY + (ty << 7) + 64;
			e.hp = k.hp;
			e.height = modelHeight(m);
			e.obj = client.createRuneLiteObject();
			e.obj.setModel(m);
			e.obj.setLocation(new LocalPoint(tx << 7 | 64, ty << 7 | 64, wv), wv.getPlane());
			play(e, k.walk, true);
			e.obj.setActive(true);
			enemies.add(e);
			return;
		}
	}

	/** Height of the model's top above its base (the model's heights are negative upward). */
	private static int modelHeight(Model m)
	{
		float[] ys = m.getVerticesY();
		int n = Math.min(m.getVerticesCount(), ys == null ? 0 : ys.length);
		float top = 0;
		for (int i = 0; i < n; i++)
		{
			top = Math.min(top, ys[i]);
		}
		return Math.max(80, Math.min(400, (int) -top));
	}

	/** Starts {@code anim} unless it is already playing; returns its length in seconds. */
	@SuppressWarnings("deprecation")
	private double play(Enemy e, int anim, boolean loop)
	{
		Animation a = client.loadAnimation(anim);
		double len = 0.9;
		if (a != null)
		{
			int[] fl = a.getFrameLengths();
			if (fl != null && fl.length > 0)
			{
				int c = 0;
				for (int f : fl)
				{
					c += f;
				}
				len = c * 0.02;
			}
			if (e.anim != anim || !loop)
			{
				e.anim = anim;
				e.obj.setAnimation(a);
				e.obj.setShouldLoop(loop);
			}
		}
		return len;
	}

	/** A game hitsplat on a real NPC or player, redrawn from the FPS eye. */
	void addHitsplat(Actor actor, Hitsplat h)
	{
		if (actor == null || h == null || actor == client.getLocalPlayer())
		{
			return;
		}
		Splat sp = new Splat();
		sp.actor = actor;
		sp.amount = h.getAmount();
		sp.type = h.getHitsplatType();
		addSplat(sp);
	}

	private void addSplat(Splat sp)
	{
		int n = 0;
		for (Splat o : splats)
		{
			if (o.actor == sp.actor && o.enemy == sp.enemy)
			{
				n++;
			}
		}
		sp.slot = n % 4;
		splats.add(sp);
		if (splats.size() > 60)
		{
			splats.remove(0);
		}
	}

	private Model model(int npc)
	{
		return models.computeIfAbsent(npc, id ->
		{
			NPCComposition c = client.getNpcDefinition(id);
			int[] ids = c == null ? null : c.getModels();
			if (ids == null || ids.length == 0)
			{
				return null;
			}
			ModelData[] parts = new ModelData[ids.length];
			for (int i = 0; i < ids.length; i++)
			{
				parts[i] = client.loadModelData(ids[i]);
				if (parts[i] == null)
				{
					return null;
				}
			}
			ModelData md = client.mergeModels(parts).cloneColors();
			short[] from = c.getColorToReplace(), to = c.getColorToReplaceWith();
			if (from != null && to != null)
			{
				for (int i = 0; i < Math.min(from.length, to.length); i++)
				{
					md.recolor(from[i], to[i]);
				}
			}
			return md.light(64, 850, -30, -50, -30);
		});
	}

	// ---- drawing ----

	/**
	 * @param cam the FPS eye as handed to the GPU plugin: x, y, z (GPU axes), pitch, yaw in radians
	 */
	void render(Graphics2D g, float[] cam, boolean heightIsY)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int vw = client.getViewportWidth(), vh = client.getViewportHeight();
		int ox = client.getViewportXOffset(), oy = client.getViewportYOffset();
		WorldView wv = client.getTopLevelWorldView();

		if (cam != null && wv != null)
		{
			float[] m = Mat4.scale(client.getScale(), client.getScale(), 1);
			Mat4.mul(m, Mat4.projection(vw, vh, 50));
			Mat4.mul(m, Mat4.rotateX(cam[3]));
			Mat4.mul(m, Mat4.rotateY(cam[4]));
			Mat4.mul(m, Mat4.translate(-cam[0], -cam[1], -cam[2]));
			double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
			int plane = wv.getPlane();
			// Real NPCs and players: the game's own health bars are hidden in FPS mode, redraw them here.
			for (NPC n : wv.npcs())
			{
				actorBar(g, m, heightIsY, n, plane, ox, oy, vw, vh);
			}
			for (Player pl : wv.players())
			{
				if (pl != client.getLocalPlayer())
				{
					actorBar(g, m, heightIsY, pl, plane, ox, oy, vw, vh);
				}
			}
			for (Enemy e : enemies)
			{
				if (e.dyingT >= 0)
				{
					continue;
				}
				int[] p = toScreen(m, heightIsY, (float) (e.x - baseX), (float) (e.y - baseY),
					(float) (ground(wv, e.x, e.y) - e.height - 30), ox, oy, vw, vh);
				if (p == null)
				{
					continue;
				}
				int bw = 46, bx = p[0] - bw / 2, sy = p[1];
				g.setColor(new Color(20, 0, 30, 200));
				g.fillRect(bx - 2, sy - 2, bw + 4, 9);
				g.setColor(new Color(90, 0, 60));
				g.fillRect(bx, sy, bw, 5);
				g.setColor(new Color(255, 40, 200));
				g.fillRect(bx, sy, bw * Math.max(0, e.hp) / e.kind.hp, 5);
				g.setColor(new Color(255, 230, 120));
				g.drawRect(bx - 2, sy - 2, bw + 3, 8);
			}
			for (Splat sp : splats)
			{
				float lx, ly, h;
				if (sp.enemy != null)
				{
					lx = (float) (sp.enemy.x - baseX);
					ly = (float) (sp.enemy.y - baseY);
					h = (float) (ground(wv, sp.enemy.x, sp.enemy.y) - sp.enemy.height / 2.0);
				}
				else
				{
					LocalPoint lp = sp.actor.getLocalLocation();
					if (lp == null || sp.actor.getWorldView() != wv)
					{
						continue;
					}
					lx = lp.getX();
					ly = lp.getY();
					h = Perspective.getTileHeight(client, lp, plane) - sp.actor.getLogicalHeight() / 2f;
				}
				int[] p = toScreen(m, heightIsY, lx, ly, h, ox, oy, vw, vh);
				if (p != null)
				{
					drawSplat(g, sp, p[0], p[1]);
				}
			}
		}

		int cx = ox + vw / 2, cy = oy + vh / 2;
		drawGun(g, ox, oy, vw, vh);

		int gap = 4 + (int) (recoil * 10);
		g.setStroke(new BasicStroke(2));
		g.setColor(Color.WHITE);
		g.drawLine(cx - gap - 7, cy, cx - gap, cy);
		g.drawLine(cx + gap, cy, cx + gap + 7, cy);
		g.drawLine(cx, cy - gap - 7, cx, cy - gap);
		g.drawLine(cx, cy + gap, cx, cy + gap + 7);
		if (hitMark > 0)
		{
			g.setColor(headMark ? new Color(255, 60, 60) : Color.WHITE);
			g.drawLine(cx - 12, cy - 12, cx - 6, cy - 6);
			g.drawLine(cx + 12, cy - 12, cx + 6, cy - 6);
			g.drawLine(cx - 12, cy + 12, cx - 6, cy + 6);
			g.drawLine(cx + 12, cy + 12, cx + 6, cy + 6);
		}
		g.setStroke(new BasicStroke(1));

		if (hurt > 0)
		{
			int a = (int) (hurt / 0.45 * 120);
			g.setColor(new Color(200, 0, 0, a));
			int t = 26;
			g.fillRect(ox, oy, vw, t);
			g.fillRect(ox, oy + vh - t, vw, t);
			g.fillRect(ox, oy + t, t, vh - 2 * t);
			g.fillRect(ox + vw - t, oy + t, t, vh - 2 * t);
		}

		Font f = g.getFont();
		g.setFont(f.deriveFont(Font.BOLD, 16f));
		int hx = ox + 14, hy = oy + vh - 60;
		g.setColor(new Color(0, 0, 0, 160));
		g.fillRect(hx - 4, hy - 18, 180, 52);
		g.setColor(new Color(60, 0, 0));
		g.fillRect(hx, hy - 12, 170, 12);
		g.setColor(health > 30 ? new Color(60, 220, 80) : new Color(240, 50, 40));
		g.fillRect(hx, hy - 12, 170 * Math.max(0, health) / MAX_HEALTH, 12);
		g.setColor(Color.WHITE);
		g.drawString("HP " + Math.max(0, health), hx + 2, hy + 14);
		Gun gn = guns[gun];
		String ammoText = reloadT > 0 ? "Reloading" : ammo[gun] + " / " + gn.mag;
		g.drawString(gn.name + "  " + ammoText, hx + 60, hy + 14);
		String sc = "Score " + score + "   Kills " + kills + "   Best " + Math.max(best, score);
		int sw = g.getFontMetrics().stringWidth(sc);
		g.setColor(new Color(0, 0, 0, 160));
		g.fillRect(cx - sw / 2 - 6, oy + 34, sw + 12, 22);
		g.setColor(new Color(255, 220, 90));
		g.drawString(sc, cx - sw / 2, oy + 51);
		g.setFont(f);
	}

	private static int[] toScreen(float[] m, boolean heightIsY, float lx, float ly, float h, int ox, int oy, int vw, int vh)
	{
		float vx = lx, vy = heightIsY ? h : ly, vz = heightIsY ? ly : h;
		float cx = m[0] * vx + m[4] * vy + m[8] * vz + m[12];
		float cy = m[1] * vx + m[5] * vy + m[9] * vz + m[13];
		float cw = m[3] * vx + m[7] * vy + m[11] * vz + m[15];
		if (cw <= 1)
		{
			return null;
		}
		int sx = ox + (int) ((cx / cw + 1) * vw / 2), sy = oy + (int) ((1 - cy / cw) * vh / 2);
		if (sx < ox - 50 || sx > ox + vw + 50 || sy < oy - 50 || sy > oy + vh + 50)
		{
			return null;
		}
		return new int[]{sx, sy};
	}

	/** The game's green/red health bar over a real NPC or player, shown while the game shows one. */
	private void actorBar(Graphics2D g, float[] m, boolean heightIsY, Actor a, int plane, int ox, int oy, int vw, int vh)
	{
		int ratio = a.getHealthRatio(), scale = a.getHealthScale();
		LocalPoint lp = a.getLocalLocation();
		if (ratio < 0 || scale <= 0 || lp == null)
		{
			return;
		}
		float h = Perspective.getTileHeight(client, lp, plane) - a.getLogicalHeight() - 15;
		int[] p = toScreen(m, heightIsY, lp.getX(), lp.getY(), h, ox, oy, vw, vh);
		if (p == null)
		{
			return;
		}
		int bw = 30, bx = p[0] - bw / 2, fill = Math.min(bw, bw * ratio / scale);
		if (ratio > 0 && fill == 0)
		{
			fill = 1;
		}
		g.setColor(new Color(0, 255, 0));
		g.fillRect(bx, p[1], fill, 5);
		g.setColor(new Color(255, 0, 0));
		g.fillRect(bx + fill, p[1], bw - fill, 5);
	}

	private static final int[][] SLOT = {{0, 0}, {0, -22}, {-16, -11}, {16, -11}};

	private void drawSplat(Graphics2D g, Splat sp, int x, int y)
	{
		x += SLOT[sp.slot][0];
		y += SLOT[sp.slot][1] - (int) ((1.2 - sp.t) * 8);
		int alpha = (int) (255 * Math.min(1, sp.t / 0.3));
		Color fill;
		if (sp.type == HitsplatID.POISON || sp.type == HitsplatID.VENOM)
		{
			fill = sp.type == HitsplatID.POISON ? new Color(40, 150, 30, alpha) : new Color(20, 90, 40, alpha);
		}
		else if (sp.amount == 0)
		{
			fill = new Color(30, 70, 200, alpha);
		}
		else
		{
			fill = new Color(185, 15, 15, alpha);
		}
		int r = 12;
		Polygon star = new Polygon();
		for (int i = 0; i < 16; i++)
		{
			double ang = i * Math.PI / 8, rr = (i % 2 == 0 ? r : r * 0.82);
			star.addPoint(x + (int) Math.round(Math.cos(ang) * rr), y + (int) Math.round(Math.sin(ang) * rr));
		}
		g.setColor(fill);
		g.fillPolygon(star);
		g.setColor(new Color(0, 0, 0, alpha));
		g.drawPolygon(star);
		Font f = g.getFont();
		g.setFont(f.deriveFont(Font.BOLD, 12f));
		String t = String.valueOf(sp.amount);
		int tw = g.getFontMetrics().stringWidth(t);
		g.setColor(new Color(0, 0, 0, alpha));
		g.drawString(t, x - tw / 2 + 1, y + 5);
		g.setColor(new Color(255, 255, 255, alpha));
		g.drawString(t, x - tw / 2, y + 4);
		g.setFont(f);
	}

	private void drawGun(Graphics2D g, int ox, int oy, int vw, int vh)
	{
		Gun gn = guns[gun];
		double focal = vh * 1.1;
		double bob = Math.sin(bobT * 9) * 0.5, sway = Math.cos(bobT * 4.5) * 0.6;
		double drop = switchT / 0.35 * 14 + (reloadT > 0 ? 6 * Math.sin(Math.min(1, reloadT / gn.reload) * Math.PI) : 0);
		double kickBack = recoil * 3.5, kickUp = recoil * 0.22;
		double baseX = 7.5 + sway, baseY = 5.5 + bob + drop, baseZ = 24 - kickBack;
		double cu = Math.cos(-kickUp), su = Math.sin(-kickUp);
		double cy = Math.cos(-0.06), sy = Math.sin(-0.06); // slight inward turn
		int cx0 = ox + vw / 2, cy0 = oy + vh / 2;

		List<double[]> polys = new ArrayList<>();
		List<Color> colors = new ArrayList<>();
		double[] muzzle = null;
		for (Mesh.Face face : gn.mesh.faces)
		{
			int n = face.pts.length;
			double[] xs = new double[n], ys = new double[n], zs = new double[n];
			double depth = 0;
			for (int i = 0; i < n; i++)
			{
				double[] p = face.pts[i];
				double x = p[0], y = p[1], z = p[2];
				double y1 = y * cu - z * su, z1 = y * su + z * cu; // pitch up for recoil
				double x2 = x * cy + z1 * sy, z2 = -x * sy + z1 * cy;
				xs[i] = x2 + baseX;
				ys[i] = y1 + baseY;
				zs[i] = z2 + baseZ;
				depth += zs[i];
			}
			double[] nrm = face.normal;
			double ny1 = nrm[1] * cu - nrm[2] * su, nz1 = nrm[1] * su + nrm[2] * cu;
			double nx2 = nrm[0] * cy + nz1 * sy, nz2 = -nrm[0] * sy + nz1 * cy;
			// back-face: normal pointing away from the eye
			if (nx2 * xs[0] + ny1 * ys[0] + nz2 * zs[0] >= 0)
			{
				continue;
			}
			double light = 0.35 + 0.65 * Math.max(0, -0.4 * nx2 - 0.75 * ny1 - 0.5 * nz2);
			double[] poly = new double[2 * n + 1];
			poly[0] = depth / n;
			for (int i = 0; i < n; i++)
			{
				double z = Math.max(1, zs[i]);
				poly[1 + 2 * i] = cx0 + xs[i] * focal / z;
				poly[2 + 2 * i] = cy0 + ys[i] * focal / z;
			}
			polys.add(poly);
			Color c = face.color;
			colors.add(new Color(clamp(c.getRed() * light), clamp(c.getGreen() * light), clamp(c.getBlue() * light)));
		}
		Integer[] order = new Integer[polys.size()];
		for (int i = 0; i < order.length; i++)
		{
			order[i] = i;
		}
		java.util.Arrays.sort(order, (a, b) -> Double.compare(polys.get(b)[0], polys.get(a)[0]));
		for (int idx : order)
		{
			double[] poly = polys.get(idx);
			int n = (poly.length - 1) / 2;
			Polygon p = new Polygon();
			for (int i = 0; i < n; i++)
			{
				p.addPoint((int) Math.round(poly[1 + 2 * i]), (int) Math.round(poly[2 + 2 * i]));
			}
			g.setColor(colors.get(idx));
			g.fillPolygon(p);
			g.setColor(colors.get(idx).darker());
			g.drawPolygon(p);
		}
		if (flash > 0)
		{
			double[] t = gn.mesh.muzzle;
			double y1 = t[1] * cu - t[2] * su, z1 = t[1] * su + t[2] * cu;
			double x2 = t[0] * cy + z1 * sy, z2 = -t[0] * sy + z1 * cy;
			double z = z2 + baseZ;
			int mx = (int) (cx0 + (x2 + baseX) * focal / z), my = (int) (cy0 + (y1 + baseY) * focal / z);
			int r = (int) (focal * 3.2 / z);
			Polygon star = new Polygon();
			double rot = rnd.nextDouble();
			for (int i = 0; i < 16; i++)
			{
				double a = rot + i * Math.PI / 8, rr = (i % 2 == 0 ? r : r * 0.4);
				star.addPoint(mx + (int) (Math.cos(a) * rr), my + (int) (Math.sin(a) * rr));
			}
			g.setColor(new Color(255, 170, 40, 220));
			g.fillPolygon(star);
			g.setColor(new Color(255, 250, 200, 240));
			g.fillOval(mx - r / 3, my - r / 3, 2 * r / 3, 2 * r / 3);
		}
	}

	private static int clamp(double v)
	{
		return (int) Math.max(0, Math.min(255, v));
	}

	// ---- gun models (view space: x right, y down, z forward; units roughly cm) ----

	static final class Mesh
	{
		static final class Face
		{
			final double[][] pts;
			final double[] normal;
			final Color color;

			Face(double[][] pts, double[] normal, Color color)
			{
				this.pts = pts;
				this.normal = normal;
				this.color = color;
			}
		}

		final List<Face> faces = new ArrayList<>();
		double[] muzzle = {0, 0, 0};

		Mesh box(double x, double y, double z, double w, double h, double d, Color c)
		{
			double x0 = x - w / 2, x1 = x + w / 2, y0 = y - h / 2, y1 = y + h / 2, z0 = z - d / 2, z1 = z + d / 2;
			quad(c, 0, 0, -1, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
			quad(c, 0, 0, 1, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1);
			quad(c, -1, 0, 0, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1);
			quad(c, 1, 0, 0, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
			quad(c, 0, -1, 0, x0, y0, z0, x0, y0, z1, x1, y0, z1, x1, y0, z0);
			quad(c, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
			return this;
		}

		/** A cylinder along z from z0 to z1. */
		Mesh tube(double x, double y, double z0, double z1, double r, Color c)
		{
			int n = 10;
			for (int i = 0; i < n; i++)
			{
				double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n, am = (a0 + a1) / 2;
				double xa = x + Math.cos(a0) * r, ya = y + Math.sin(a0) * r, xb = x + Math.cos(a1) * r, yb = y + Math.sin(a1) * r;
				quad(c, Math.cos(am), Math.sin(am), 0, xa, ya, z0, xa, ya, z1, xb, yb, z1, xb, yb, z0);
			}
			double[][] front = new double[n][], back = new double[n][];
			for (int i = 0; i < n; i++)
			{
				double a = 2 * Math.PI * i / n;
				front[n - 1 - i] = new double[]{x + Math.cos(a) * r, y + Math.sin(a) * r, z1};
				back[i] = new double[]{x + Math.cos(a) * r, y + Math.sin(a) * r, z0};
			}
			faces.add(new Face(front, new double[]{0, 0, 1}, c.darker()));
			faces.add(new Face(back, new double[]{0, 0, -1}, c));
			return this;
		}

		Mesh muzzle(double x, double y, double z)
		{
			muzzle = new double[]{x, y, z};
			return this;
		}

		private void quad(Color c, double nx, double ny, double nz, double... v)
		{
			faces.add(new Face(new double[][]{{v[0], v[1], v[2]}, {v[3], v[4], v[5]}, {v[6], v[7], v[8]}, {v[9], v[10], v[11]}},
				new double[]{nx, ny, nz}, c));
		}
	}

	private static Gun[] buildGuns()
	{
		Color steel = new Color(105, 110, 120), dark = new Color(62, 65, 72), wood = new Color(120, 72, 36),
			gold = new Color(200, 160, 60), polymer = new Color(78, 88, 70), glass = new Color(40, 90, 120);
		Mesh pistol = new Mesh()
			.box(0, 0, 4, 3, 3.2, 17, steel)
			.box(0, 2.2, 3, 2.6, 1.4, 14, dark)
			.box(0, 6.5, -2, 2.8, 8, 3.6, dark)
			.box(0, 3.6, 2.5, 0.6, 2, 0.6, gold)
			.box(0, -1.9, -3.5, 1, 0.7, 1, dark)
			.box(0, -1.9, 11.5, 0.5, 0.7, 0.6, gold)
			.tube(0, 0, 12.5, 13.6, 0.8, dark)
			.muzzle(0, 0, 14);
		Mesh smg = new Mesh()
			.box(0, 0, 4, 4, 4.4, 20, polymer)
			.box(0, -2.6, 4, 2, 0.9, 14, dark)
			.box(0, 7.5, 7, 2.4, 11, 3.2, dark)
			.box(0, 5.5, -2, 2.6, 7, 3.2, polymer)
			.box(0, 1, -10, 1.6, 2.6, 8, dark)
			.box(0, 2.2, -14.5, 2.6, 5, 1.6, dark)
			.tube(0, -0.6, 14, 22, 1.0, dark)
			.muzzle(0, -0.6, 22.5);
		Mesh shotgun = new Mesh()
			.tube(0, -1.4, -2, 34, 1.3, steel)
			.tube(0, 1.3, 0, 30, 1.0, dark)
			.box(0, 2, 14, 3.4, 2.8, 11, wood)
			.box(0, 0, -6, 3.6, 4.6, 12, dark)
			.box(0, 4.5, -10, 2.8, 6, 3.4, wood)
			.box(0, 3.5, -20, 3, 6, 14, wood)
			.box(0, -2.9, 32, 0.6, 0.8, 0.6, gold)
			.muzzle(0, -1.4, 34.5);
		Mesh rifle = new Mesh()
			.box(0, 0, 0, 3.6, 4.6, 20, steel)
			.tube(0, -0.8, 10, 40, 0.9, dark)
			.box(0, 0.8, 16, 3, 3, 14, wood)
			.tube(0, -4.6, -4, 10, 1.6, dark)
			.tube(0, -4.6, 9.8, 10.4, 1.4, glass)
			.box(0, -3, 0, 1, 1.4, 6, dark)
			.box(0, 7, 2, 2.4, 9, 4, dark)
			.box(0, 5, -9, 2.6, 6, 3.2, wood)
			.box(0, 2.5, -19, 3, 6.5, 16, wood)
			.muzzle(0, -0.8, 40.5);
		return new Gun[]{
			new Gun("Pistol", 35, 1, 0.28, 0.006, false, 12, 1.1, 0.35, pistol),
			new Gun("SMG", 18, 1, 0.085, 0.022, true, 30, 1.6, 0.16, smg),
			new Gun("Shotgun", 16, 8, 0.85, 0.06, false, 6, 2.2, 0.9, shotgun),
			new Gun("Rifle", 90, 1, 0.6, 0.002, false, 5, 2.0, 0.7, rifle),
		};
	}
}
