package net.runelite.fpsmode;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Random;
import net.runelite.api.Actor;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Hitsplat;
import net.runelite.api.HitsplatID;
import net.runelite.api.ItemComposition;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Renderable;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.gameval.SoundEffectID;
import net.runelite.client.plugins.gpu.Mat4;

/**
 * Black Ops style endless zombie wave game, played in whatever part of the real world the player
 * is standing in. Everything is client-side: enemies, guns, drops, shops and effects. The real
 * world is the arena, so the game can be paused instantly (all our objects detach) and resumed
 * later even if the real character has walked off in the meantime (all positions are rebased).
 *
 * <p>Supporting modules:</p>
 * <ul>
 *   <li>{@link WaveRules} - BO1 round counts, health and spawn pacing.</li>
 *   <li>{@link PowerupRules} - BO1 drop/lifetime/score rules.</li>
 *   <li>{@link ZombieFlow} - reachable-tile flow field, wall-safe navigation and spawns.</li>
 *   <li>{@link GunModels}, {@link GunMesh}, {@link GunView} - viewmodel assets and definitions.</li>
 *   <li>{@link ViewModelRenderer} - first-person gun/ADS/plasma rendering.</li>
 * </ul>
 *
 * <p>This class deliberately owns the mutable game session (enemies, rounds, effects). The
 * modules above are stateless or narrowly scoped so they can be tuned independently.</p>
 */
final class ShooterGame
{
	static final int MODE_CASUAL = 0, MODE_NORMAL = 1, MODE_HARDCORE = 2, MODE_SANDBOX = 3;

	static final class Settings
	{
		int mode = MODE_NORMAL;
		int bossEvery = 5;          // 5, 6 or 7 rounds
		int startPoints = 500;
		int maxZombies = 24;
		boolean blood = true;
		boolean holes = true;

		void copyFrom(Settings o)
		{
			mode = o.mode;
			bossEvery = o.bossEvery;
			startPoints = o.startPoints;
			maxZombies = o.maxZombies;
			blood = o.blood;
			holes = o.holes;
		}
	}

	private static final double WALK_REACH = 150;   // attack range, local units
	private static final double BODY = 62;          // hit radius, local units
	private static final double BOSS_BODY = 128;
	private static final double REACH = 150;

	private static final class Kind
	{
		final String name;
		final int npc, ready, walk, attack, death, hp, damage, points, scale, radius;
		final double speed;
		final boolean boss;

		Kind(String name, int npc, int ready, int walk, int attack, int death, int hp,
			double speed, int damage, int points, int scale, int radius, boolean boss)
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
			this.points = points;
			this.scale = scale;
			this.radius = radius;
			this.boss = boss;
		}
	}

	private static final Kind[] KINDS = {
		new Kind("Zombie", NpcID.ZOMBIE_UNARMED, AnimationID.ZOMBIE_UPDATE_READY_NORMAL,
			AnimationID.ZOMBIE_UPDATE_WALK_NORMAL, AnimationID.ZOMBIE_UPDATE_ATTACK_NORMAL,
			AnimationID.ZOMBIE_UPDATE_DEATH_NORMAL, 100, 260, 9, 60, 128, 60, false),
		new Kind("Skeleton", NpcID.SKELETON_UNARMED, AnimationID.SKELETON_UPDATE_READY,
			AnimationID.SKELETON_UPDATE_WALK_SHIELD, AnimationID.SKELETON_UPDATE_ATTACK_WEAPON,
			AnimationID.SKELETON_UPDATE_DEATH, 70, 330, 7, 50, 128, 60, false),
	};

	private static final Kind BOSS_ZOMBIE = new Kind("Abomination", NpcID.ZOMBIE_UNARMED,
		AnimationID.ZOMBIE_UPDATE_READY_NORMAL, AnimationID.ZOMBIE_UPDATE_WALK_NORMAL,
		AnimationID.ZOMBIE_UPDATE_ATTACK_NORMAL, AnimationID.ZOMBIE_UPDATE_DEATH_NORMAL,
		1100, 180, 20, 600, 300, 128, true);
	private static final Kind BOSS_SKELETON = new Kind("Bone Lord", NpcID.SKELETON_UNARMED,
		AnimationID.SKELETON_UPDATE_READY, AnimationID.SKELETON_UPDATE_WALK_SHIELD,
		AnimationID.SKELETON_UPDATE_ATTACK_WEAPON, AnimationID.SKELETON_UPDATE_DEATH,
		950, 205, 18, 600, 280, 116, true);

	// Generic human NPCs used as co-op player avatars. The real player models stay hidden in
	// FPS mode; these bodies are placed at each party member's live FPS position instead.
	private static final int[] AVATAR_NPCS = {NpcID.MAN, NpcID.MAN2, NpcID.WOMAN, NpcID.WOMAN2};
	// Closest visible OSRS weapon models for each FPS gun index (Pistol, SMG, Shotgun, AR, LMG,
	// Sniper, Ray Gun). They are held next to the remote avatar so other players can see switches.
	private static final int[] AVATAR_GUN_ITEMS = {
		ItemID.TOXIC_BLOWPIPE, ItemID.TOXIC_BLOWPIPE, ItemID.HEAVY_BALLISTA,
		ItemID.LIGHT_BALLISTA, ItemID.HEAVY_BALLISTA, ItemID.TWISTED_BOW,
		ItemID.TOXIC_BLOWPIPE,
	};

	private static final class Enemy
	{
		Kind kind;
		RuneLiteObject obj;
		double x, y;
		int hp, maxHp, height, radius, netId;
		double attackCd = 0.8, animT, dyingT = -1, bloodT, stuckT;
		int anim = -1, seed;
	}

	private static final class Avatar
	{
		long memberId;
		String name;
		RuneLiteObject obj;
		RuneLiteObject weapon;
		double x, y, h;
		int height, rotation, anim = -1, gun = -1;
		boolean moving;
	}

	private static final class Station
	{
		int type;          // 0 gun, 1 perk, 2 ammo
		int gun = -1, perk = -1;
		int cost;
		String name;
		double x, y, h;
		Model model;
		RuneLiteObject obj;
		double pulse;
	}

	private static final class Powerup
	{
		int type, netId;
		double x, y, h, t = PowerupRules.LIFETIME;
		RuneLiteObject obj;
	}

	private static final class Particle
	{
		double x, y, h, vx, vy, vh, life, maxLife, size;
		Color color;
		boolean blood;
	}

	private static final class Hole
	{
		double x, y, h, life, maxLife, size;
		boolean wall, blood;
	}

	private static final class Popup
	{
		double x, y, h, t = 1.4;
		String text;
		Color color;
	}

	private static final class Tracer
	{
		double x0, y0, h0, x1, y1, h1, t = 0.09;
		Color color;
		boolean plasma;
	}

	private static final class Blast
	{
		double x, y, h, t = 0.55, maxT = 0.55, radius = 95;
		Color color;
	}

	private static final class Splat
	{
		Actor actor;
		Enemy enemy;
		int amount, type, slot;
		double t = 1.2;
	}

	private static final PowerupType[] POWERUPS = {
		new PowerupType("MAX AMMO", ItemID.RUNE_ARROW, new Color(255, 210, 70)),
		new PowerupType("INSTA-KILL", ItemID.SKULL, new Color(255, 60, 60)),
		new PowerupType("2X POINTS", ItemID.COINS, new Color(255, 230, 90)),
		new PowerupType("NUKE", ItemID.SKULL, new Color(180, 255, 90)),
		new PowerupType("CARPENTER", ItemID.HAMMER, new Color(90, 200, 255)),
		new PowerupType("PACK-A-PUNCH", ItemID.DRAGON_SCIMITAR, new Color(255, 140, 40)),
	};

	private static final class PowerupType
	{
		final String name;
		final int item;
		final Color color;

		PowerupType(String name, int item, Color color)
		{
			this.name = name;
			this.item = item;
			this.color = color;
		}
	}

	private static final String[] PERK_NAMES = {"JUGGERNOG", "SPEED COLA", "DOUBLE TAP", "QUICK REVIVE"};
	private static final int[] PERK_COSTS = {2500, 3000, 2000, 5000};
	private static final int[] PERK_ITEMS = {ItemID._4DOSE2COMBAT, ItemID._4DOSE2ATTACK, ItemID._4DOSE2STRENGTH, ItemID.WIZARDS_MIND_BOMB};
	private static final Color[] PERK_COLORS = {new Color(210, 40, 40), new Color(50, 170, 255), new Color(255, 160, 40), new Color(120, 240, 120)};

	private final Client client;
	private final Random rnd = new Random();
	private final Settings settings = new Settings();
	private final List<Enemy> enemies = new ArrayList<>();
	private final Map<Long, Avatar> avatars = new HashMap<>();
	private final List<Station> stations = new ArrayList<>();
	private final List<Powerup> powerups = new ArrayList<>();
	private final List<Particle> particles = new ArrayList<>();
	private final List<Hole> holes = new ArrayList<>();
	private final List<Popup> popups = new ArrayList<>();
	private final List<Tracer> tracers = new ArrayList<>();
	private final List<Splat> splats = new ArrayList<>();
	private final List<Blast> blasts = new ArrayList<>();
	private final Map<Long, Model> models = new HashMap<>();
	final Gun[] guns = GunModels.buildGuns();

	private final boolean[] owned = new boolean[guns.length];
	private final int[] ammo = new int[guns.length];
	private final boolean[] pap = new boolean[guns.length];
	private final boolean[] perkOwned = new boolean[4];

	boolean attached, started, dead;
	int health = 100, maxHealth = 100, points, score, kills, bestRound, round, revives;
	boolean roundActive, bossRound;
	int gun;
	double instaKill, doublePoints;

	private int toSpawn, spawned, aliveCap;
	private double roundBreak, spawnCd, fireCd, reloadT, switchT, hurt, hitMark, recoil, flash, bobT;
	private double time, healthRegen, moanCd, invuln, aimT, rayBlast, pickupFlash;
	private boolean aiming, nukeKill;
	private Color pickupColor = Color.WHITE;
	private String pickupText;

	private final ZombieFlow navigation = new ZombieFlow();
	private FpsMultiplayer multiplayer;
	private int nextNetId = 1;
	private final Set<Integer> pickedPowerups = new HashSet<>();
	private boolean headMark, triggerWasDown, speedCola, doubleTap;
	private double lastEx, lastEy;
	private String pending;

	ShooterGame(Client client)
	{
		this.client = client;
	}

	void configure(Settings s)
	{
		settings.copyFrom(s);
	}

	void setMultiplayer(FpsMultiplayer multiplayer)
	{
		this.multiplayer = multiplayer;
	}

	boolean isMultiplayerClient()
	{
		return multiplayer != null && multiplayer.isClient();
	}

	boolean isMultiplayerHost()
	{
		return multiplayer != null && multiplayer.isHost();
	}

	boolean isAttached()
	{
		return attached;
	}

	boolean hasSavedGame()
	{
		return started && !dead;
	}

	boolean isStarted()
	{
		return started;
	}

	int currentGun()
	{
		return gun;
	}

	boolean isDead()
	{
		return dead;
	}

	String takeMessage()
	{
		String m = pending;
		pending = null;
		return m;
	}

	private void notify(String text)
	{
		pending = text;
	}

	void start(WorldView wv, double ex, double ey)
	{
		stop();
		started = true;
		dead = false;
		attached = true;
		maxHealth = settings.mode == MODE_CASUAL ? 150 : settings.mode == MODE_SANDBOX ? 200 : 100;
		health = maxHealth;
		points = settings.mode == MODE_SANDBOX ? 100000 : settings.startPoints;
		score = kills = round = revives = 0;
		roundActive = false;
		bossRound = false;
		toSpawn = spawned = aliveCap = 0;
		roundBreak = 2.5;
		spawnCd = fireCd = reloadT = switchT = hurt = hitMark = recoil = flash = bobT = 0;
		time = healthRegen = moanCd = invuln = aimT = rayBlast = pickupFlash = 0;
		aiming = nukeKill = false;
		pickupText = null;
		pickupColor = Color.WHITE;
		navigation.reset();
		instaKill = doublePoints = 0;
		triggerWasDown = false;
		pickedPowerups.clear();
		lastEx = ex;
		lastEy = ey;
		gun = 0;
		Arrays.fill(owned, false);
		Arrays.fill(ammo, 0);
		Arrays.fill(pap, false);
		Arrays.fill(perkOwned, false);
		owned[0] = true;
		if (settings.mode == MODE_SANDBOX)
		{
			Arrays.fill(owned, true);
		}
		for (int i = 0; i < guns.length; i++)
		{
			if (owned[i])
			{
				ammo[i] = guns[i].mag;
			}
		}
		enemies.clear();
		powerups.clear();
		particles.clear();
		holes.clear();
		popups.clear();
		tracers.clear();
		splats.clear();
		blasts.clear();
		stations.clear();
		createStations(wv, ex, ey);
		notify(settings.mode == MODE_SANDBOX
			? "Sandbox: god mode is active, all guns unlocked. Backtick pauses."
			: "Survive the rounds. Backtick pauses and saves the game.");
	}

	void stop()
	{
		detach();
		started = false;
		dead = false;
		bestRound = Math.max(bestRound, round);
		enemies.clear();
		stations.clear();
		powerups.clear();
		particles.clear();
		holes.clear();
		popups.clear();
		tracers.clear();
		splats.clear();
		blasts.clear();
		navigation.reset();
		attached = false;
	}

	/** Detach every RuneLite object but keep the whole game in memory. */
	void detach()
	{
		for (Enemy e : enemies)
		{
			if (e.obj != null)
			{
				e.obj.setActive(false);
				e.obj = null;
			}
		}
		for (Station s : stations)
		{
			if (s.obj != null)
			{
				s.obj.setActive(false);
				s.obj = null;
			}
		}
		for (Powerup p : powerups)
		{
			if (p.obj != null)
			{
				p.obj.setActive(false);
				p.obj = null;
			}
		}
		clearAvatars();
		attached = false;
	}

	/** Recreate all RuneLite objects after a pause. Positions must already be rebased. */
	void attach(WorldView wv)
	{
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		int plane = wv.getPlane();
		for (Enemy e : enemies)
		{
			if (e.dyingT >= 0)
			{
				continue;
			}
			Model m = npcModel(e.kind.npc, e.kind.scale);
			if (m == null)
			{
				continue;
			}
			e.obj = client.createRuneLiteObject();
			e.obj.setModel(m);
			e.obj.setLocation(new LocalPoint((int) (e.x - baseX), (int) (e.y - baseY), wv), plane);
			e.anim = -1;
			play(e, e.kind.walk, true);
			e.obj.setActive(true);
		}
		for (Station s : stations)
		{
			s.h = ground(wv, s.x, s.y);
			if (s.model == null)
			{
				continue;
			}
			s.obj = client.createRuneLiteObject();
			s.obj.setModel(s.model);
			s.obj.setLocation(new LocalPoint((int) (s.x - baseX), (int) (s.y - baseY), wv), plane);
			s.obj.setActive(true);
		}
		for (Powerup p : powerups)
		{
			p.h = ground(wv, p.x, p.y);
			Model m = powerupModel(p.type);
			if (m == null)
			{
				continue;
			}
			p.obj = client.createRuneLiteObject();
			p.obj.setModel(m);
			p.obj.setLocation(new LocalPoint((int) (p.x - baseX), (int) (p.y - baseY), wv), plane);
			p.obj.setZ((int) (p.h - 40));
			p.obj.setActive(true);
		}
		attached = true;
		updateRemotePlayers(wv);
	}

	/** Shift the whole saved game after the real player has moved while paused. */
	void rebase(double dx, double dy)
	{
		for (Enemy e : enemies)
		{
			e.x += dx;
			e.y += dy;
		}
		for (Station s : stations)
		{
			s.x += dx;
			s.y += dy;
		}
		for (Powerup p : powerups)
		{
			p.x += dx;
			p.y += dy;
		}
		for (Particle p : particles)
		{
			p.x += dx;
			p.y += dy;
		}
		for (Hole h : holes)
		{
			h.x += dx;
			h.y += dy;
		}
		for (Popup p : popups)
		{
			p.x += dx;
			p.y += dy;
		}
		for (Tracer t : tracers)
		{
			t.x0 += dx;
			t.y0 += dy;
			t.x1 += dx;
			t.y1 += dy;
		}
		lastEx += dx;
		lastEy += dy;
	}

	void selectGun(int i)
	{
		if (i < 0 || i >= guns.length || i == gun || !(owned[i] || settings.mode == MODE_SANDBOX))
		{
			return;
		}
		gun = i;
		reloadT = 0;
		switchT = 0.35;
	}

	void cycleGun(int dir)
	{
		for (int k = 1; k <= guns.length; k++)
		{
			int j = ((gun + dir * k) % guns.length + guns.length) % guns.length;
			if (j == gun)
			{
				continue;
			}
			if (owned[j] || settings.mode == MODE_SANDBOX)
			{
				selectGun(j);
				return;
			}
		}
		notify("Only the pistol is owned. Buy another weapon at a gun station.");
	}

	void reload()
	{
		if (settings.mode != MODE_SANDBOX && reloadT <= 0 && ammo[gun] < guns[gun].mag)
		{
			reloadT = guns[gun].reload;
		}
	}

	// ---- shops ----

	private Station nearestStation(double x, double y, double max)
	{
		Station best = null;
		double bestD = max;
		for (Station s : stations)
		{
			double d = Math.hypot(s.x - x, s.y - y);
			if (d < bestD)
			{
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	private int refillCost(int i)
	{
		return Math.max(150, guns[i].cost / 4);
	}

	String prompt()
	{
		Station st = nearestStation(lastEx, lastEy, 240);
		if (st == null)
		{
			return null;
		}
		if (st.type == 2)
		{
			return "[E] Ammo crate - refill every gun (1000)";
		}
		if (st.type == 1)
		{
			return perkOwned[st.perk] ? st.name + " - installed"
				: "[E] Buy " + st.name + " (" + st.cost + ")";
		}
		Gun g = guns[st.gun];
		if (settings.mode == MODE_SANDBOX)
		{
			return g.name + " - unlimited ammo";
		}
		if (owned[st.gun])
		{
			return "[E] Refill " + g.name + " (" + refillCost(st.gun) + ")";
		}
		return "[E] Buy " + g.name + " (" + st.cost + ")";
	}

	String interact(WorldView wv)
	{
		Station st = nearestStation(lastEx, lastEy, 240);
		if (st == null)
		{
			return null;
		}
		if (st.type == 2)
		{
			if (settings.mode == MODE_SANDBOX)
			{
				return "Ammo is unlimited in sandbox.";
			}
			if (points < 1000)
			{
				return "You need 1000 points for the ammo crate.";
			}
			points -= 1000;
			for (int i = 0; i < guns.length; i++)
			{
				if (owned[i])
				{
					ammo[i] = guns[i].mag;
				}
			}
			playSound(SoundEffectID.COINS);
			return "Ammo refilled.";
		}
		if (st.type == 1)
		{
			if (perkOwned[st.perk])
			{
				return st.name + " is already installed.";
			}
			if (points < st.cost)
			{
				return "You need " + st.cost + " points for " + st.name + ".";
			}
			points -= st.cost;
			perkOwned[st.perk] = true;
			applyPerk(st.perk);
			playSound(SoundEffectID.WOTF_RAINBOW_POWERUP_ACTIVATE);
			return st.name + " installed!";
		}
		int i = st.gun;
		Gun g = guns[i];
		if (settings.mode == MODE_SANDBOX)
		{
			return g.name + " has unlimited ammo.";
		}
		if (owned[i])
		{
			int c = refillCost(i);
			if (points < c)
			{
				return "You need " + c + " points to refill the " + g.name + ".";
			}
			points -= c;
			ammo[i] = g.mag;
			playSound(SoundEffectID.COINS);
			return g.name + " refilled.";
		}
		if (points < g.cost)
		{
			return "You need " + g.cost + " points for the " + g.name + ".";
		}
		points -= g.cost;
		owned[i] = true;
		ammo[i] = g.mag;
		selectGun(i);
		playSound(SoundEffectID.COINS);
		return "Bought the " + g.name + "!";
	}

	private void applyPerk(int perk)
	{
		switch (perk)
		{
			case 0:
				maxHealth = Math.max(maxHealth, 200);
				health = maxHealth;
				break;
			case 1:
				speedCola = true;
				break;
			case 2:
				doubleTap = true;
				break;
			case 3:
				revives = Math.max(revives, 1);
				break;
			default:
				break;
		}
	}

	// ---- rounds ----

	private int aliveCount()
	{
		int n = 0;
		for (Enemy e : enemies)
		{
			if (e.dyingT < 0)
			{
				n++;
			}
		}
		return n;
	}

	private int aliveCap()
	{
		if (bossRound)
		{
			return Math.max(1, Math.min(3, toSpawn - spawned + aliveCount()));
		}
		return WaveRules.aliveCap(settings.maxZombies);
	}

	private void beginRound(int n)
	{
		// Normal rounds use the real BO1 solo counts. Boss rounds are our custom
		// wave every 5/6/7 rounds and intentionally use one or two bosses instead.
		round = n;
		bossRound = settings.bossEvery > 0 && n % settings.bossEvery == 0;
		toSpawn = bossRound ? (n >= 15 ? 2 : 1) : WaveRules.zombieCount(n);
		spawned = 0;
		roundActive = true;
		spawnCd = 0.7;
		health = Math.min(maxHealth, health + 12);
		notify((bossRound ? "BOSS ROUND " : "ROUND ") + n);
		playSound(bossRound ? SoundEffectID.WOTF_RAINBOW_POWERUP_ACTIVATE : SoundEffectID.WOTF_RAINBOW_POWERUP_RECIEVE);
	}

	private void endRound()
	{
		roundActive = false;
		roundBreak = 5.5;
		bestRound = Math.max(bestRound, round);
		int bonus = round * 100;
		points += bonus;
		score += bonus;
		notify("Round " + round + " cleared! +" + bonus + " points.");
		playSound(SoundEffectID.WOTF_RAINBOW_POWERUP_RECIEVE);
	}

	// ---- simulation ----

	boolean update(double dt, WorldView wv, double ex, double ey, double eyeH, double air,
		double yaw, double pitch, boolean trigger, boolean aim, boolean moving)
	{
		if (!attached || dead)
		{
			return false;
		}
		lastEx = ex;
		lastEy = ey;
		time += dt;
		if (settings.mode == MODE_SANDBOX)
		{
			health = maxHealth;
		}
		navigation.ensure(wv, ex, ey, time);
		aiming = aim;
		aimT += ((aiming ? 1 : 0) - aimT) * Math.min(1, dt * 15);
		aimT = Math.max(0, Math.min(1, aimT));
		hurt = Math.max(0, hurt - dt);
		hitMark = Math.max(0, hitMark - dt);
		flash = Math.max(0, flash - dt);
		rayBlast = Math.max(0, rayBlast - dt);
		pickupFlash = Math.max(0, pickupFlash - dt * 1.25);
		for (Iterator<Blast> blastIt = blasts.iterator(); blastIt.hasNext(); )
		{
			Blast b = blastIt.next();
			if ((b.t -= dt) <= 0)
			{
				blastIt.remove();
			}
		}
		recoil = Math.max(0, recoil - dt * 6 * Math.max(recoil, 0.15));
		switchT = Math.max(0, switchT - dt);
		invuln = Math.max(0, invuln - dt);
		if (moving)
		{
			bobT += dt;
		}
		if (instaKill > 0)
		{
			instaKill = Math.max(0, instaKill - dt);
		}
		if (doublePoints > 0)
		{
			doublePoints = Math.max(0, doublePoints - dt);
		}
		if (settings.mode == MODE_SANDBOX)
		{
			for (int i = 0; i < guns.length; i++)
			{
				ammo[i] = guns[i].mag;
			}
		}

		// Trigger handling: automatic weapons fire while held; everything else waits for a
		// fresh press. ADS smoothly tightens spread and reduces kick while the right mouse is held.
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
			boolean inf = settings.mode == MODE_SANDBOX;
			if (!inf && ammo[gun] <= 0)
			{
				reload();
			}
			else
			{
				if (!inf)
				{
					ammo[gun]--;
				}
				fireCd = g.delay * (doubleTap ? 0.72 : 1.0);
				recoil = Math.min(1.4, recoil + g.kick * (1 - 0.45 * aimT));
				flash = gun == 6 ? 0.18 : 0.06;
				if (gun == 6)
				{
					rayBlast = ViewModelRenderer.RAY_BLAST_TIME;
				}
				playSound(gun == 5 ? SoundEffectID.CRUMBLE_HIT : SoundEffectID.FIRESTRIKE_HIT);
				if (multiplayer != null && multiplayer.isActive())
				{
					multiplayer.sendShot(gun, ex, ey, ground(wv, ex, ey) - 110, yaw, pitch);
				}
				double spread = g.spread * (1 - 0.7 * aimT);
				for (int p = 0; p < g.pellets; p++)
				{
					int dmg = g.damage + rnd.nextInt(Math.max(1, g.damage / 6)) - g.damage / 12;
					if (pap[gun])
					{
						dmg = (int) (dmg * 2.0);
					}
					if (doubleTap)
					{
						dmg = (int) (dmg * 1.1);
					}
					shoot(wv, ex, ey, eyeH, yaw + rnd.nextGaussian() * spread,
						pitch + rnd.nextGaussian() * spread, dmg, g.splash, g.tracer);
				}
				if (!inf && ammo[gun] == 0)
				{
					reload();
				}
			}
		}
		if (reloadT > 0 && speedCola)
		{
			reloadT -= dt * 0.45;
		}

		boolean remoteClient = isMultiplayerClient();
		if (!remoteClient)
		{
			if (!roundActive)
			{
				roundBreak -= dt;
				if (roundBreak <= 0)
				{
					beginRound(round + 1);
				}
			}
			else
			{
				spawnCd -= dt;
				int alive = aliveCount();
				if (spawned < toSpawn && spawnCd <= 0 && alive < aliveCap())
				{
					if (spawn(wv, ex, ey))
					{
						spawned++;
					}
					spawnCd = bossRound ? 1.6 : WaveRules.spawnDelay(round);
				}
				// Re-check after spawning: the last spawn of a round must not end it immediately.
				if (spawned >= toSpawn && aliveCount() == 0)
				{
					endRound();
				}
			}
		}

		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		updateRemotePlayers(wv);
		if (remoteClient)
		{
			updateRemoteEnemies(dt, wv, air);
		}
		else
		{
			int maxX = wv.getSizeX() * 128, maxY = wv.getSizeY() * 128;
			for (Iterator<Enemy> enemyIt = enemies.iterator(); enemyIt.hasNext(); )
			{
				Enemy e = enemyIt.next();
				if (e.dyingT >= 0)
				{
					if ((e.dyingT -= dt) < 0)
					{
						if (e.obj != null)
						{
							e.obj.setActive(false);
							e.obj = null;
						}
						enemyIt.remove();
					}
					continue;
				}
				double lx = e.x - baseX, ly = e.y - baseY;
				if (lx < 128 || ly < 128 || lx >= maxX - 128 || ly >= maxY - 128)
				{
					relocate(wv, e, ex, ey);
					lx = e.x - baseX;
					ly = e.y - baseY;
				}
				double dx = ex - e.x, dy = ey - e.y, dist = Math.hypot(dx, dy);
				if (dist > 26 * 128)
				{
					// The player ran far away; bring this straggler back into the fight.
					relocate(wv, e, ex, ey);
					lx = e.x - baseX;
					ly = e.y - baseY;
					dx = ex - e.x;
					dy = ey - e.y;
					dist = Math.hypot(dx, dy);
				}
				e.animT -= dt;
				e.bloodT = Math.max(0, e.bloodT - dt);
				boolean visible = dist > REACH || navigation.canSee(wv, e.x, e.y, ex, ey);
				if (dist > REACH || !visible)
				{
					if (e.animT <= 0)
					{
						e.animT = play(e, e.kind.walk, true);
					}
					double roundSpeed = 1.0 + Math.min(0.6, Math.max(0, round - 1) * 0.025);
					double speed = e.kind.speed * roundSpeed * (settings.mode == MODE_HARDCORE ? 1.15
						: settings.mode == MODE_CASUAL ? 0.9 : 1.0);
					double step = speed * dt;
					double[] target = navigation.nextTarget(wv, e.x, e.y, ex, ey);
					boolean reachable = target != null;
					boolean moved = false;
					if (reachable)
					{
						double tx = target[0], ty = target[1];
						double ddx = tx - e.x, ddy = ty - e.y, dd = Math.hypot(ddx, ddy);
						if (dd > 0.5)
						{
							double mx = ddx / dd * Math.min(step, dd);
							double my = ddy / dd * Math.min(step, dd);
							double lx2 = e.x - baseX, ly2 = e.y - baseY;
							if (FpsModePlugin.canMove(wv, lx2, ly2, lx2 + mx + Math.signum(mx) * 18, ly2))
							{
								e.x += mx;
								moved = true;
							}
							if (FpsModePlugin.canMove(wv, e.x - baseX, ly2, e.x - baseX, ly2 + my + Math.signum(my) * 18))
							{
								e.y += my;
								moved = true;
							}
						}
					}
					if (moved)
					{
						e.stuckT = 0;
					}
					else if ((e.stuckT += dt) > 3.0)
					{
						e.stuckT = 0;
						relocate(wv, e, ex, ey);
						dx = ex - e.x;
						dy = ey - e.y;
					}
				}
				else
				{
					e.stuckT = 0;
					if (air < 170 && invuln <= 0 && (e.attackCd -= dt) <= 0)
					{
						e.attackCd = e.kind.boss ? 1.25 : 1.7;
						e.animT = play(e, e.kind.attack, true);
						int dmg = (int) (e.kind.damage * (settings.mode == MODE_CASUAL ? 0.6
							: settings.mode == MODE_HARDCORE ? 1.5 : settings.mode == MODE_SANDBOX ? 0.3 : 1.0))
							+ rnd.nextInt(4);
						damagePlayer(dmg);
						playSound(SoundEffectID.ZOMBIE_ATTACK);
					}
					else if (e.animT <= 0)
					{
						e.animT = play(e, e.kind.ready, true);
					}
				}
				if (e.obj != null)
				{
					e.obj.setLocation(new LocalPoint((int) (e.x - baseX), (int) (e.y - baseY), wv), wv.getPlane());
					e.obj.setOrientation((int) Math.round(Math.atan2(-dx, -dy) * 2048 / (2 * Math.PI)) & 2047);
				}
			}
		}

		for (Station s : stations)
		{
			s.pulse += dt;
			if (s.obj != null)
			{
				s.h = ground(wv, s.x, s.y);
				s.obj.setLocation(new LocalPoint((int) (s.x - baseX), (int) (s.y - baseY), wv), wv.getPlane());
			}
		}

		if (remoteClient)
		{
			updateRemotePowerups(wv);
		}
		else
		{
			for (Iterator<Powerup> it = powerups.iterator(); it.hasNext(); )
			{
				Powerup p = it.next();
				p.t -= dt;
				if (p.t <= 0)
				{
					if (p.obj != null)
					{
						p.obj.setActive(false);
					}
					it.remove();
					continue;
				}
				if (Math.hypot(p.x - ex, p.y - ey) < 110)
				{
					if (p.obj != null)
					{
						p.obj.setActive(false);
					}
					applyPowerup(wv, p);
					it.remove();
					continue;
				}
				if (p.obj != null)
				{
					p.obj.setLocation(new LocalPoint((int) (p.x - baseX), (int) (p.y - baseY), wv), wv.getPlane());
					p.obj.setZ((int) (p.h - 45 - Math.sin(time * 3 + p.t) * 18));
				}
			}
		}

		for (Iterator<Particle> it = particles.iterator(); it.hasNext(); )
		{
			Particle p = it.next();
			p.life -= dt;
			if (p.life <= 0)
			{
				it.remove();
				continue;
			}
			p.x += p.vx * dt;
			p.y += p.vy * dt;
			p.h += p.vh * dt;
			p.vh += (p.blood ? 900 : 420) * dt;
			double gr = ground(wv, p.x, p.y);
			if (p.h > gr)
			{
				p.h = gr;
				p.vh *= -0.25;
				p.vx *= 0.5;
				p.vy *= 0.5;
				if (p.blood)
				{
					p.life = Math.min(p.life, 0.3);
				}
			}
		}
		for (Iterator<Hole> it = holes.iterator(); it.hasNext(); )
		{
			Hole h = it.next();
			if ((h.life -= dt) <= 0)
			{
				it.remove();
			}
		}
		for (Iterator<Popup> it = popups.iterator(); it.hasNext(); )
		{
			Popup p = it.next();
			p.t -= dt;
			p.h -= 26 * dt;
			if (p.t <= 0)
			{
				it.remove();
			}
		}
		for (Iterator<Tracer> it = tracers.iterator(); it.hasNext(); )
		{
			Tracer t = it.next();
			if ((t.t -= dt) <= 0)
			{
				it.remove();
			}
		}
		for (Iterator<Splat> it = splats.iterator(); it.hasNext(); )
		{
			Splat sp = it.next();
			if ((sp.t -= dt) <= 0)
			{
				it.remove();
			}
		}

		if (!roundActive && health < maxHealth)
		{
			healthRegen += dt;
			if (healthRegen >= 1)
			{
				healthRegen = 0;
				health = Math.min(maxHealth, health + 3);
			}
		}

		if (aliveCount() > 0 && (moanCd -= dt) <= 0)
		{
			moanCd = 7 + rnd.nextInt(8);
			playSound(SoundEffectID.ZOMBIE_MOAN);
		}

		if (health <= 0)
		{
			if (revives > 0)
			{
				revives--;
				health = maxHealth;
				invuln = 3.0;
				hurt = 0;
				notify("QUICK REVIVE! You are back up.");
				playSound(SoundEffectID.WOTF_RAINBOW_POWERUP_ACTIVATE);
			}
			else
			{
				dead = true;
				bestRound = Math.max(bestRound, round);
				return true;
			}
		}
		return false;
	}

	private void damagePlayer(int dmg)
	{
		if (settings.mode == MODE_SANDBOX)
		{
			health = maxHealth;
			return;
		}
		if (invuln > 0)
		{
			return;
		}
		health -= dmg;
		hurt = 0.45;
		playSound(SoundEffectID.SWORD_HIT2);
	}

	// ---- spawning ----

	private boolean spawn(WorldView wv, double ex, double ey)
	{
		double[] pos = navigation.randomSpawn(wv, ex, ey, 6, 12, rnd);
		if (pos == null)
		{
			return false;
		}
		Kind k = bossRound
			? ((round / Math.max(1, settings.bossEvery)) % 2 == 0 ? BOSS_SKELETON : BOSS_ZOMBIE)
			: (rnd.nextDouble() < 0.55 ? KINDS[0] : KINDS[1]);
		Model m = npcModel(k.npc, k.scale);
		if (m == null)
		{
			return false;
		}
		Enemy e = new Enemy();
		e.kind = k;
		e.netId = nextNetId++;
		e.x = pos[0];
		e.y = pos[1];
		e.height = modelHeight(m);
		e.radius = k.radius;
		e.seed = rnd.nextInt(1 << 20);
		// BO1 health curve, with our custom skeleton slightly weaker and bosses ~2x tougher.
		double healthScale = settings.mode == MODE_HARDCORE ? 1.2 : settings.mode == MODE_CASUAL ? 0.8 : 1.0;
		double kindScale = k.boss ? (k == BOSS_SKELETON ? 2.0 : 2.2) : (k == KINDS[1] ? 0.9 : 1.0);
		e.maxHp = e.hp = (int) Math.max(1, WaveRules.zombieHealth(round) * kindScale * healthScale);
		e.obj = client.createRuneLiteObject();
		e.obj.setModel(m);
		e.obj.setLocation(new LocalPoint((int) (e.x - wv.getBaseX() * 128.0),
			(int) (e.y - wv.getBaseY() * 128.0), wv), wv.getPlane());
		e.anim = -1;
		play(e, k.walk, true);
		e.obj.setActive(true);
		enemies.add(e);
		if (k.boss)
		{
			notify("A boss has entered the area!");
			playSound(SoundEffectID.WOTF_RAINBOW_POWERUP_ACTIVATE);
		}
		return true;
	}

	private void relocate(WorldView wv, Enemy e, double ex, double ey)
	{
		double[] p = navigation.randomSpawn(wv, ex, ey, 6, 16, rnd);
		if (p == null)
		{
			return;
		}
		e.x = p[0];
		e.y = p[1];
		if (e.obj != null)
		{
			e.obj.setLocation(new LocalPoint((int) (e.x - wv.getBaseX() * 128.0),
				(int) (e.y - wv.getBaseY() * 128.0), wv), wv.getPlane());
		}
	}

	// ---- shops in the world ----

	private void createStations(WorldView wv, double ex, double ey)
	{
		stations.clear();
		int[] gunIdx = {1, 2, 3, 4, 5, 6};
		int[] items = {ItemID.DRAGON_DAGGER, ItemID.DRAGON_SCIMITAR, ItemID.RUNE_SCIMITAR,
			ItemID.ABYSSAL_WHIP, ItemID.MAGIC_SHORTBOW, ItemID.STAFF_OF_AIR};
		int[] scales = {280, 280, 280, 280, 280, 320};
		double step = 2 * Math.PI / 11;
		double angle = -Math.PI / 2;
		for (int i = 0; i < gunIdx.length; i++)
		{
			addStation(wv, ex, ey, angle + step * i, 4.5 * 128, 0, gunIdx[i], -1,
				guns[gunIdx[i]].name, guns[gunIdx[i]].cost, items[i], scales[i]);
		}
		for (int p = 0; p < PERK_NAMES.length; p++)
		{
			addStation(wv, ex, ey, angle + step * (6 + p), 4.5 * 128, 1, -1, p,
				PERK_NAMES[p], PERK_COSTS[p], PERK_ITEMS[p], 300);
		}
		addStation(wv, ex, ey, angle + step * 10, 4 * 128, 2, -1, -1,
			"AMMO CRATE", 1000, ItemID.RUNE_ARROW, 400);
	}

	private void addStation(WorldView wv, double ex, double ey, double angle, double radius,
		int type, int gun, int perk, String name, int cost, int item, int scale)
	{
		double[] pos = findSpot(wv, ex, ey, angle, radius);
		Station s = new Station();
		s.type = type;
		s.gun = gun;
		s.perk = perk;
		s.name = name;
		s.cost = cost;
		s.x = pos[0];
		s.y = pos[1];
		s.h = ground(wv, s.x, s.y);
		s.model = itemModel(item, scale);
		if (s.model != null)
		{
			s.obj = client.createRuneLiteObject();
			s.obj.setModel(s.model);
			s.obj.setLocation(new LocalPoint((int) (s.x - wv.getBaseX() * 128.0),
				(int) (s.y - wv.getBaseY() * 128.0), wv), wv.getPlane());
			s.obj.setOrientation(rnd.nextInt(2048));
			s.obj.setActive(true);
		}
		stations.add(s);
	}

	private double[] findSpot(WorldView wv, double ex, double ey, double angle, double radius)
	{
		for (int i = 0; i < 90; i++)
		{
			double a = angle + (rnd.nextDouble() - 0.5) * 0.9;
			double r = radius + (rnd.nextDouble() - 0.5) * 110;
			double x = ex + Math.cos(a) * r, y = ey + Math.sin(a) * r;
			if (!ZombieFlow.walkable(wv, x, y))
			{
				continue;
			}
			if (Math.hypot(x - ex, y - ey) < 2.5 * 128)
			{
				continue;
			}
			boolean clear = true;
			for (Station s : stations)
			{
				if (Math.hypot(s.x - x, s.y - y) < 230)
				{
					clear = false;
					break;
				}
			}
			if (clear)
			{
				return new double[]{x, y};
			}
		}
		// Confined areas (small caves, islands) may not have a clear spot on this station's ray.
		// Look anywhere nearby first, then anywhere in the loaded scene, always on walkable ground.
		for (int i = 0; i < 500; i++)
		{
			double a = rnd.nextDouble() * 2 * Math.PI;
			double r = (3 + rnd.nextDouble() * 8) * 128;
			double x = ex + Math.cos(a) * r, y = ey + Math.sin(a) * r;
			if (Math.hypot(x - ex, y - ey) < 2.5 * 128 || !ZombieFlow.walkable(wv, x, y))
			{
				continue;
			}
			boolean clear = true;
			for (Station s : stations)
			{
				if (Math.hypot(s.x - x, s.y - y) < 200)
				{
					clear = false;
					break;
				}
			}
			if (clear)
			{
				return new double[]{x, y};
			}
		}
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		int sizeX = wv.getSizeX(), sizeY = wv.getSizeY();
		for (int i = 0; i < 800; i++)
		{
			int tx = 2 + rnd.nextInt(Math.max(1, sizeX - 4));
			int ty = 2 + rnd.nextInt(Math.max(1, sizeY - 4));
			double x = baseX + (tx << 7) + 64, y = baseY + (ty << 7) + 64;
			if (Math.hypot(x - ex, y - ey) < 2.5 * 128 || !ZombieFlow.walkable(wv, x, y))
			{
				continue;
			}
			boolean clear = true;
			for (Station s : stations)
			{
				if (Math.hypot(s.x - x, s.y - y) < 200)
				{
					clear = false;
					break;
				}
			}
			if (clear)
			{
				return new double[]{x, y};
			}
		}
		return new double[]{ex + Math.cos(angle) * radius, ey + Math.sin(angle) * radius};
	}

	// ---- shooting ----

	private void shoot(WorldView wv, double ex, double ey, double eyeH, double yaw, double pitch,
		int damage, double splash, Color tracerColor)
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
			double px = ex + hx * t, py = ey + hy * t;
			if (Math.hypot(px - e.x, py - e.y) > e.radius)
			{
				continue;
			}
			double gr = ground(wv, e.x, e.y);
			double top = gr - e.height;
			double h = eyeH + hz * t;
			// Strict vertical hitbox: aiming above the model top (or below the feet) is a miss.
			// The old +-30 unit slack made shots a full head above the zombie register as headshots.
			if (h < top - 1.5 || h > gr + 4)
			{
				continue;
			}
			bestT = t;
			target = e;
			// The head is also narrower than the body: a shot at shoulder height/width is a body hit.
			head = h < top + e.height * 0.15
				&& Math.hypot(px - e.x, py - e.y) < e.radius * 0.5;
		}
		double max = 2400;
		double limit = target == null ? max : Math.min(max, bestT - 6);
		double block = rayBlockDistance(wv, ex, ey, eyeH, hx, hy, hz, limit);
		if (target != null && block < bestT - 12)
		{
			target = null;
		}
		double endT = target != null ? bestT : Math.min(block, max);
		double ix = ex + hx * endT, iy = ey + hy * endT, ih = eyeH + hz * endT;
		Tracer tr = new Tracer();
		tr.x0 = ex;
		tr.y0 = ey;
		tr.h0 = eyeH - 28;
		tr.x1 = ix;
		tr.y1 = iy;
		tr.h1 = ih;
		tr.color = tracerColor;
		tr.plasma = splash > 0;
		if (tr.plasma)
		{
			tr.t = 0.16;
		}
		tracers.add(tr);
		if (splash > 0)
		{
			Blast b = new Blast();
			b.x = ix;
			b.y = iy;
			b.h = ih;
			b.radius = 110;
			b.color = tracerColor;
			blasts.add(b);
		}
		if (target != null)
		{
			hitEnemy(wv, target, damage, head);
			if (splash > 0)
			{
				explode(wv, ix, iy, ih, splash * 0.8, damage / 2);
			}
		}
		else
		{
			if (block < max)
			{
				impact(wv, ix, iy, ih);
			}
			if (splash > 0)
			{
				explode(wv, ix, iy, ih, splash, damage);
			}
		}
	}

	/** Distance along the ray at which terrain or a tall enough object blocks it. */
	private double rayBlockDistance(WorldView wv, double ex, double ey, double eyeH,
		double hx, double hy, double hz, double max)
	{
		for (double s = 56; s < max; s += 30)
		{
			double x = ex + hx * s, y = ey + hy * s, h = eyeH + hz * s;
			double gr = ground(wv, x, y);
			if (h > gr + 2)
			{
				return s;
			}
			double top = obstacleTop(wv, x, y);
			if (top < gr - 6 && h > top + 6)
			{
				return s;
			}
		}
		return max;
	}

	/** Highest solid thing on the tile under a point, in world height units (negative is up). */
	private double obstacleTop(WorldView wv, double wx, double wy)
	{
		Scene scene = wv.getScene();
		if (scene == null)
		{
			return Double.POSITIVE_INFINITY;
		}
		Tile[][][] all = scene.getTiles();
		if (all == null)
		{
			return Double.POSITIVE_INFINITY;
		}
		int plane = wv.getPlane();
		if (plane < 0 || plane >= all.length)
		{
			return Double.POSITIVE_INFINITY;
		}
		int tx = (int) (wx - wv.getBaseX() * 128.0) >> 7;
		int ty = (int) (wy - wv.getBaseY() * 128.0) >> 7;
		Tile[][] tiles = all[plane];
		if (tx < 0 || ty < 0 || tx >= tiles.length || ty >= tiles[tx].length)
		{
			return Double.POSITIVE_INFINITY;
		}
		Tile tile = tiles[tx][ty];
		if (tile == null)
		{
			return Double.POSITIVE_INFINITY;
		}
		double g = ground(wv, wx, wy);
		double top = g;
		boolean any = false;
		WallObject wall = tile.getWallObject();
		if (wall != null)
		{
			top = Math.min(top, modelTop(wall.getRenderable1(), g));
			top = Math.min(top, modelTop(wall.getRenderable2(), g));
			any = true;
		}
		DecorativeObject deco = tile.getDecorativeObject();
		if (deco != null)
		{
			top = Math.min(top, modelTop(deco.getRenderable(), g));
			top = Math.min(top, modelTop(deco.getRenderable2(), g));
			any = true;
		}
		GroundObject ground = tile.getGroundObject();
		if (ground != null)
		{
			top = Math.min(top, modelTop(ground.getRenderable(), g));
			any = true;
		}
		GameObject[] objects = tile.getGameObjects();
		if (objects != null)
		{
			for (GameObject go : objects)
			{
				if (go != null)
				{
					top = Math.min(top, modelTop(go.getRenderable(), g));
					any = true;
				}
			}
		}
		if (!any)
		{
			CollisionData[] maps = wv.getCollisionMaps();
			if (maps != null && maps[plane] != null)
			{
				int[][] fl = maps[plane].getFlags();
				if (tx < fl.length && ty < fl[tx].length && (fl[tx][ty] & CollisionDataFlag.BLOCK_MOVEMENT_OBJECT) != 0)
				{
					top = g - 400;
				}
			}
		}
		return top;
	}

	private double modelTop(Renderable renderable, double ground)
	{
		if (renderable == null)
		{
			return ground;
		}
		Model m = renderable.getModel();
		if (m == null)
		{
			return ground;
		}
		float min = 0;
		float[] ys = m.getVerticesY();
		int n = Math.min(m.getVerticesCount(), ys == null ? 0 : ys.length);
		for (int i = 0; i < n; i++)
		{
			min = Math.min(min, ys[i]);
		}
		return Math.max(ground - 700, Math.min(ground, ground + min));
	}

	private void impact(WorldView wv, double x, double y, double h)
	{
		if (settings.holes && holes.size() < 140)
		{
			Hole hole = new Hole();
			hole.x = x;
			hole.y = y;
			hole.h = h;
			hole.size = 4 + rnd.nextInt(5);
			hole.life = hole.maxLife = 40 + rnd.nextInt(30);
			// Above the floor means it hit a wall/object; otherwise it is a hole in the ground.
			hole.wall = h < ground(wv, x, y) - 6;
			holes.add(hole);
		}
		for (int i = 0; i < 5; i++)
		{
			Particle p = new Particle();
			p.x = x;
			p.y = y;
			p.h = h;
			p.vx = (rnd.nextDouble() - 0.5) * 80;
			p.vy = (rnd.nextDouble() - 0.5) * 80;
			p.vh = -(20 + rnd.nextDouble() * 90);
			p.life = p.maxLife = 0.2 + rnd.nextDouble() * 0.2;
			p.size = 2 + rnd.nextDouble() * 2;
			p.color = new Color(255, 215, 120);
			particles.add(p);
		}
		trimParticles();
	}

	private void explode(WorldView wv, double x, double y, double h, double radius, int damage)
	{
		for (Enemy e : enemies)
		{
			if (e.dyingT >= 0)
			{
				continue;
			}
			double d = Math.hypot(e.x - x, e.y - y);
			if (d < radius * 1.8)
			{
				int dmg = (int) (damage * (1.0 - Math.min(1, d / (radius * 1.8)) * 0.65));
				hitEnemy(wv, e, Math.max(1, dmg), false);
			}
		}
		for (int i = 0; i < 26; i++)
		{
			Particle p = new Particle();
			p.x = x;
			p.y = y;
			p.h = h;
			double a = rnd.nextDouble() * 2 * Math.PI, s = 60 + rnd.nextDouble() * 260;
			p.vx = Math.cos(a) * s;
			p.vy = Math.sin(a) * s;
			p.vh = -(60 + rnd.nextDouble() * 220);
			p.life = p.maxLife = 0.35 + rnd.nextDouble() * 0.5;
			p.size = 3 + rnd.nextDouble() * 4;
			p.color = rnd.nextBoolean() ? new Color(120, 255, 90) : new Color(40, 220, 120);
			particles.add(p);
		}
		trimParticles();
		playSound(SoundEffectID.CRUMBLE_HIT);
	}

	private void trimParticles()
	{
		while (particles.size() > 300)
		{
			particles.remove(0);
		}
	}

	private void hitEnemy(WorldView wv, Enemy e, int damage, boolean head)
	{
		if (e.dyingT >= 0)
		{
			return;
		}
		if (isMultiplayerClient())
		{
			if (multiplayer != null)
			{
				multiplayer.sendDamage(e.netId, damage, head);
			}
			hitMark = 0.18;
			headMark = head;
			int hitPts = doublePoints > 0 ? 20 : 10;
			points += hitPts;
			score += hitPts;
			double gr = ground(wv, e.x, e.y);
			bloodBurst(wv, e.x, e.y, gr - e.height * 0.6, e.height, head ? 24 : 12);
			playSound(SoundEffectID.ZOMBIE_HIT);
			return;
		}
		boolean boss = e.kind.boss;
		int dmg = Math.max(1, damage);
		if (!nukeKill)
		{
			// BO1 pays 10 points for every bullet that connects (20 under Double Points).
			int hitPts = doublePoints > 0 ? 20 : 10;
			points += hitPts;
			score += hitPts;
		}
		if (head)
		{
			dmg = boss ? (int) (dmg * 2.5) : 99999;
		}
		if (instaKill > 0)
		{
			dmg = boss ? Math.max(dmg, e.maxHp / 6) : 99999;
		}
		int shown = Math.max(1, Math.min(e.hp, dmg));
		e.hp -= dmg;
		e.bloodT = 3.5;
		hitMark = 0.18;
		headMark = head;
		Splat sp = new Splat();
		sp.enemy = e;
		sp.amount = shown;
		sp.type = HitsplatID.DAMAGE_ME;
		addSplat(sp);
		double gr = ground(wv, e.x, e.y);
		bloodBurst(wv, e.x, e.y, gr - e.height * 0.6, e.height, head ? 24 : 12);
		playSound(SoundEffectID.ZOMBIE_HIT);
		if (e.hp <= 0)
		{
			killEnemy(wv, e, head);
		}
	}

	private void killEnemy(WorldView wv, Enemy e, boolean head)
	{
		if (e.dyingT >= 0)
		{
			return;
		}
		e.hp = 0;
		e.dyingT = play(e, e.kind.death, false) + 0.25;
		kills++;
		double gr = ground(wv, e.x, e.y);
		int pts = 0;
		if (!nukeKill)
		{
			pts = (int) (e.kind.points * (doublePoints > 0 ? 2 : 1) * (head ? 1.5 : 1));
			points += pts;
			score += pts;
			addPopup(e.x, e.y, gr - e.height - 24, (head ? "HEADSHOT " : "+") + pts,
				head ? new Color(255, 90, 90) : new Color(255, 230, 120));
		}
		bloodBurst(wv, e.x, e.y, gr - e.height * 0.5, e.height, 30);
		if (settings.blood)
		{
			for (int i = 0; i < 5; i++)
			{
				bloodDecal(wv, e.x + (rnd.nextDouble() - 0.5) * 80,
					e.y + (rnd.nextDouble() - 0.5) * 80, gr);
			}
		}
		maybeDrop(wv, e);
		playSound(SoundEffectID.ZOMBIE_DEATH);
		if (e.kind.boss)
		{
			notify(pts > 0 ? "Boss down! +" + pts + " points." : "Boss down!");
		}
	}

	private void bloodBurst(WorldView wv, double x, double y, double h, int height, int count)
	{
		if (!settings.blood)
		{
			return;
		}
		for (int i = 0; i < count; i++)
		{
			Particle p = new Particle();
			p.x = x;
			p.y = y;
			p.h = h + (rnd.nextDouble() - 0.5) * height * 0.5;
			p.vx = (rnd.nextDouble() - 0.5) * 150;
			p.vy = (rnd.nextDouble() - 0.5) * 150;
			p.vh = -(40 + rnd.nextDouble() * 160);
			p.life = p.maxLife = 0.5 + rnd.nextDouble() * 0.7;
			p.size = 2 + rnd.nextDouble() * 4;
			p.color = rnd.nextBoolean() ? new Color(170, 0, 0) : new Color(120, 0, 0);
			p.blood = true;
			particles.add(p);
		}
		trimParticles();
	}

	private void bloodDecal(WorldView wv, double x, double y, double gr)
	{
		Hole h = new Hole();
		h.x = x;
		h.y = y;
		h.h = gr + 2;
		h.size = 16 + rnd.nextInt(24);
		h.life = h.maxLife = 25 + rnd.nextInt(35);
		h.blood = true;
		holes.add(h);
		while (holes.size() > 150)
		{
			holes.remove(0);
		}
	}

	private void addPopup(double x, double y, double h, String text, Color color)
	{
		Popup p = new Popup();
		p.x = x;
		p.y = y;
		p.h = h;
		p.text = text;
		p.color = color;
		popups.add(p);
		while (popups.size() > 24)
		{
			popups.remove(0);
		}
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
		if (splats.size() > 40)
		{
			splats.remove(0);
		}
	}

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

	// ---- powerups ----

	private void maybeDrop(WorldView wv, Enemy e)
	{
		// BO1 keeps at most one power-up on the map and uses a roughly 4% drop chance.
		// Bosses are our custom round-end enemy, so they always leave one behind.
		if (nukeKill || !powerups.isEmpty())
		{
			return;
		}
		if (e.kind.boss || rnd.nextDouble() < PowerupRules.DROP_CHANCE)
		{
			spawnPowerup(wv, e.x + (rnd.nextDouble() - 0.5) * 90, e.y + (rnd.nextDouble() - 0.5) * 90);
		}
	}

	private void spawnPowerup(WorldView wv, double x, double y)
	{
		double r = rnd.nextDouble();
		int type = r < 0.24 ? 0 : r < 0.44 ? 1 : r < 0.64 ? 2 : r < 0.75 ? 3 : r < 0.88 ? 4 : 5;
		Powerup p = new Powerup();
		p.netId = nextNetId++;
		p.type = type;
		p.x = x;
		p.y = y;
		p.h = ground(wv, x, y);
		p.t = PowerupRules.LIFETIME;
		Model m = powerupModel(type);
		if (m != null)
		{
			p.obj = client.createRuneLiteObject();
			p.obj.setModel(m);
			p.obj.setLocation(new LocalPoint((int) (x - wv.getBaseX() * 128.0),
				(int) (y - wv.getBaseY() * 128.0), wv), wv.getPlane());
			p.obj.setZ((int) (p.h - 45));
			p.obj.setActive(true);
		}
		powerups.add(p);
	}

	private void applyPowerup(WorldView wv, Powerup p)
	{
		PowerupType t = POWERUPS[p.type];
		switch (p.type)
		{
			case 0:
				for (int i = 0; i < guns.length; i++)
				{
					if (owned[i])
					{
						ammo[i] = guns[i].mag;
					}
				}
				break;
			case 1:
				instaKill = PowerupRules.INSTA_KILL_TIME;
				break;
			case 2:
				doublePoints = PowerupRules.DOUBLE_POINTS_TIME;
				break;
			case 3:
				nukeKill = true;
				for (Enemy e : new ArrayList<>(enemies))
				{
					if (e.dyingT >= 0)
					{
						continue;
					}
					if (e.kind.boss)
					{
						e.hp -= e.maxHp / 3;
						if (e.hp <= 0)
						{
							killEnemy(wv, e, false);
						}
					}
					else
					{
						killEnemy(wv, e, false);
					}
				}
				nukeKill = false;
				points += PowerupRules.NUKE_POINTS;
				score += PowerupRules.NUKE_POINTS;
				break;
			case 4:
				health = maxHealth;
				points += PowerupRules.CARPENTER_POINTS;
				score += PowerupRules.CARPENTER_POINTS;
				break;
			case 5:
				if (!pap[gun])
				{
					pap[gun] = true;
					ammo[gun] = guns[gun].mag;
				}
				else
				{
					points += 500;
					score += 500;
				}
				break;
			default:
				break;
		}
		// Pickup feedback: screen flash + banner + expanding world ring, all tinted with the
		// power-up colour. This is intentionally visual-only; the effect logic is above.
		pickupFlash = 1.2;
		pickupColor = t.color;
		pickupText = t.name;
		Blast b = new Blast();
		b.x = p.x;
		b.y = p.y;
		b.h = p.h;
		b.radius = 150;
		b.maxT = 1.0;
		b.t = 1.0;
		b.color = t.color;
		blasts.add(b);
		notify("POWERUP: " + t.name);
		playSound(SoundEffectID.WOTF_RAINBOW_POWERUP_RECIEVE);
	}


	// ---- multiplayer snapshots ----

	FpsStateUpdate snapshotState()
	{
		FpsStateUpdate state = new FpsStateUpdate();
		state.round = round;
		state.roundActive = roundActive;
		state.bossRound = bossRound;
		state.toSpawn = toSpawn;
		state.spawned = spawned;
		state.roundBreak = roundBreak;
		for (Enemy e : enemies)
		{
			if (e.obj == null)
			{
				continue;
			}
			if (e.netId == 0)
			{
				e.netId = nextNetId++;
			}
			FpsEnemySnap snap = new FpsEnemySnap();
			snap.id = e.netId;
			snap.kind = kindId(e.kind);
			snap.x = e.x;
			snap.y = e.y;
			snap.hp = e.hp;
			snap.maxHp = e.maxHp;
			snap.height = e.height;
			snap.radius = e.radius;
			snap.dying = e.dyingT >= 0;
			snap.anim = snap.dying ? 3
				: e.anim == e.kind.attack ? 2
				: e.anim == e.kind.ready ? 1 : 0;
			state.enemies.add(snap);
		}
		for (Powerup p : powerups)
		{
			if (p.netId == 0)
			{
				p.netId = nextNetId++;
			}
			FpsPowerupSnap snap = new FpsPowerupSnap();
			snap.id = p.netId;
			snap.type = p.type;
			snap.x = p.x;
			snap.y = p.y;
			snap.t = p.t;
			state.powerups.add(snap);
		}
		return state;
	}

	FpsPresenceUpdate snapshotPresence()
	{
		FpsPresenceUpdate presence = new FpsPresenceUpdate();
		presence.playing = started && !dead;
		presence.round = round;
		presence.score = score;
		presence.kills = kills;
		presence.health = health;
		presence.maxHealth = maxHealth;
		return presence;
	}

	void applyRemoteState(FpsStateUpdate state)
	{
		if (!attached)
		{
			return;
		}
		round = state.round;
		roundActive = state.roundActive;
		bossRound = state.bossRound;
		toSpawn = state.toSpawn;
		spawned = state.spawned;
		roundBreak = state.roundBreak;

		double baseX = client.getTopLevelWorldView().getBaseX() * 128.0;
		double baseY = client.getTopLevelWorldView().getBaseY() * 128.0;
		Set<Integer> seen = new HashSet<>();
		for (FpsEnemySnap snap : state.enemies)
		{
			seen.add(snap.id);
			Enemy e = null;
			for (Enemy candidate : enemies)
			{
				if (candidate.netId == snap.id)
				{
					e = candidate;
					break;
				}
			}
			if (e == null)
			{
				Kind kind = kindFor(snap.kind);
				Model model = npcModel(kind.npc, kind.scale);
				if (model == null)
				{
					continue;
				}
				e = new Enemy();
				e.kind = kind;
				e.netId = snap.id;
				e.height = snap.height;
				e.radius = snap.radius;
				e.seed = rnd.nextInt(1 << 20);
				e.obj = client.createRuneLiteObject();
				e.obj.setModel(model);
				e.obj.setActive(true);
				e.anim = -1;
				enemies.add(e);
			}
			e.x = snap.x;
			e.y = snap.y;
			e.hp = snap.hp;
			e.maxHp = snap.maxHp;
			e.height = snap.height;
			e.radius = snap.radius;
			e.bloodT = Math.max(0, e.bloodT - 0.016);
			if (e.obj != null)
			{
				e.obj.setLocation(new LocalPoint((int) (e.x - baseX), (int) (e.y - baseY),
					client.getTopLevelWorldView()), client.getTopLevelWorldView().getPlane());
				double dx = lastEx - e.x, dy = lastEy - e.y;
				e.obj.setOrientation((int) Math.round(Math.atan2(-dx, -dy) * 2048 / (2 * Math.PI)) & 2047);
				e.obj.setActive(true);
			}
			if (snap.dying)
			{
				if (e.dyingT < 0)
				{
					e.dyingT = 999;
					play(e, e.kind.death, false);
				}
			}
			else
			{
				if (e.dyingT >= 0)
				{
					e.dyingT = -1;
					e.anim = -1;
				}
				int wanted = snap.anim == 2 ? e.kind.attack : snap.anim == 1 ? e.kind.ready : e.kind.walk;
				if (e.anim != wanted)
				{
					e.animT = play(e, wanted, true);
				}
			}
		}
		for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); )
		{
			Enemy e = it.next();
			if (!seen.contains(e.netId))
			{
				if (e.obj != null)
				{
					e.obj.setActive(false);
					e.obj = null;
				}
				it.remove();
			}
		}

		Set<Integer> seenPowerups = new HashSet<>();
		for (FpsPowerupSnap snap : state.powerups)
		{
			seenPowerups.add(snap.id);
			if (pickedPowerups.contains(snap.id))
			{
				continue;
			}
			Powerup p = null;
			for (Powerup candidate : powerups)
			{
				if (candidate.netId == snap.id)
				{
					p = candidate;
					break;
				}
			}
			if (p == null)
			{
				p = new Powerup();
				p.netId = snap.id;
				p.type = snap.type;
				Model model = powerupModel(snap.type);
				if (model != null)
				{
					p.obj = client.createRuneLiteObject();
					p.obj.setModel(model);
					p.obj.setActive(true);
				}
				powerups.add(p);
			}
			p.type = snap.type;
			p.x = snap.x;
			p.y = snap.y;
			p.t = snap.t;
			p.h = ground(client.getTopLevelWorldView(), p.x, p.y);
			if (p.obj != null)
			{
				p.obj.setLocation(new LocalPoint((int) (p.x - baseX), (int) (p.y - baseY),
					client.getTopLevelWorldView()), client.getTopLevelWorldView().getPlane());
				p.obj.setZ((int) (p.h - 45));
			}
		}
		for (Iterator<Powerup> it = powerups.iterator(); it.hasNext(); )
		{
			Powerup p = it.next();
			if (!seenPowerups.contains(p.netId))
			{
				if (p.obj != null)
				{
					p.obj.setActive(false);
				}
				it.remove();
			}
		}
	}

	void applyRemoteShot(FpsShotUpdate shot)
	{
		if (!attached || shot == null || shot.gun < 0 || shot.gun >= guns.length)
		{
			return;
		}
		if (Math.hypot(shot.x - lastEx, shot.y - lastEy) > 55 * 128)
		{
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null)
		{
			return;
		}
		Gun g = guns[shot.gun];
		playSound(shot.gun == 5 ? SoundEffectID.CRUMBLE_HIT : SoundEffectID.FIRESTRIKE_HIT);
		Particle muzzle = new Particle();
		muzzle.x = shot.x;
		muzzle.y = shot.y;
		muzzle.h = shot.h;
		muzzle.life = muzzle.maxLife = 0.10;
		muzzle.size = 18;
		muzzle.color = g.tracer;
		particles.add(muzzle);
		int pellets = Math.max(1, g.pellets);
		for (int i = 0; i < pellets; i++)
		{
			double yaw = shot.yaw + (pellets > 1 ? rnd.nextGaussian() * g.spread : 0);
			double pitch = shot.pitch + (pellets > 1 ? rnd.nextGaussian() * g.spread : 0);
			double cp = Math.cos(pitch);
			double hx = -Math.sin(yaw) * cp, hy = Math.cos(yaw) * cp, hz = Math.sin(pitch);
			double block = rayBlockDistance(wv, shot.x, shot.y, shot.h, hx, hy, hz, 2400);
			double t = Math.min(block, 2400);
			Tracer tr = new Tracer();
			tr.x0 = shot.x;
			tr.y0 = shot.y;
			tr.h0 = shot.h;
			tr.x1 = shot.x + hx * t;
			tr.y1 = shot.y + hy * t;
			tr.h1 = shot.h + hz * t;
			tr.color = g.tracer;
			tr.plasma = g.splash > 0;
			if (tr.plasma)
			{
				tr.t = 0.16;
			}
			tracers.add(tr);
			if (g.splash > 0)
			{
				Blast b = new Blast();
				b.x = tr.x1;
				b.y = tr.y1;
				b.h = tr.h1;
				b.radius = 110;
				b.color = g.tracer;
				blasts.add(b);
			}
		}
	}

	void applyRemoteDamage(int enemyId, int damage, boolean head)
	{
		Enemy target = null;
		for (Enemy e : enemies)
		{
			if (e.netId == enemyId)
			{
				target = e;
				break;
			}
		}
		WorldView wv = client.getTopLevelWorldView();
		if (target == null || wv == null)
		{
			return;
		}
		hitEnemy(wv, target, damage, head);
	}

	void applyRemotePickup(int powerupId)
	{
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null)
		{
			return;
		}
		for (Iterator<Powerup> it = powerups.iterator(); it.hasNext(); )
		{
			Powerup p = it.next();
			if (p.netId == powerupId)
			{
				if (p.obj != null)
				{
					p.obj.setActive(false);
				}
				applyPowerup(wv, p);
				it.remove();
				return;
			}
		}
	}

	/**
	 * Turn the latest party player-state snapshots into visible bodies at their FPS positions.
	 * Real players are hidden by the plugin, so these are the only player characters seen in co-op.
	 */
	private void updateRemotePlayers(WorldView wv)
	{
		if (multiplayer == null)
		{
			clearAvatars();
			return;
		}
		Set<Long> seen = new HashSet<>();
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		int maxX = wv.getSizeX() * 128 - 1, maxY = wv.getSizeY() * 128 - 1;
		for (FpsPlayerStateUpdate state : multiplayer.playerStates())
		{
			if (state == null)
			{
				continue;
			}
			long id = state.getMemberId();
			seen.add(id);
			Avatar a = avatars.get(id);
			if (a == null)
			{
				Model m = avatarModel(id);
				if (m == null)
				{
					continue;
				}
				a = new Avatar();
				a.memberId = id;
				a.height = modelHeight(m);
				a.obj = client.createRuneLiteObject();
				a.obj.setModel(m);
				a.obj.setActive(true);
				avatars.put(id, a);
			}
			a.name = state.name;
			a.x = state.x;
			a.y = state.y;
			a.rotation = state.rotation;
			a.moving = state.moving;
			a.h = ground(wv, a.x, a.y);
			if (a.obj != null)
			{
				int lx = Math.max(0, Math.min(maxX, (int) (a.x - baseX)));
				int ly = Math.max(0, Math.min(maxY, (int) (a.y - baseY)));
				a.obj.setLocation(new LocalPoint(lx, ly, wv), wv.getPlane());
				a.obj.setOrientation(a.rotation & 2047);
				int anim = a.moving ? AnimationID.HUMAN_WALK_F : AnimationID.HUMAN_READY;
				if (a.anim != anim)
				{
					a.anim = anim;
					Animation animation = client.loadAnimation(anim);
					if (animation != null)
					{
						a.obj.setAnimation(animation);
						a.obj.setShouldLoop(true);
					}
				}
			}
			int wantedGun = Math.max(0, Math.min(guns.length - 1, state.gun));
			if (a.weapon == null || a.gun != wantedGun)
			{
				Model weaponModel = avatarGunModel(wantedGun);
				if (weaponModel != null)
				{
					if (a.weapon == null)
					{
						a.weapon = client.createRuneLiteObject();
					}
					a.weapon.setModel(weaponModel);
					a.weapon.setActive(true);
					a.gun = wantedGun;
				}
			}
			if (a.weapon != null)
			{
				double yaw = Math.PI - a.rotation * 2 * Math.PI / 2048.0;
				double fx = -Math.sin(yaw), fy = Math.cos(yaw);
				double rx = Math.cos(yaw), ry = Math.sin(yaw);
				double hx = a.x + rx * 42 + fx * 12;
				double hy = a.y + ry * 42 + fy * 12;
				int lx = Math.max(0, Math.min(maxX, (int) (hx - baseX)));
				int ly = Math.max(0, Math.min(maxY, (int) (hy - baseY)));
				a.weapon.setLocation(new LocalPoint(lx, ly, wv), wv.getPlane());
				a.weapon.setZ((int) (a.h - 110));
				a.weapon.setOrientation(a.rotation & 2047);
			}
		}
		for (Iterator<Avatar> it = avatars.values().iterator(); it.hasNext(); )
		{
			Avatar a = it.next();
			if (!seen.contains(a.memberId))
			{
				if (a.obj != null)
				{
					a.obj.setActive(false);
				}
				if (a.weapon != null)
				{
					a.weapon.setActive(false);
				}
				it.remove();
			}
		}
	}

	private void clearAvatars()
	{
		for (Avatar a : avatars.values())
		{
			if (a.obj != null)
			{
				a.obj.setActive(false);
			}
			if (a.weapon != null)
			{
				a.weapon.setActive(false);
			}
		}
		avatars.clear();
	}

	private Model avatarModel(long memberId)
	{
		int npc = AVATAR_NPCS[(int) Math.floorMod(memberId, AVATAR_NPCS.length)];
		return npcModel(npc, 128);
	}

	private Model avatarGunModel(int gun)
	{
		int item = AVATAR_GUN_ITEMS[Math.max(0, Math.min(AVATAR_GUN_ITEMS.length - 1, gun))];
		return itemModel(item, 190);
	}

	private void drawRemotePlayers(Graphics2D g, WorldView wv)
	{
		Font base = g.getFont();
		g.setFont(base.deriveFont(Font.BOLD, 12f));
		for (Avatar a : avatars.values())
		{
			if (a.obj == null || Math.hypot(a.x - lastEx, a.y - lastEy) > 55 * 128)
			{
				continue;
			}
			int[] p = toScreen(a.x, a.y, a.h - a.height - 26);
			if (p == null)
			{
				continue;
			}
			String name = a.name == null || a.name.isEmpty() ? "Player" : a.name;
			int tw = g.getFontMetrics().stringWidth(name);
			g.setColor(new Color(0, 0, 0, 160));
			g.fillRect(p[0] - tw / 2 - 5, p[1] - 13, tw + 10, 17);
			g.setColor(new Color(90, 180, 255, 180));
			g.drawRect(p[0] - tw / 2 - 5, p[1] - 13, tw + 10, 17);
			centeredText(g, name, p[0], p[1], new Color(170, 225, 255));
			g.setColor(new Color(100, 230, 120));
			g.fillOval(p[0] - tw / 2 - 12, p[1] - 9, 5, 5);
		}
		g.setFont(base);
	}

	private void updateRemoteEnemies(double dt, WorldView wv, double air)
	{
		for (Enemy e : enemies)
		{
			if (e.obj != null)
			{
				double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
				e.obj.setLocation(new LocalPoint((int) (e.x - baseX), (int) (e.y - baseY), wv), wv.getPlane());
				e.obj.setOrientation((int) Math.round(Math.atan2(-(lastEx - e.x), -(lastEy - e.y))
					* 2048 / (2 * Math.PI)) & 2047);
			}
			if (e.dyingT >= 0)
			{
				continue;
			}
			double dx = lastEx - e.x, dy = lastEy - e.y;
			double dist = Math.hypot(dx, dy);
			e.bloodT = Math.max(0, e.bloodT - dt);
			if (dist <= REACH && air < 170 && invuln <= 0 && (e.attackCd -= dt) <= 0
				&& navigation.canSee(wv, e.x, e.y, lastEx, lastEy))
			{
				e.attackCd = e.kind.boss ? 1.25 : 1.7;
				e.animT = play(e, e.kind.attack, true);
				int dmg = (int) (e.kind.damage * (settings.mode == MODE_CASUAL ? 0.6
					: settings.mode == MODE_HARDCORE ? 1.5 : settings.mode == MODE_SANDBOX ? 0.3 : 1.0))
					+ rnd.nextInt(4);
				damagePlayer(dmg);
				playSound(SoundEffectID.ZOMBIE_ATTACK);
			}
		}
	}

	private void updateRemotePowerups(WorldView wv)
	{
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		for (Iterator<Powerup> it = powerups.iterator(); it.hasNext(); )
		{
			Powerup p = it.next();
			if (p.obj != null)
			{
				p.obj.setLocation(new LocalPoint((int) (p.x - baseX), (int) (p.y - baseY), wv), wv.getPlane());
				p.obj.setZ((int) (p.h - 45 - Math.sin(time * 3 + p.t) * 18));
			}
			if (Math.hypot(p.x - lastEx, p.y - lastEy) < 110)
			{
				pickedPowerups.add(p.netId);
				if (multiplayer != null)
				{
					multiplayer.sendPickup(p.netId);
				}
				if (p.obj != null)
				{
					p.obj.setActive(false);
				}
				applyPowerup(wv, p);
				it.remove();
			}
		}
	}

	private static Kind kindFor(int id)
	{
		switch (id)
		{
			case 0: return KINDS[0];
			case 1: return KINDS[1];
			case 2: return BOSS_ZOMBIE;
			default: return BOSS_SKELETON;
		}
	}

	private static int kindId(Kind kind)
	{
		if (kind == KINDS[0])
		{
			return 0;
		}
		if (kind == KINDS[1])
		{
			return 1;
		}
		return kind == BOSS_ZOMBIE ? 2 : 3;
	}

	// ---- models and helpers ----

	private Model npcModel(int npc, int scale)
	{
		long key = (1L << 48) | ((long) (npc & 0xFFFFFF) << 20) | (scale & 0xFFFFF);
		return models.computeIfAbsent(key, k ->
		{
			NPCComposition c = client.getNpcDefinition(npc);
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
					md = md.recolor(from[i], to[i]);
				}
			}
			md = md.cloneVertices();
			md = md.scale(scale, scale, scale);
			return md.light(64, 850, -30, -50, -30);
		});
	}

	private Model itemModel(int item, int scale)
	{
		long key = (2L << 48) | ((long) (item & 0xFFFFFF) << 20) | (scale & 0xFFFFF);
		return models.computeIfAbsent(key, k ->
		{
			ItemComposition ic = client.getItemDefinition(item);
			if (ic == null)
			{
				return null;
			}
			int modelId = ic.getInventoryModel();
			if (modelId <= 0)
			{
				return null;
			}
			ModelData md = client.loadModelData(modelId);
			if (md == null)
			{
				return null;
			}
			md = md.cloneColors();
			short[] from = ic.getColorToReplace(), to = ic.getColorToReplaceWith();
			if (from != null && to != null)
			{
				for (int i = 0; i < Math.min(from.length, to.length); i++)
				{
					md = md.recolor(from[i], to[i]);
				}
			}
			md = md.cloneVertices();
			md = md.scale(scale, scale, scale);
			return md.light(64, 850, -30, -50, -30);
		});
	}

	private Model powerupModel(int type)
	{
		return itemModel(POWERUPS[type].item, 360);
	}

	private static int modelHeight(Model m)
	{
		float[] ys = m.getVerticesY();
		int n = Math.min(m.getVerticesCount(), ys == null ? 0 : ys.length);
		float top = 0;
		for (int i = 0; i < n; i++)
		{
			top = Math.min(top, ys[i]);
		}
		return Math.max(80, Math.min(560, (int) -top));
	}

	@SuppressWarnings("deprecation")
	private double play(Enemy e, int anim, boolean loop)
	{
		Animation a = client.loadAnimation(anim);
		double len = 0.9;
		if (a == null)
		{
			return len;
		}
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
		if (e.obj != null && (e.anim != anim || !loop))
		{
			e.anim = anim;
			e.obj.setAnimation(a);
			e.obj.setShouldLoop(loop);
		}
		return len;
	}

	private double ground(WorldView wv, double x, double y)
	{
		int lx = (int) (x - wv.getBaseX() * 128.0);
		int ly = (int) (y - wv.getBaseY() * 128.0);
		lx = Math.max(0, Math.min(wv.getSizeX() * 128 - 1, lx));
		ly = Math.max(0, Math.min(wv.getSizeY() * 128 - 1, ly));
		LocalPoint lp = new LocalPoint(lx, ly, wv);
		return Perspective.getTileHeight(client, lp, wv.getPlane());
	}

	private void playSound(int id)
	{
		try
		{
			client.playSoundEffect(id);
		}
		catch (RuntimeException ignored)
		{
		}
	}

	// ---- drawing: world ----

	private float[] rMat;
	private boolean rHeightIsY;
	private int rOx, rOy, rVw, rVh;
	private double rBaseX, rBaseY;

	void render(Graphics2D g, float[] cam, boolean heightIsY)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int vw = client.getViewportWidth(), vh = client.getViewportHeight();
		int ox = client.getViewportXOffset(), oy = client.getViewportYOffset();
		WorldView wv = client.getTopLevelWorldView();
		rOx = ox;
		rOy = oy;
		rVw = vw;
		rVh = vh;
		if (cam != null && wv != null)
		{
			rHeightIsY = heightIsY;
			rBaseX = wv.getBaseX() * 128.0;
			rBaseY = wv.getBaseY() * 128.0;
			float[] m = Mat4.scale(client.getScale(), client.getScale(), 1);
			Mat4.mul(m, Mat4.projection(vw, vh, 50));
			Mat4.mul(m, Mat4.rotateX(cam[3]));
			Mat4.mul(m, Mat4.rotateY(cam[4]));
			Mat4.mul(m, Mat4.translate(-cam[0], -cam[1], -cam[2]));
			rMat = m;
			for (NPC n : wv.npcs())
			{
				actorBar(g, n);
			}
			drawEnemies(g, wv);
			drawRemotePlayers(g, wv);
			drawStations(g, wv);
			drawPowerups(g, wv);
			drawHoles(g, wv);
			drawParticles(g, wv);
			drawTracers(g, wv);
			drawBlasts(g, wv);
			drawPopups(g, wv);
			drawSplats(g, wv);
		}
		// ADS focus vignette: darkens the screen edges while the right mouse is held.
		if (aimT > 0.01)
		{
			int a = (int) (aimT * 105);
			g.setPaint(new RadialGradientPaint(new Point2D.Float(ox + vw / 2f, oy + vh / 2f),
				Math.max(vw, vh) * 0.72f, new float[]{0.35f, 1f},
				new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, a)}));
			g.fillRect(ox, oy, vw, vh);
		}
		if (pickupFlash > 0 && pickupColor != null)
		{
			float a = (float) Math.min(1, pickupFlash);
			int strong = (int) (95 * a), soft = (int) (30 * a);
			Color c = pickupColor;
			g.setPaint(new RadialGradientPaint(new Point2D.Float(ox + vw / 2f, oy + vh / 2f),
				Math.max(vw, vh) * 0.85f, new float[]{0f, 0.45f, 1f},
				new Color[]{new Color(c.getRed(), c.getGreen(), c.getBlue(), strong),
					new Color(c.getRed(), c.getGreen(), c.getBlue(), soft), new Color(0, 0, 0, 0)}));
			g.fillRect(ox, oy, vw, vh);
		}
		drawHud(g, ox, oy, vw, vh);
	}

	private int[] toScreen(double wx, double wy, double h)
	{
		return toScreen(wx, wy, h, rMat, rHeightIsY, rBaseX, rBaseY, rOx, rOy, rVw, rVh);
	}

	private static int[] toScreen(double wx, double wy, double h, float[] m, boolean heightIsY,
		double baseX, double baseY, int ox, int oy, int vw, int vh)
	{
		if (m == null)
		{
			return null;
		}
		float lx = (float) (wx - baseX), ly = (float) (wy - baseY);
		float vx = lx, vy = heightIsY ? (float) h : ly, vz = heightIsY ? ly : (float) h;
		float cx = m[0] * vx + m[4] * vy + m[8] * vz + m[12];
		float cy = m[1] * vx + m[5] * vy + m[9] * vz + m[13];
		float cw = m[3] * vx + m[7] * vy + m[11] * vz + m[15];
		if (cw <= 1)
		{
			return null;
		}
		int sx = ox + (int) ((cx / cw + 1) * vw / 2);
		int sy = oy + (int) ((1 - cy / cw) * vh / 2);
		if (sx < ox - 80 || sx > ox + vw + 80 || sy < oy - 80 || sy > oy + vh + 80)
		{
			return null;
		}
		return new int[]{sx, sy};
	}

	private void actorBar(Graphics2D g, Actor a)
	{
		int ratio = a.getHealthRatio(), scale = a.getHealthScale();
		LocalPoint lp = a.getLocalLocation();
		if (ratio < 0 || scale <= 0 || lp == null || a.getWorldView() != client.getTopLevelWorldView())
		{
			return;
		}
		double h = Perspective.getTileHeight(client, lp, a.getWorldView().getPlane()) - a.getLogicalHeight() - 15;
		int[] p = toScreen(lp.getX(), lp.getY(), h, rMat, rHeightIsY, rBaseX, rBaseY, rOx, rOy, rVw, rVh);
		if (p == null)
		{
			return;
		}
		int bw = 32, bx = p[0] - bw / 2, fill = Math.min(bw, bw * ratio / scale);
		if (ratio > 0 && fill == 0)
		{
			fill = 1;
		}
		g.setColor(new Color(0, 0, 0, 140));
		g.fillRect(bx - 1, p[1] - 1, bw + 2, 7);
		g.setColor(new Color(0, 220, 0));
		g.fillRect(bx, p[1], fill, 5);
		g.setColor(new Color(220, 0, 0));
		g.fillRect(bx + fill, p[1], bw - fill, 5);
	}

	private void drawEnemies(Graphics2D g, WorldView wv)
	{
		Font base = g.getFont();
		for (Enemy e : enemies)
		{
			if (e.dyingT >= 0)
			{
				continue;
			}
			if (Math.hypot(e.x - lastEx, e.y - lastEy) > 55 * 128)
			{
				continue;
			}
			double gr = ground(wv, e.x, e.y);
			int[] p = toScreen(e.x, e.y, gr - e.height - 26);
			if (p == null)
			{
				continue;
			}
			if (e.kind.boss)
			{
				drawAura(g, wv, e, gr);
			}
			int bw = e.kind.boss ? 110 : 50;
			int bx = p[0] - bw / 2;
			g.setColor(new Color(15, 0, 20, 210));
			g.fillRect(bx - 2, p[1] - 2, bw + 4, 11);
			g.setColor(new Color(70, 0, 45));
			g.fillRect(bx, p[1], bw, 7);
			g.setColor(e.kind.boss ? new Color(255, 40, 40) : new Color(255, 40, 200));
			g.fillRect(bx, p[1], (int) (bw * Math.max(0, e.hp) / (double) Math.max(1, e.maxHp)), 7);
			g.setColor(new Color(255, 230, 120));
			g.drawRect(bx - 2, p[1] - 2, bw + 3, 10);
			if (e.kind.boss)
			{
				g.setFont(base.deriveFont(Font.BOLD, 12f));
				centeredText(g, e.kind.name, p[0], p[1] - 8, new Color(255, 120, 120));
			}
			if (e.bloodT > 0 && settings.blood)
			{
				int[] b = toScreen(e.x, e.y, gr - e.height * 0.55);
				if (b != null)
				{
					int alpha = (int) (180 * Math.min(1, e.bloodT / 1.2));
					g.setColor(new Color(140, 0, 0, alpha));
					for (int i = 0; i < 7; i++)
					{
						int ox = ((e.seed >> (i * 5)) & 31) - 15;
						int oy = ((e.seed >> (i * 7 + 3)) & 23) - 11;
						int rr = 3 + ((e.seed >> (i * 3)) & 3);
						g.fillOval(b[0] + ox, b[1] + oy, rr, rr);
					}
				}
			}
		}
		g.setFont(base);
	}

	private void drawAura(Graphics2D g, WorldView wv, Enemy e, double gr)
	{
		Polygon poly = new Polygon();
		for (int i = 0; i < 20; i++)
		{
			double a = 2 * Math.PI * i / 20;
			int[] p = toScreen(e.x + Math.cos(a) * 105, e.y + Math.sin(a) * 105, gr + 2);
			if (p == null)
			{
				return;
			}
			poly.addPoint(p[0], p[1]);
		}
		g.setColor(new Color(170, 0, 0, 70));
		g.fillPolygon(poly);
		g.setColor(new Color(255, 40, 40, 150));
		g.setStroke(new BasicStroke(2));
		g.drawPolygon(poly);
		g.setStroke(new BasicStroke(1));
	}

	private void drawStations(Graphics2D g, WorldView wv)
	{
		Font base = g.getFont();
		for (Station s : stations)
		{
			double dist = Math.hypot(s.x - lastEx, s.y - lastEy);
			if (dist > 34 * 128)
			{
				continue;
			}
			int[] p = toScreen(s.x, s.y, s.h - 70 - Math.sin(s.pulse * 2) * 4);
			if (p == null)
			{
				continue;
			}
			Color c;
			String extra;
			if (s.type == 2)
			{
				c = points >= 1000 ? new Color(120, 230, 120) : new Color(255, 140, 120);
				extra = "1000";
			}
			else if (s.type == 1)
			{
				c = perkOwned[s.perk] ? new Color(130, 130, 140)
					: points >= s.cost ? PERK_COLORS[s.perk] : new Color(255, 120, 120);
				extra = perkOwned[s.perk] ? "OWNED" : String.valueOf(s.cost);
			}
			else
			{
				Gun gun = guns[s.gun];
				c = owned[s.gun] ? new Color(150, 220, 150)
					: points >= gun.cost ? new Color(255, 220, 100) : new Color(255, 120, 120);
				extra = owned[s.gun] ? "OWNED" : String.valueOf(gun.cost);
			}
			g.setFont(base.deriveFont(Font.BOLD, 12f));
			centeredText(g, s.name, p[0], p[1] - 15, c);
			g.setFont(base.deriveFont(Font.PLAIN, 11f));
			centeredText(g, extra, p[0], p[1], new Color(230, 230, 230));
			if (s.model == null)
			{
				g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 180));
				Polygon d = new Polygon();
				d.addPoint(p[0], p[1] + 8);
				d.addPoint(p[0] + 7, p[1] + 18);
				d.addPoint(p[0], p[1] + 28);
				d.addPoint(p[0] - 7, p[1] + 18);
				g.fillPolygon(d);
			}
		}
		g.setFont(base);
	}

	private void drawPowerups(Graphics2D g, WorldView wv)
	{
		Font base = g.getFont();
		for (Powerup p : powerups)
		{
			double gr = ground(wv, p.x, p.y);
			int[] s = toScreen(p.x, p.y, gr - 110 - Math.sin(time * 3 + p.t) * 10);
			if (s == null)
			{
				continue;
			}
			PowerupType t = POWERUPS[p.type];
			g.setColor(new Color(t.color.getRed(), t.color.getGreen(), t.color.getBlue(), 60));
			int r = 20;
			g.fillOval(s[0] - r, s[1] - r + 14, 2 * r, r);
			g.setColor(t.color);
			g.setStroke(new BasicStroke(2));
			g.drawOval(s[0] - r, s[1] - r + 14, 2 * r, r);
			g.setStroke(new BasicStroke(1));
			g.setFont(base.deriveFont(Font.BOLD, 13f));
			centeredText(g, t.name, s[0], s[1], t.color);
			g.setFont(base.deriveFont(Font.PLAIN, 10f));
			centeredText(g, (int) Math.ceil(p.t) + "s", s[0], s[1] + 13, new Color(220, 220, 220));
		}
		g.setFont(base);
	}

	private void drawHoles(Graphics2D g, WorldView wv)
	{
		for (Hole h : holes)
		{
			double dist = Math.hypot(h.x - lastEx, h.y - lastEy);
			if (dist > 45 * 128)
			{
				continue;
			}
			int[] p = toScreen(h.x, h.y, h.h);
			if (p == null)
			{
				continue;
			}
			int r = (int) Math.max(1, Math.min(22, h.size * 420 / Math.max(140, dist)));
			int alpha = (int) (255 * Math.min(1, h.life / 2.5));
			if (h.blood)
			{
				g.setColor(new Color(120, 0, 0, Math.min(alpha, 170)));
			}
			else
			{
				g.setColor(new Color(12, 10, 8, alpha));
			}
			if (h.wall)
			{
				g.fillOval(p[0] - r / 2, p[1] - r / 2, r, r);
			}
			else
			{
				g.fillOval(p[0] - r, p[1] - r / 3, 2 * r, Math.max(2, r * 2 / 3));
			}
		}
	}

	private void drawParticles(Graphics2D g, WorldView wv)
	{
		for (Particle p : particles)
		{
			double dist = Math.hypot(p.x - lastEx, p.y - lastEy);
			if (dist > 45 * 128)
			{
				continue;
			}
			int[] s = toScreen(p.x, p.y, p.h);
			if (s == null)
			{
				continue;
			}
			int r = (int) Math.max(1, Math.min(7, p.size * 420 / Math.max(120, dist)));
			int alpha = (int) (255 * Math.max(0, Math.min(1, p.life / Math.max(0.01, p.maxLife))));
			g.setColor(new Color(p.color.getRed(), p.color.getGreen(), p.color.getBlue(), alpha));
			g.fillOval(s[0] - r / 2, s[1] - r / 2, r, r);
		}
	}

	private void drawTracers(Graphics2D g, WorldView wv)
	{
		for (Tracer t : tracers)
		{
			int[] a = toScreen(t.x0, t.y0, t.h0);
			int[] b = toScreen(t.x1, t.y1, t.h1);
			if (a == null || b == null)
			{
				continue;
			}
			int alpha = (int) (220 * Math.min(1, t.t / (t.plasma ? 0.16 : 0.09)));
			if (t.plasma)
			{
				g.setStroke(new BasicStroke(11, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(new Color(t.color.getRed(), t.color.getGreen(), t.color.getBlue(), alpha / 7));
				g.drawLine(a[0], a[1], b[0], b[1]);
				g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(new Color(t.color.getRed(), t.color.getGreen(), t.color.getBlue(), alpha / 3));
				g.drawLine(a[0], a[1], b[0], b[1]);
				g.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(new Color(235, 255, 220, alpha));
				g.drawLine(a[0], a[1], b[0], b[1]);
				g.fillOval(b[0] - 3, b[1] - 3, 6, 6);
			}
			else
			{
				g.setStroke(new BasicStroke(2));
				g.setColor(new Color(t.color.getRed(), t.color.getGreen(), t.color.getBlue(), alpha));
				g.drawLine(a[0], a[1], b[0], b[1]);
			}
		}
		g.setStroke(new BasicStroke(1));
	}

	private void drawBlasts(Graphics2D g, WorldView wv)
	{
		for (Blast b : blasts)
		{
			int[] p = toScreen(b.x, b.y, b.h);
			if (p == null)
			{
				continue;
			}
			double dist = Math.hypot(b.x - lastEx, b.y - lastEy);
			double prog = 1 - Math.max(0, Math.min(1, b.t / b.maxT));
			double maxR = b.radius * 460.0 / Math.max(120, dist);
			double r = maxR * (0.18 + 0.82 * prog);
			int alpha = (int) (230 * (1 - prog));
			Color c = b.color == null ? new Color(120, 255, 100) : b.color;
			g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, alpha / 5)));
			g.fillOval((int) (p[0] - r * 1.8), (int) (p[1] - r * 1.8), (int) (r * 3.6), (int) (r * 3.6));
			g.setStroke(new BasicStroke((float) (2 + 4 * (1 - prog))));
			g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, alpha)));
			g.drawOval((int) (p[0] - r), (int) (p[1] - r), (int) (r * 2), (int) (r * 2));
			g.setColor(new Color(225, 255, 190, Math.max(0, alpha)));
			g.fillOval((int) (p[0] - r * 0.22), (int) (p[1] - r * 0.22), (int) (r * 0.44), (int) (r * 0.44));
			for (int i = 0; i < 12; i++)
			{
				double a = i * Math.PI / 6 + prog * 0.7;
				double rr = r * (0.65 + 0.45 * ((i * 37) % 10) / 10.0);
				g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, alpha / 2)));
				g.drawLine(p[0], p[1], (int) (p[0] + Math.cos(a) * rr), (int) (p[1] + Math.sin(a) * rr));
			}
		}
		g.setStroke(new BasicStroke(1));
	}

	private void drawPopups(Graphics2D g, WorldView wv)
	{
		Font base = g.getFont();
		for (Popup p : popups)
		{
			int[] s = toScreen(p.x, p.y, p.h);
			if (s == null)
			{
				continue;
			}
			int alpha = (int) (255 * Math.min(1, p.t / 0.4));
			g.setFont(base.deriveFont(Font.BOLD, 15f));
			centeredText(g, p.text, s[0], s[1], new Color(p.color.getRed(), p.color.getGreen(), p.color.getBlue(), alpha));
		}
		g.setFont(base);
	}

	private static final int[][] SLOT = {{0, 0}, {0, -22}, {-16, -11}, {16, -11}};

	private void drawSplats(Graphics2D g, WorldView wv)
	{
		for (Splat sp : splats)
		{
			double x, y, h;
			if (sp.enemy != null)
			{
				Enemy e = sp.enemy;
				x = e.x;
				y = e.y;
				h = ground(wv, x, y) - e.height / 2.0;
			}
			else
			{
				LocalPoint lp = sp.actor.getLocalLocation();
				if (lp == null || sp.actor.getWorldView() != wv)
				{
					continue;
				}
				x = lp.getX() + rBaseX;
				y = lp.getY() + rBaseY;
				h = Perspective.getTileHeight(client, lp, wv.getPlane()) - sp.actor.getLogicalHeight() / 2f;
			}
			int[] p = toScreen(x, y, h);
			if (p != null)
			{
				drawSplat(g, sp, p[0], p[1]);
			}
		}
	}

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

	private void centeredText(Graphics2D g, String s, int x, int y, Color c)
	{
		int w = g.getFontMetrics().stringWidth(s);
		g.setColor(new Color(0, 0, 0, 180));
		g.drawString(s, x - w / 2 + 1, y + 1);
		g.setColor(c);
		g.drawString(s, x - w / 2, y);
	}

	// ---- drawing: HUD ----

	private static final Color GOLD = new Color(255, 215, 70);
	private static final Color HUD_RED = new Color(220, 45, 45);
	private static final Color HUD_GREEN = new Color(80, 220, 100);

	private void drawHud(Graphics2D g, int ox, int oy, int vw, int vh)
	{
		Font base = g.getFont();
		float u = Math.max(0.75f, Math.min(1.5f, vh / 720f));
		int cx = ox + vw / 2, cy = oy + vh / 2;

		// Crosshair. ADS uses the sights, so fade the hip-fire crosshair away.
		int gap = 4 + (int) (recoil * 10);
		int crossAlpha = (int) (220 * (1 - 0.88 * aimT));
		g.setStroke(new BasicStroke(2));
		if (aimT < 0.75)
		{
			g.setColor(new Color(255, 255, 255, Math.max(0, crossAlpha)));
			g.drawLine(cx - gap - 7, cy, cx - gap, cy);
			g.drawLine(cx + gap, cy, cx + gap + 7, cy);
			g.drawLine(cx, cy - gap - 7, cx, cy - gap);
			g.drawLine(cx, cy + gap, cx, cy + gap + 7);
		}
		g.setColor(new Color(255, 255, 255, Math.max(0, crossAlpha)));
		g.fillOval(cx - 1, cy - 1, 2, 2);
		if (hitMark > 0)
		{
			g.setColor(headMark ? new Color(255, 60, 60) : Color.WHITE);
			g.drawLine(cx - 12, cy - 12, cx - 6, cy - 6);
			g.drawLine(cx + 12, cy - 12, cx + 6, cy - 6);
			g.drawLine(cx - 12, cy + 12, cx - 6, cy + 6);
			g.drawLine(cx + 12, cy + 12, cx + 6, cy + 6);
		}
		if (pickupFlash > 0 && pickupText != null)
		{
			int alpha = (int) (255 * Math.min(1, pickupFlash));
			g.setFont(base.deriveFont(Font.BOLD, 22f * u));
			centeredText(g, pickupText, cx, cy + (int) (66 * u),
				new Color(pickupColor.getRed(), pickupColor.getGreen(), pickupColor.getBlue(), Math.max(0, alpha)));
			g.setFont(base);
		}
		g.setStroke(new BasicStroke(1));

		if (hurt > 0)
		{
			int a = (int) (hurt / 0.45 * 130);
			g.setColor(new Color(190, 0, 0, a));
			int t = (int) (30 * u);
			g.fillRect(ox, oy, vw, t);
			g.fillRect(ox, oy + vh - t, vw, t);
			g.fillRect(ox, oy + t, t, vh - 2 * t);
			g.fillRect(ox + vw - t, oy + t, t, vh - 2 * t);
		}
		else if (health < maxHealth * 0.3)
		{
			int a = (int) (40 + 30 * Math.sin(time * 6));
			g.setColor(new Color(170, 0, 0, Math.max(0, a)));
			int t = (int) (14 * u);
			g.fillRect(ox, oy, vw, t);
			g.fillRect(ox, oy + vh - t, vw, t);
		}

		// Round banner.
		String roundText;
		if (roundActive)
		{
			roundText = (bossRound ? "BOSS ROUND " : "ROUND ") + round;
		}
		else if (round == 0)
		{
			roundText = "GET READY";
		}
		else
		{
			roundText = "ROUND " + (round + 1) + " IN " + (int) Math.ceil(Math.max(0, roundBreak));
		}
		g.setFont(base.deriveFont(Font.BOLD, 25f * u));
		centeredText(g, roundText, cx, oy + (int) (34 * u), bossRound ? new Color(255, 90, 90) : GOLD);
		g.setFont(base.deriveFont(Font.PLAIN, 13f * u));
		String sub = roundActive
			? (bossRound ? "KILL THE BOSS" : "ZOMBIES LEFT: " + (toSpawn - spawned + aliveCount()))
			: (round == 0 ? "THE HORDE IS COMING" : "ROUND CLEARED");
		centeredText(g, sub, cx, oy + (int) (52 * u), new Color(225, 225, 225));

		// Boss health.
		double bhp = 0, bmax = 0;
		String bossName = null;
		for (Enemy e : enemies)
		{
			if (e.dyingT < 0 && e.kind.boss)
			{
				bhp += Math.max(0, e.hp);
				bmax += e.maxHp;
				bossName = e.kind.name;
			}
		}
		if (bmax > 0)
		{
			int bw = (int) Math.min(vw * 0.56, 460 * u);
			int bx = cx - bw / 2, by = oy + (int) (66 * u);
			g.setColor(new Color(10, 0, 0, 220));
			g.fillRect(bx - 3, by - 3, bw + 6, (int) (17 * u));
			g.setColor(new Color(80, 0, 0));
			g.fillRect(bx, by, bw, (int) (11 * u));
			g.setColor(new Color(255, 40, 40));
			g.fillRect(bx, by, (int) (bw * Math.max(0, bhp) / bmax), (int) (11 * u));
			g.setColor(new Color(255, 170, 100));
			g.drawRect(bx - 3, by - 3, bw + 5, (int) (16 * u));
			g.setFont(base.deriveFont(Font.BOLD, 11f * u));
			centeredText(g, bossName == null ? "BOSS" : bossName.toUpperCase(), cx, by - (int) (6 * u),
				new Color(255, 180, 180));
		}

		// Points and stats.
		g.setFont(base.deriveFont(Font.BOLD, 22f * u));
		int px = ox + (int) (20 * u), py = oy + (int) (36 * u);
		g.setColor(GOLD);
		g.fillOval(px, py - (int) (16 * u), (int) (13 * u), (int) (13 * u));
		g.setColor(new Color(150, 100, 0));
		g.drawOval(px, py - (int) (16 * u), (int) (13 * u), (int) (13 * u));
		text(g, String.valueOf(points), px + (int) (20 * u), py, GOLD);
		g.setFont(base.deriveFont(Font.PLAIN, 10f * u));
		text(g, "POINTS", px, py + (int) (13 * u), new Color(220, 220, 220));

		g.setFont(base.deriveFont(Font.PLAIN, 11f * u));
		rightText(g, "KILLS " + kills + "   BEST ROUND " + Math.max(bestRound, round),
			ox + vw - (int) (18 * u), oy + (int) (26 * u), new Color(230, 230, 230));
		int ty = oy + (int) (44 * u);
		if (instaKill > 0)
		{
			rightText(g, "INSTA-KILL " + (int) Math.ceil(instaKill) + "s",
				ox + vw - (int) (18 * u), ty, new Color(255, 100, 100));
			ty += (int) (16 * u);
		}
		if (doublePoints > 0)
		{
			rightText(g, "2X POINTS " + (int) Math.ceil(doublePoints) + "s",
				ox + vw - (int) (18 * u), ty, new Color(255, 230, 90));
		}

		// Health and perks.
		int bw = (int) (210 * u), bh = (int) (15 * u);
		int bx = ox + (int) (20 * u), by = oy + vh - (int) (54 * u);
		int chipY = by - (int) (24 * u);
		int chipX = bx;
		for (int p = 0; p < PERK_NAMES.length; p++)
		{
			if (!perkOwned[p])
			{
				continue;
			}
			String label = p == 0 ? "JUG" : p == 1 ? "SPD" : p == 2 ? "2X" : "QR" + (revives > 0 ? " x" + revives : "");
			g.setFont(base.deriveFont(Font.BOLD, 9f * u));
			int cw = g.getFontMetrics().stringWidth(label) + (int) (10 * u);
			g.setColor(new Color(0, 0, 0, 150));
			g.fillRect(chipX - 2, chipY - (int) (11 * u), cw + 4, (int) (14 * u));
			g.setColor(PERK_COLORS[p]);
			g.fillRect(chipX, chipY - (int) (9 * u), cw, (int) (10 * u));
			g.setColor(new Color(15, 15, 15));
			g.drawString(label, chipX + (int) (5 * u), chipY - (int) (1 * u));
			chipX += cw + (int) (6 * u);
		}
		g.setColor(new Color(0, 0, 0, 180));
		g.fillRect(bx - 2, by - 2, bw + 4, bh + 4);
		g.setColor(new Color(60, 0, 0));
		g.fillRect(bx, by, bw, bh);
		g.setColor(health > maxHealth * 0.3 ? HUD_GREEN : HUD_RED);
		g.fillRect(bx, by, (int) (bw * Math.max(0, health) / (double) Math.max(1, maxHealth)), bh);
		g.setColor(new Color(255, 255, 255, 200));
		g.drawRect(bx, by, bw, bh);
		g.setFont(base.deriveFont(Font.BOLD, 12f * u));
		text(g, "HP " + Math.max(0, health) + " / " + maxHealth, bx + (int) (3 * u), by + bh - (int) (3 * u),
			Color.WHITE);

		// Ammo and weapon.
		Gun gn = guns[gun];
		String gunName = (pap[gun] ? "PACKED " : "") + gn.name;
		String ammoText = settings.mode == MODE_SANDBOX ? "\u221e"
			: reloadT > 0 ? "RELOADING" : ammo[gun] + " / " + gn.mag;
		int ax = ox + vw - (int) (20 * u);
		g.setFont(base.deriveFont(Font.BOLD, 24f * u));
		rightText(g, ammoText, ax, oy + vh - (int) (44 * u),
			reloadT > 0 ? new Color(255, 180, 80) : (ammo[gun] == 0 ? HUD_RED : Color.WHITE));
		g.setFont(base.deriveFont(Font.BOLD, 13f * u));
		rightText(g, gunName.toUpperCase(), ax, oy + vh - (int) (62 * u),
			pap[gun] ? new Color(255, 160, 50) : new Color(225, 225, 225));
		if (reloadT > 0)
		{
			int rw = (int) (140 * u), rx = ax - rw, ry = oy + vh - (int) (30 * u);
			g.setColor(new Color(0, 0, 0, 170));
			g.fillRect(rx - 1, ry - 1, rw + 2, (int) (7 * u));
			g.setColor(new Color(255, 170, 50));
			g.fillRect(rx, ry, (int) (rw * (1 - reloadT / Math.max(0.01, gn.reload * (speedCola ? 0.55 : 1)))), (int) (5 * u));
		}

		// Interaction prompt.
		String pr = prompt();
		if (pr != null)
		{
			g.setFont(base.deriveFont(Font.BOLD, 15f * u));
			centeredText(g, pr, cx, oy + vh - (int) (104 * u), new Color(255, 240, 160));
		}

		// Controls hint at the very bottom.
		g.setFont(base.deriveFont(Font.PLAIN, 10f * u));
		centeredText(g, "WASD move   SHIFT run   SPACE jump   CLICK fire   RIGHT MOUSE aim   R reload   E buy   1-7 / WHEEL weapons   BACKTICK pause",
			cx, oy + vh - (int) (8 * u), new Color(220, 220, 220, 170));

		g.setFont(base);
		drawPartyScoreboard(g, ox, oy, vw, vh, u);
		ViewModelRenderer.draw(g, ox, oy, vw, vh, gn, aimT, bobT, switchT, reloadT,
			recoil, flash, rayBlast, pap[gun], rnd);
	}

	private void drawPartyScoreboard(Graphics2D g, int ox, int oy, int vw, int vh, float u)
	{
		if (multiplayer == null || !multiplayer.isActive())
		{
			return;
		}
		java.util.List<FpsMultiplayer.Status> statuses = multiplayer.statuses();
		int x = ox + (int) (18 * u);
		int y = oy + (int) (70 * u);
		int w = (int) (215 * u);
		int rowH = (int) (16 * u);
		int h = (int) (24 * u) + Math.max(1, statuses.size()) * rowH;
		g.setColor(new Color(5, 5, 8, 180));
		g.fillRect(x, y, w, h);
		g.setColor(new Color(120, 30, 30, 200));
		g.drawRect(x, y, w, h);
		g.setFont(g.getFont().deriveFont(Font.BOLD, 11f * u));
		g.setColor(new Color(255, 210, 90));
		g.drawString("PARTY CO-OP", x + 7, y + (int) (15 * u));
		g.setFont(g.getFont().deriveFont(Font.PLAIN, 10f * u));
		int ry = y + (int) (30 * u);
		if (statuses.isEmpty())
		{
			g.setColor(new Color(210, 210, 220));
			g.drawString(multiplayer.waitingForHost() ? "waiting for host..." : "no party members", x + 7, ry);
			return;
		}
		for (FpsMultiplayer.Status status : statuses)
		{
			String name = status.name == null ? "Player" : status.name;
			if (name.length() > 14)
			{
				name = name.substring(0, 13) + ".";
			}
			g.setColor(status.host ? new Color(255, 210, 90) : new Color(225, 225, 230));
			g.drawString(name, x + 7, ry);
			g.setColor(new Color(185, 190, 200));
			String score = "R" + status.round + "  " + status.score;
			int sw = g.getFontMetrics().stringWidth(score);
			g.drawString(score, x + w - 8 - sw, ry);
			ry += rowH;
		}
	}

	private static void text(Graphics2D g, String s, int x, int y, Color c)
	{
		g.setColor(new Color(0, 0, 0, 190));
		g.drawString(s, x + 1, y + 1);
		g.setColor(c);
		g.drawString(s, x, y);
	}

	private static void rightText(Graphics2D g, String s, int x, int y, Color c)
	{
		int w = g.getFontMetrics().stringWidth(s);
		text(g, s, x - w, y, c);
	}
}
