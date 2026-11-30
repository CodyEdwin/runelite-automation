package net.runelite.fpsmode;

import com.google.inject.Provides;
import java.awt.AWTException;
import java.awt.Canvas;
import java.awt.Cursor;
import java.awt.Point;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.net.URI;
import javax.inject.Inject;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Renderable;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.input.MouseWheelListener;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * First-person mode. The game's camera is never put into another mode: the GPU plugin is just told
 * to draw the scene from our eye while the mode is on. Off means every call passes through untouched
 * and the camera's yaw/pitch from before are put back.
 */
@PluginDescriptor(
	name = "FPS Mode",
	description = "Backtick toggles first-person mode: WASD move with collision, Shift run, Space jump, mouse looks. Needs the GPU plugin.",
	tags = {"fps", "first person", "camera", "explore", "shooter"}
)
public class FpsModePlugin extends Plugin implements KeyListener
{
	private static final Logger log = LoggerFactory.getLogger(FpsModePlugin.class);

	private static final double EYE = 190;        // eye height above the ground, local units
	private static final double RADIUS = 24;      // body radius for collision
	private static final double WALK = 420, RUN = 850; // local units per second (a tile is 128)
	private static final double GRAVITY = 2600, JUMP = 720;
	private static final double FUEL = 15, THRUST = 4200, MAX_RISE = 900, MAX_AIR = 2500, REFUEL = 3;
	private static final double WALL = 260;       // above this you fly over walls and objects
	private static final double MAX_PITCH = Math.toRadians(85);
	private static final double KEY_TURN = 2.4;   // radians per second for arrow keys
	private static final double UNITS = 2048 / (2 * Math.PI);
	private static final String ANDROID_INPUT = "com.github.caciocavallosilano.cacio.ctc.CTCAndroidInput";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private KeyManager keyManager;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private RenderCallbackManager renderCallbackManager;

	@Inject
	private FpsModeConfig config;

	@Inject
	private net.runelite.client.ui.overlay.OverlayManager overlayManager;

	@Inject
	private net.runelite.client.plugins.PluginManager pluginManager;

	private final FuelOverlay fuelOverlay = new FuelOverlay();
	private ShooterGame game;
	private volatile boolean mouseFire;
	private volatile float[] eyeCam;
	private Method lockedButtons;
	private final java.util.List<net.runelite.client.ui.overlay.Overlay> hiddenOverlays = new java.util.ArrayList<>();
	private int baseGpuFlags = -1;

	private volatile boolean active;
	private volatile boolean fwd, back, left, right, run, jump, turnL, turnR, lookU, lookD;

	// Client thread only.
	private FpsCallbacks hook;
	private double wx, wy;       // eye position in world units (tile * 128), survives region loads
	private double eyeHeight;    // game height of the eye (negative is up)
	private double air, vz;      // jump: height above ground and vertical speed
	private boolean jetpack, jumpHeld;
	private volatile double fuel = FUEL;
	private int lockCheck;
	private double yaw, pitch;   // radians, as the GPU plugin uses them; pitch > 0 looks down
	private boolean seeded, radians, heightIsY;
	private int yawSign = 1;
	private int savedYaw, savedPitch;
	private long lastNanos;

	// Mouse motion from the AWT thread.
	private int mouseDx, mouseDy;
	private int lastX = Integer.MIN_VALUE, lastY;

	// Mouse lock: Android pointer capture through the app, or a hidden cursor + Robot recentering.
	private Method takeDelta, isLocked;
	private boolean androidLock;
	private Robot robot;
	private Cursor savedCursor;
	private Point center;

	private final RenderCallback hideSelf = new RenderCallback()
	{
		@Override
		public boolean addEntity(Renderable renderable, boolean ui)
		{
			// In FPS mode the game's own hitsplats/health bars/overhead text (ui pass) sit at the
			// regular camera's spots: hide them, ShooterGame redraws hitsplats and health bars.
			return !active || (!ui && renderable != client.getLocalPlayer());
		}
	};

	private final MouseAdapter mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			return swallow(e);
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			return swallow(e);
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			return swallow(e);
		}

		@Override
		public MouseEvent mouseMoved(MouseEvent e)
		{
			if (active && robot != null && center != null)
			{
				Point c = client.getCanvas().getLocationOnScreen();
				int dx = e.getXOnScreen() - (c.x + center.x), dy = e.getYOnScreen() - (c.y + center.y);
				if (dx != 0 || dy != 0)
				{
					addLook(dx, dy);
					robot.mouseMove(c.x + center.x, c.y + center.y);
				}
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseDragged(MouseEvent e)
		{
			if (!active)
			{
				return e;
			}
			// Dragging (a finger in Touch Mode, or any button) looks around when the mouse is not locked.
			if (lastX != Integer.MIN_VALUE)
			{
				addLook(e.getX() - lastX, e.getY() - lastY);
			}
			lastX = e.getX();
			lastY = e.getY();
			e.consume();
			return e;
		}
	};

	private final MouseWheelListener wheel = e ->
	{
		if (active)
		{
			int n = game.guns.length, d = e.getWheelRotation() > 0 ? 1 : -1;
			clientThread.invokeLater(() -> game.selectGun((game.gun + d + n) % n));
			e.consume();
		}
		return e;
	};

	@Provides
	FpsModeConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(FpsModeConfig.class);
	}

	@Override
	protected void startUp()
	{
		try
		{
			Class<?> input = Class.forName(ANDROID_INPUT, false, ClassLoader.getSystemClassLoader());
			takeDelta = input.getMethod("takePointerDelta");
			isLocked = input.getMethod("isPointerLocked");
			lockedButtons = input.getMethod("pointerButtons");
		}
		catch (ReflectiveOperationException | LinkageError e)
		{
			takeDelta = null; // desktop, or an app without the pointer lock
		}
		game = new ShooterGame(client);
		keyManager.registerKeyListener(this);
		mouseManager.registerMouseListener(mouse);
		mouseManager.registerMouseWheelListener(wheel);
		renderCallbackManager.register(hideSelf);
		overlayManager.add(fuelOverlay);
	}

	@Override
	protected void shutDown()
	{
		keyManager.unregisterKeyListener(this);
		mouseManager.unregisterMouseListener(mouse);
		mouseManager.unregisterMouseWheelListener(wheel);
		renderCallbackManager.unregister(hideSelf);
		overlayManager.remove(fuelOverlay);
		clientThread.invokeLater(() -> disable(null));
	}

	private MouseEvent swallow(MouseEvent e)
	{
		if (active)
		{
			if (e.getButton() == MouseEvent.BUTTON1 && e.getID() != MouseEvent.MOUSE_CLICKED)
			{
				mouseFire = e.getID() == MouseEvent.MOUSE_PRESSED;
			}
			lastX = Integer.MIN_VALUE;
			e.consume();
		}
		return e;
	}

	private synchronized void addLook(int dx, int dy)
	{
		mouseDx += dx;
		mouseDy += dy;
	}

	private synchronized long takeLook()
	{
		long packed = ((long) mouseDx << 32) | (mouseDy & 0xFFFFFFFFL);
		mouseDx = 0;
		mouseDy = 0;
		return packed;
	}

	private void toggle()
	{
		if (active)
		{
			disable("FPS mode off.");
		}
		else
		{
			enable();
		}
	}

	private void enable()
	{
		if (client.getGameState() != GameState.LOGGED_IN || client.getLocalPlayer() == null)
		{
			return;
		}
		DrawCallbacks inner = client.getDrawCallbacks();
		if (inner == null)
		{
			message("FPS mode needs the GPU plugin. Turn GPU on, then press backtick.");
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint lp = client.getLocalPlayer().getLocalLocation();
		wx = wv.getBaseX() * 128.0 + lp.getX();
		wy = wv.getBaseY() * 128.0 + lp.getY();
		air = vz = 0;
		jetpack = jumpHeld = false;
		fuel = FUEL;
		pitch = 0;
		seeded = false;
		savedYaw = client.getCameraYawTarget();
		savedPitch = client.getCameraPitchTarget();
		fwd = back = left = right = run = jump = turnL = turnR = lookU = lookD = false;
		takeLook();
		lastX = Integer.MIN_VALUE;
		lastNanos = System.nanoTime();
		updateEye(wv);
		hook = new FpsCallbacks(inner, this::applyEye);
		client.setDrawCallbacks(hook);
		baseGpuFlags = gpuFlags(inner);
		if (baseGpuFlags != -1)
		{
			client.setGpuFlags(baseGpuFlags | DrawCallbacks.ZBUF_ZONE_FRUSTUM_CHECK);
		}
		hideOverlays();
		mouseFire = false;
		game.start();
		active = true;
		lockMouse(config.lockMouse());
		lockCheck = androidLock ? 60 : 0;
		message("FPS mode on: WASD move, Shift run, Space jump (again in the air: jetpack), mouse looks, click shoots, 1-4 or wheel switch guns, R reloads. Backtick or Esc to leave.");
		log.info("FPS mode on");
	}

	private void disable(String why)
	{
		if (hook == null)
		{
			return;
		}
		active = false;
		game.stop();
		eyeCam = null;
		if (client.getDrawCallbacks() == hook)
		{
			client.setDrawCallbacks(hook.gpu);
		}
		hook = null;
		if (baseGpuFlags != -1)
		{
			client.setGpuFlags(baseGpuFlags);
			baseGpuFlags = -1;
		}
		showOverlays();
		lockMouse(false);
		if (seeded)
		{
			client.setCameraYawTarget(savedYaw);
			client.setCameraPitchTarget(savedPitch);
		}
		if (why != null)
		{
			message(why);
		}
		log.info("FPS mode off");
	}

	// Scene overlays are drawn from the regular camera, so they'd float in the wrong place.
	private void hideOverlays()
	{
		hiddenOverlays.clear();
		overlayManager.removeIf(o ->
		{
			net.runelite.client.ui.overlay.OverlayLayer l = o.getLayer();
			if (o != fuelOverlay && (l == net.runelite.client.ui.overlay.OverlayLayer.ABOVE_SCENE
				|| l == net.runelite.client.ui.overlay.OverlayLayer.UNDER_WIDGETS))
			{
				hiddenOverlays.add(o);
				return true;
			}
			return false;
		});
	}

	private void showOverlays()
	{
		for (net.runelite.client.ui.overlay.Overlay o : hiddenOverlays)
		{
			Plugin owner = o.getPlugin();
			if (owner == null || pluginManager.isPluginEnabled(owner))
			{
				overlayManager.add(o);
			}
		}
		hiddenOverlays.clear();
	}

	// Rebuilds the GPU plugin's flags so the client can be told to ask us which zones to draw.
	private static int gpuFlags(Object cb)
	{
		for (int i = 0; i < 8 && cb != null; i++)
		{
			if (cb instanceof net.runelite.client.plugins.gpu.GpuPlugin)
			{
				try
				{
					java.lang.reflect.Field f = cb.getClass().getDeclaredField("config");
					f.setAccessible(true);
					net.runelite.client.plugins.gpu.GpuPluginConfig c = (net.runelite.client.plugins.gpu.GpuPluginConfig) f.get(cb);
					int threads = Math.min(Runtime.getRuntime().availableProcessors() - 1, c.numThreads());
					return DrawCallbacks.GPU
						| (c.removeVertexSnapping() ? DrawCallbacks.NO_VERTEX_SNAPPING : 0)
						| DrawCallbacks.ZBUF
						| DrawCallbacks.RENDER_THREADS(threads);
				}
				catch (ReflectiveOperationException | RuntimeException e)
				{
					log.warn("FpsMode: can't read GPU flags", e);
					return -1;
				}
			}
			Object next = null;
			try
			{
				next = cb.getClass().getMethod("inner").invoke(cb);
			}
			catch (ReflectiveOperationException | RuntimeException e)
			{
				try
				{
					java.lang.reflect.Field f = cb.getClass().getDeclaredField("gpu");
					f.setAccessible(true);
					next = f.get(cb);
				}
				catch (ReflectiveOperationException | RuntimeException e2)
				{
					// not a wrapper
				}
			}
			cb = next;
		}
		return -1;
	}

	private void lockMouse(boolean on)
	{
		if (takeDelta != null)
		{
			if (on != androidLock)
			{
				androidLock = on;
				String uri = "rlmobile://pointer-lock?on=" + (on ? 1 : 0);
				// Desktop#browse is the app's way to hear from the game; it reaches the Android side.
				new Thread(() ->
				{
					try
					{
						java.awt.Desktop.getDesktop().browse(new URI(uri));
					}
					catch (Exception e)
					{
						log.warn("FPS mode: pointer lock request failed", e);
					}
				}, "fps-pointer-lock").start();
			}
			return;
		}
		Canvas canvas = client.getCanvas();
		if (on && robot == null && !Toolkit.getDefaultToolkit().getClass().getName().contains("cacio"))
		{
			try
			{
				robot = new Robot();
			}
			catch (AWTException | SecurityException e)
			{
				return;
			}
			savedCursor = canvas.getCursor();
			canvas.setCursor(Toolkit.getDefaultToolkit().createCustomCursor(
				new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), new Point(0, 0), "fps-hidden"));
			center = new Point(canvas.getWidth() / 2, canvas.getHeight() / 2);
			Point c = canvas.getLocationOnScreen();
			robot.mouseMove(c.x + center.x, c.y + center.y);
		}
		else if (!on && robot != null)
		{
			robot = null;
			center = null;
			canvas.setCursor(savedCursor);
		}
	}

	/** Called by the draw wrapper on the client thread, just before the scene is drawn. */
	private void applyEye(float[] camera)
	{
		if (!active)
		{
			return;
		}
		if (!seeded)
		{
			// Learn the GPU plugin's conventions from the real camera instead of assuming them.
			radians = Math.abs(camera[3]) < 7;
			double realYaw = radians ? camera[4] : camera[4] / UNITS;
			double game = client.getCameraYaw() / UNITS;
			yawSign = angle(realYaw - game) <= angle(realYaw + game) ? 1 : -1;
			float h = client.getCameraFpZ();
			heightIsY = Math.abs(camera[1] - h) <= Math.abs(camera[2] - h);
			yaw = realYaw;
			seeded = true;
		}
		WorldView wv = client.getTopLevelWorldView();
		float lx = (float) (wx - wv.getBaseX() * 128.0), ly = (float) (wy - wv.getBaseY() * 128.0);
		camera[0] = lx;
		camera[heightIsY ? 1 : 2] = (float) eyeHeight;
		camera[heightIsY ? 2 : 1] = ly;
		camera[3] = (float) (radians ? pitch : pitch * UNITS);
		camera[4] = (float) (radians ? yaw : yaw * UNITS);
		eyeCam = new float[]{camera[0], camera[1], camera[2], (float) pitch, (float) yaw};
		if (hook != null)
		{
			hook.sortPitch = (int) Math.round(pitch * UNITS);
			hook.sortYaw = (int) Math.round(yawSign * yaw * UNITS) & 2047;
		}
	}

	private static double angle(double a)
	{
		a = Math.IEEEremainder(a, 2 * Math.PI);
		return Math.abs(a);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		GameState s = e.getGameState();
		if (s != GameState.LOGGED_IN && s != GameState.LOADING)
		{
			disable(null);
		}
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied e)
	{
		if (active)
		{
			game.addHitsplat(e.getActor(), e.getHitsplat());
		}
	}

	@Subscribe
	public void onBeforeRender(BeforeRender e)
	{
		if (!active)
		{
			return;
		}
		if (client.getDrawCallbacks() != hook)
		{
			hook = null; // the GPU plugin restarted or stopped and dropped our wrapper
			active = false;
			game.stop();
			eyeCam = null;
			lockMouse(false);
			message("FPS mode off: the GPU plugin changed.");
			return;
		}
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		long now = System.nanoTime();
		double dt = Math.min((now - lastNanos) / 1e9, 0.1);
		lastNanos = now;

		if (lockCheck > 0 && --lockCheck == 0)
		{
			message(androidLocked() ? "Mouse locked." : "Mouse lock failed; drag to look around.");
		}
		look(dt);
		move(dt);
		updateEye(client.getTopLevelWorldView());
		boolean trigger = mouseFire || (androidLock && (lockedButtonsDown() & 1) != 0);
		if (game.update(dt, client.getTopLevelWorldView(), wx, wy, eyeHeight, air, yaw, pitch, trigger, fwd || back || left || right))
		{
			int sc = game.score, k = game.kills;
			disable("You died! Score " + sc + ", kills " + k + ". Press backtick to play again.");
			return;
		}

		if (seeded)
		{
			// Keep the real camera facing the same way, so the game keeps the scene in front of us loaded.
			client.setCameraYawTarget((int) Math.round(yawSign * yaw * UNITS) & 2047);
			client.setCameraPitchTarget((int) Math.max(128, Math.min(383, Math.round(pitch * UNITS))));
		}
	}

	private int lockedButtonsDown()
	{
		try
		{
			return lockedButtons == null ? 0 : (int) lockedButtons.invoke(null);
		}
		catch (ReflectiveOperationException e)
		{
			return 0;
		}
	}

	private boolean androidLocked()
	{
		try
		{
			return isLocked != null && (boolean) isLocked.invoke(null);
		}
		catch (ReflectiveOperationException e)
		{
			return false;
		}
	}

	private void look(double dt)
	{
		long d = takeLook();
		int dx = (int) (d >> 32), dy = (int) d;
		if (takeDelta != null && androidLock)
		{
			try
			{
				long a = (long) takeDelta.invoke(null);
				dx += (int) (a >> 32);
				dy += (int) a;
			}
			catch (ReflectiveOperationException ignored)
			{
			}
		}
		double k = config.sensitivity() * 0.0001;
		int inv = config.invertY() ? -1 : 1;
		// Derived from the GPU view matrix: forward = (-sin yaw, cos yaw), right = (cos yaw, sin yaw),
		// so turning right lowers yaw; pitch > 0 looks down.
		yaw -= dx * k;
		pitch += dy * k * inv;
		yaw -= ((turnR ? 1 : 0) - (turnL ? 1 : 0)) * KEY_TURN * dt;
		pitch += ((lookD ? 1 : 0) - (lookU ? 1 : 0)) * KEY_TURN * dt;
		yaw = Math.IEEEremainder(yaw, 2 * Math.PI);
		pitch = Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch));
	}

	private void move(double dt)
	{
		WorldView wv = client.getTopLevelWorldView();
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		double x = wx - baseX, y = wy - baseY;
		int f = (fwd ? 1 : 0) - (back ? 1 : 0), s = (right ? 1 : 0) - (left ? 1 : 0);
		if (f != 0 || s != 0)
		{
			double fx = -Math.sin(yaw), fy = Math.cos(yaw);
			double rx = Math.cos(yaw), ry = Math.sin(yaw);
			double step = (run ? RUN : WALK) * dt / Math.hypot(f, s);
			double dx = (fx * f + rx * s) * step, dy = (fy * f + ry * s) * step;
			boolean over = air > WALL;
			if (over || canMove(wv, x, y, x + dx + Math.signum(dx) * RADIUS, y))
			{
				x += dx;
			}
			if (over || canMove(wv, x, y, x, y + dy + Math.signum(dy) * RADIUS))
			{
				y += dy;
			}
		}
		int maxX = wv.getSizeX() * Perspective.LOCAL_TILE_SIZE - 1, maxY = wv.getSizeY() * Perspective.LOCAL_TILE_SIZE - 1;
		wx = baseX + Math.max(0, Math.min(maxX, x));
		wy = baseY + Math.max(0, Math.min(maxY, y));

		boolean press = jump && !jumpHeld;
		jumpHeld = jump;
		if (press && air == 0)
		{
			vz = JUMP;
		}
		else if (press)
		{
			jetpack = fuel > 0; // second press in the air lights the jetpack
		}
		boolean thrust = jetpack && jump && fuel > 0;
		if (thrust)
		{
			fuel = Math.max(0, fuel - dt);
			vz = Math.min(MAX_RISE, vz + (THRUST - GRAVITY) * dt);
		}
		if (air > 0 || vz > 0)
		{
			vz -= thrust ? 0 : GRAVITY * dt * (jetpack && vz < 0 ? 0.35 : 1); // jetpack lit: slow glide down
			air = Math.min(MAX_AIR, Math.max(0, air + vz * dt));
			if (air == MAX_AIR && vz > 0)
			{
				vz = 0;
			}
			if (air == 0)
			{
				vz = 0;
				jetpack = false;
			}
		}
		else if (fuel < FUEL)
		{
			fuel = Math.min(FUEL, fuel + dt * FUEL / REFUEL);
		}
	}

	private void updateEye(WorldView wv)
	{
		LocalPoint lp = new LocalPoint((int) (wx - wv.getBaseX() * 128.0), (int) (wy - wv.getBaseY() * 128.0), wv);
		eyeHeight = Perspective.getTileHeight(client, lp, wv.getPlane()) - EYE - air;
	}

	/** Same rules as walking: blocked tiles and walls between tiles stop you. */
	static boolean canMove(WorldView wv, double x0, double y0, double x1, double y1)
	{
		int ax = (int) x0 >> 7, ay = (int) y0 >> 7, bx = (int) x1 >> 7, by = (int) y1 >> 7;
		if (ax == bx && ay == by)
		{
			return true;
		}
		CollisionData[] maps = wv.getCollisionMaps();
		if (maps == null || maps[wv.getPlane()] == null)
		{
			return true;
		}
		int[][] fl = maps[wv.getPlane()].getFlags();
		if (bx < 0 || by < 0 || bx >= fl.length || by >= fl[0].length || ax < 0 || ay < 0 || ax >= fl.length || ay >= fl[0].length)
		{
			return false;
		}
		int a = fl[ax][ay], b = fl[bx][by];
		if ((b & CollisionDataFlag.BLOCK_MOVEMENT_FULL) != 0)
		{
			return false;
		}
		if (bx > ax && ((a & CollisionDataFlag.BLOCK_MOVEMENT_EAST) != 0 || (b & CollisionDataFlag.BLOCK_MOVEMENT_WEST) != 0))
		{
			return false;
		}
		if (bx < ax && ((a & CollisionDataFlag.BLOCK_MOVEMENT_WEST) != 0 || (b & CollisionDataFlag.BLOCK_MOVEMENT_EAST) != 0))
		{
			return false;
		}
		if (by > ay && ((a & CollisionDataFlag.BLOCK_MOVEMENT_NORTH) != 0 || (b & CollisionDataFlag.BLOCK_MOVEMENT_SOUTH) != 0))
		{
			return false;
		}
		return !(by < ay && ((a & CollisionDataFlag.BLOCK_MOVEMENT_SOUTH) != 0 || (b & CollisionDataFlag.BLOCK_MOVEMENT_NORTH) != 0));
	}

	private final class FuelOverlay extends net.runelite.client.ui.overlay.Overlay
	{
		FuelOverlay()
		{
			setPosition(net.runelite.client.ui.overlay.OverlayPosition.DYNAMIC);
			setLayer(net.runelite.client.ui.overlay.OverlayLayer.ABOVE_WIDGETS);
		}

		@Override
		public java.awt.Dimension render(java.awt.Graphics2D g)
		{
			if (!active)
			{
				return null;
			}
			int w = client.getViewportWidth(), h = client.getViewportHeight();
			int cx = client.getViewportXOffset() + w / 2;
			game.render(g, eyeCam, heightIsY);
			double f = fuel / FUEL;
			if (f < 1 || jetpack)
			{
				int bw = 120, bx = cx - bw / 2, by = client.getViewportYOffset() + h - 30;
				g.setColor(new java.awt.Color(0, 0, 0, 150));
				g.fillRect(bx - 1, by - 1, bw + 2, 8);
				g.setColor(f > 0.25 ? new java.awt.Color(255, 160, 40) : java.awt.Color.RED);
				g.fillRect(bx, by, (int) (bw * f), 6);
				g.setColor(java.awt.Color.WHITE);
				g.drawString(String.format("Jetpack %.1fs", fuel), bx, by - 3);
			}
			return null;
		}
	}

	private void message(String text)
	{
		client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", text, null);
	}

	@Override
	public void keyTyped(KeyEvent e)
	{
		char c = e.getKeyChar();
		if (c == '`' || active && "wasdWASDrR1234 ".indexOf(c) >= 0)
		{
			e.consume();
		}
	}

	@Override
	public void keyPressed(KeyEvent e)
	{
		int code = e.getKeyCode();
		if (code == KeyEvent.VK_BACK_QUOTE && !e.isControlDown() && !e.isAltDown() && !e.isMetaDown())
		{
			e.consume();
			if (e.getWhen() != 0)
			{
				clientThread.invokeLater(this::toggle);
			}
			return;
		}
		if (!active)
		{
			return;
		}
		if (code == KeyEvent.VK_ESCAPE)
		{
			e.consume();
			clientThread.invokeLater(() -> disable("FPS mode off."));
			return;
		}
		run = e.isShiftDown();
		if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_4)
		{
			e.consume();
			int i = code - KeyEvent.VK_1;
			clientThread.invokeLater(() -> game.selectGun(i));
			return;
		}
		if (code == KeyEvent.VK_R)
		{
			e.consume();
			clientThread.invokeLater(game::reload);
			return;
		}
		if (setKey(code, true))
		{
			e.consume();
		}
	}

	@Override
	public void keyReleased(KeyEvent e)
	{
		run = e.isShiftDown();
		if (active && setKey(e.getKeyCode(), false))
		{
			e.consume();
		}
	}

	private boolean setKey(int code, boolean down)
	{
		switch (code)
		{
			case KeyEvent.VK_W: fwd = down; return true;
			case KeyEvent.VK_S: back = down; return true;
			case KeyEvent.VK_A: left = down; return true;
			case KeyEvent.VK_D: right = down; return true;
			case KeyEvent.VK_SPACE: jump = down; return true;
			case KeyEvent.VK_LEFT: turnL = down; return true;
			case KeyEvent.VK_RIGHT: turnR = down; return true;
			case KeyEvent.VK_UP: lookU = down; return true;
			case KeyEvent.VK_DOWN: lookD = down; return true;
			default: return false;
		}
	}
}
