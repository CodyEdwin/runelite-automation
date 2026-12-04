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
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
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
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.party.PartyService;
import net.runelite.client.party.WSClient;
import net.runelite.client.events.PartyChanged;
import net.runelite.client.party.events.UserJoin;
import net.runelite.client.party.events.UserPart;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * First-person mode plus a Black Ops style zombie survival game played in the real world.
 *
 * Backtick is the master switch: it pauses the game, detaches every game object and restores the
 * normal RuneScape camera, cursor, input and overlays. The game stays in memory, so pressing
 * backtick again resumes it. If the character walked away in the meantime the whole game is
 * shifted to stay around the new position. M opens the menu while paused.
 */
@PluginDescriptor(
	name = "FPS Mode",
	description = "Backtick starts/pauses a Black Ops style zombie survival game in the real world. Needs the GPU plugin.",
	tags = {"fps", "first person", "camera", "explore", "shooter", "zombie"}
)
public class FpsModePlugin extends Plugin implements KeyListener
{
	private static final Logger log = LoggerFactory.getLogger(FpsModePlugin.class);

	private static final double EYE = 190;
	private static final double RADIUS = 24;
	private static final double WALK = 420, RUN = 850;
	private static final double GRAVITY = 2600, JUMP = 720;
	private static final double FUEL = 15, THRUST = 4200, MAX_RISE = 900, MAX_AIR = 2500, REFUEL = 3;
	private static final double WALL = 260;
	private static final double MAX_PITCH = Math.toRadians(85);
	private static final double KEY_TURN = 2.4;
	private static final double UNITS = 2048 / (2 * Math.PI);
	private static final String ANDROID_INPUT = "com.github.caciocavallosilano.cacio.ctc.CTCAndroidInput";

	private enum Phase
	{
		OFF, MENU, PLAYING, PAUSED, DEAD
	}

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
	private OverlayManager overlayManager;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private PartyService partyService;

	@Inject
	private WSClient wsClient;

	@Inject
	private ConfigManager configManager;

	private final FuelOverlay fuelOverlay = new FuelOverlay();
	private ShooterGame game;
	private GameMenu menu;
	private FpsMultiplayer multiplayer;
	private LobbyScreen lobby;
	private boolean lobbyOpen;

	private volatile Phase phase = Phase.OFF;
	private Phase menuReturn = Phase.OFF;
	private volatile boolean active;
	private volatile boolean fwd, back, left, right, run, jump, turnL, turnR, lookU, lookD;

	// Client thread only.
	private FpsCallbacks hook;
	private double wx, wy;
	private double eyeHeight;
	private double air, vz;
	private boolean jetpack, jumpHeld;
	private volatile double fuel = FUEL;
	private int lockCheck;
	private double yaw, pitch;
	private boolean seeded, radians, heightIsY;
	private int yawSign = 1;
	private int savedYaw, savedPitch;
	private long lastNanos;

	// The real player's world position, so a paused game can follow the character.
	private double playerX, playerY;
	private double pausedPlayerX, pausedPlayerY;
	private double eyeOffsetX, eyeOffsetY;

	// Mouse motion from the AWT thread.
	private int mouseDx, mouseDy;
	private int lastX = Integer.MIN_VALUE, lastY;

	// Pointer lock.
	private Method takeDelta, isLocked, lockedButtons;
	private boolean androidLock;
	private Robot robot;
	private Cursor savedCursor;
	private Point center;

	private volatile boolean mouseFire, mouseAim;
	private volatile float[] eyeCam;
	private volatile long lastWheelNanos;
	private java.awt.Canvas wheelCanvas;
	private volatile boolean chatOpen;
	private final List<Overlay> hiddenOverlays = new ArrayList<>();
	private int baseGpuFlags = -1;

	private final RenderCallback hideSelf = new RenderCallback()
	{
		@Override
		public boolean addEntity(Renderable renderable, boolean ui)
		{
			// Hide the game's own UI pass (health bars and hitsplats are drawn from the normal
			// camera) and every real player. Co-op party members are shown as synced avatars at
			// their actual FPS positions instead, so the real (parked) player models never appear.
			if (!active)
			{
				return true;
			}
			return !ui && !(renderable instanceof Player);
		}
	};

	private final MouseAdapter mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			if (phase == Phase.MENU)
			{
				if (e.getButton() == MouseEvent.BUTTON1)
				{
					queueMenuClick(e);
				}
				e.consume();
				return e;
			}
			if (!active)
			{
				return e;
			}
			if (e.getButton() == MouseEvent.BUTTON1)
			{
				mouseFire = true;
			}
			// Hold RMB for iron sights / ADS. The game reads this flag on the client thread.
			if (e.getButton() == MouseEvent.BUTTON3)
			{
				mouseAim = true;
			}
			lastX = Integer.MIN_VALUE;
			e.consume();
			return e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			if (phase == Phase.MENU)
			{
				e.consume();
				return e;
			}
			if (!active)
			{
				return e;
			}
			if (e.getButton() == MouseEvent.BUTTON1)
			{
				mouseFire = false;
			}
			if (e.getButton() == MouseEvent.BUTTON3)
			{
				mouseAim = false;
			}
			e.consume();
			return e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			if (active || phase == Phase.MENU)
			{
				e.consume();
			}
			return e;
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
			else if (phase == Phase.MENU)
			{
				updateHover(e);
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseDragged(MouseEvent e)
		{
			if (active)
			{
				if (lastX != Integer.MIN_VALUE)
				{
					addLook(e.getX() - lastX, e.getY() - lastY);
				}
				lastX = e.getX();
				lastY = e.getY();
				// Keep the cursor recentered while firing too. AWT sends MOUSE_DRAGGED
				// instead of MOUSE_MOVED while a button is held, so mouseMoved alone would
				// let the cursor drift to the screen edge and stop the turn.
				if (robot != null && center != null)
				{
					Point c = client.getCanvas().getLocationOnScreen();
					robot.mouseMove(c.x + center.x, c.y + center.y);
					lastX = center.x;
					lastY = center.y;
				}
				e.consume();
			}
			else if (phase == Phase.MENU)
			{
				updateHover(e);
				e.consume();
			}
			return e;
		}
	};

	private final MouseWheelListener wheel = e ->
	{
		if (active)
		{
			wheelTurn(e.getWheelRotation());
		}
		if (active || phase == Phase.MENU)
		{
			e.consume();
		}
		return e;
	};

	// RuneLite's wheel dispatch can be swallowed by camera/other plugins. Keep a direct AWT
	// listener as well; the timestamp guard prevents a single notch cycling twice.
	private final java.awt.event.MouseWheelListener canvasWheel = e ->
	{
		if (active)
		{
			wheelTurn(e.getWheelRotation());
			e.consume();
		}
	};

	private void wheelTurn(int rotation)
	{
		if (!active || game == null || rotation == 0)
		{
			return;
		}
		long now = System.nanoTime();
		if (now - lastWheelNanos < 25_000_000L)
		{
			return;
		}
		lastWheelNanos = now;
		int dir = rotation > 0 ? 1 : -1;
		clientThread.invokeLater(() ->
		{
			if (active && game != null)
			{
				game.cycleGun(dir);
			}
		});
	}

	private void bindCanvasWheel()
	{
		java.awt.Canvas c = client.getCanvas();
		if (c == null || c == wheelCanvas)
		{
			return;
		}
		if (wheelCanvas != null)
		{
			wheelCanvas.removeMouseWheelListener(canvasWheel);
		}
		wheelCanvas = c;
		c.addMouseWheelListener(canvasWheel);
	}

	private void unbindCanvasWheel()
	{
		if (wheelCanvas != null)
		{
			wheelCanvas.removeMouseWheelListener(canvasWheel);
			wheelCanvas = null;
		}
	}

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
			takeDelta = null;
		}
		game = new ShooterGame(client);
		menu = new GameMenu(client, game);
		multiplayer = new FpsMultiplayer(client, clientThread, partyService, config);
		lobby = new LobbyScreen(client, partyService, multiplayer, new LobbyScreen.Actions()
		{
			@Override
			public void joinLobby()
			{
				if (partyService.isInParty())
				{
					return;
				}
				String passphrase = multiplayer.autoPartyCode();
				if (passphrase == null)
				{
					message("Log in before joining the world lobby.");
					return;
				}
				clientThread.invokeLater(() ->
				{
					partyService.changeParty(passphrase);
					message("Joined world " + client.getWorld()
						+ " FPS co-op lobby. No passphrase needed.");
				});
			}

			@Override
			public void leaveParty()
			{
				clientThread.invokeLater(() -> partyService.changeParty(null));
			}

			@Override
			public void ready(boolean ready)
			{
				multiplayer.sendLobbyReady(ready);
			}

			@Override
			public void start()
			{
				startCoop();
			}

			@Override
			public void close()
			{
				lobbyOpen = false;
			}
		});
		wsClient.registerMessage(FpsStateUpdate.class);
		wsClient.registerMessage(FpsDamageUpdate.class);
		wsClient.registerMessage(FpsPickupUpdate.class);
		wsClient.registerMessage(FpsPresenceUpdate.class);
		wsClient.registerMessage(FpsLobbyReadyUpdate.class);
		wsClient.registerMessage(FpsLobbyStartUpdate.class);
		wsClient.registerMessage(FpsPlayerStateUpdate.class);
		wsClient.registerMessage(FpsShotUpdate.class);
		autoConfigure();
		keyManager.registerKeyListener(this);
		mouseManager.registerMouseListener(mouse);
		mouseManager.registerMouseWheelListener(wheel);
		bindCanvasWheel();
		renderCallbackManager.register(hideSelf);
		overlayManager.add(fuelOverlay);
	}

	@Override
	protected void shutDown()
	{
		keyManager.unregisterKeyListener(this);
		mouseManager.unregisterMouseListener(mouse);
		mouseManager.unregisterMouseWheelListener(wheel);
		unbindCanvasWheel();
		renderCallbackManager.unregister(hideSelf);
		wsClient.unregisterMessage(FpsStateUpdate.class);
		wsClient.unregisterMessage(FpsDamageUpdate.class);
		wsClient.unregisterMessage(FpsPickupUpdate.class);
		wsClient.unregisterMessage(FpsPresenceUpdate.class);
		wsClient.unregisterMessage(FpsLobbyReadyUpdate.class);
		wsClient.unregisterMessage(FpsLobbyStartUpdate.class);
		wsClient.unregisterMessage(FpsPlayerStateUpdate.class);
		wsClient.unregisterMessage(FpsShotUpdate.class);
		if (multiplayer != null)
		{
			multiplayer.detach();
		}
		overlayManager.remove(fuelOverlay);
		clientThread.invokeLater(() ->
		{
			if (phase == Phase.PLAYING)
			{
				pauseGame(null);
			}
			if (game != null)
			{
				game.stop();
			}
			phase = Phase.OFF;
			active = false;
		});
	}

	private void queueMenuClick(MouseEvent e)
	{
		int mx = e.getX(), my = e.getY();
		clientThread.invokeLater(() -> handleMenuClick(mx, my));
	}

	private void updateHover(MouseEvent e)
	{
		if (lobbyOpen && lobby != null)
		{
			lobby.mouseX = e.getX();
			lobby.mouseY = e.getY();
		}
		if (menu != null)
		{
			menu.mouseX = e.getX();
			menu.mouseY = e.getY();
		}
	}

	private MouseEvent swallow(MouseEvent e)
	{
		if (active)
		{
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

	// ---- master switch ----

	private void toggle()
	{
		switch (phase)
		{
			case PLAYING:
				pauseGame("Game paused. Backtick resumes it, M opens the menu.");
				break;
			case PAUSED:
				resumeGame();
				break;
			case MENU:
				closeMenu();
				break;
			case DEAD:
				openMenu(Phase.DEAD);
				break;
			case OFF:
			default:
				openMenu(Phase.OFF);
				break;
		}
	}

	private void openMenu(Phase returnPhase)
	{
		if (phase == Phase.PLAYING)
		{
			pauseGame(null);
		}
		menuReturn = returnPhase;
		phase = Phase.MENU;
		lobbyOpen = false;
		active = false;
		clearKeys();
		menu.state(game.hasSavedGame(), game.isDead(), game.isStarted());
	}

	private void closeMenu()
	{
		if (phase != Phase.MENU)
		{
			return;
		}
		if (lobbyOpen)
		{
			lobbyOpen = false;
			return;
		}
		phase = menuReturn;
		active = false;
		if (phase == Phase.PAUSED)
		{
			message("Game paused. Backtick resumes it.");
		}
	}

	private void handleMenuClick(int mx, int my)
	{
		if (phase != Phase.MENU || menu == null)
		{
			return;
		}
		if (lobbyOpen && lobby != null)
		{
			lobby.click(mx, my);
			return;
		}
		int vw = client.getViewportWidth(), vh = client.getViewportHeight();
		int ox = client.getViewportXOffset(), oy = client.getViewportYOffset();
		int action = menu.click(mx, my, ox, oy, vw, vh);
		switch (action)
		{
			case GameMenu.ACT_START:
				startOrResume();
				break;
			case GameMenu.ACT_NEW:
				startNewGame();
				break;
			case GameMenu.ACT_QUIT:
				quitGame();
				break;
			case GameMenu.ACT_CLOSE:
				closeMenu();
				break;
			case GameMenu.ACT_LOBBY:
				lobbyOpen = true;
				break;
			default:
				break;
		}
	}

	private void startCoop()
	{
		if (!partyService.isInParty())
		{
			message("Create or join a RuneLite party first.");
			return;
		}
		if (!multiplayer.isLobbyHost())
		{
			message("Only the host can start the co-op game.");
			return;
		}
		multiplayer.sendLobbyStart(menu.settings);
		lobbyOpen = false;
		startNewGame();
	}

	private void startOrResume()
	{
		if (game.hasSavedGame() && !game.isDead())
		{
			resumeGame();
		}
		else
		{
			startNewGame();
		}
	}

	private void startNewGame()
	{
		if (!ensurePlayable())
		{
			return;
		}
		DrawCallbacks inner = client.getDrawCallbacks();
		WorldView wv = client.getTopLevelWorldView();
		if (inner == null || wv == null)
		{
			message("FPS mode needs the GPU plugin and a loaded scene.");
			return;
		}
		game.configure(menu.settings);
		capturePlayer();
		pausedPlayerX = playerX;
		pausedPlayerY = playerY;
		eyeOffsetX = eyeOffsetY = 0;
		wx = playerX;
		wy = playerY;
		resetMotion();
		pitch = 0;
		seeded = false;
		savedYaw = client.getCameraYawTarget();
		savedPitch = client.getCameraPitchTarget();
		takeLook();
		lastX = Integer.MIN_VALUE;
		lastNanos = System.nanoTime();
		mouseFire = mouseAim = false;
		updateEye(wv);
		game.start(wv, wx, wy);
		game.setMultiplayer(multiplayer);
		multiplayer.attach(game);
		beginSession(inner, wv);
		message("Zombie survival started. Backtick pauses instantly; M opens the menu.");
	}

	private void resumeGame()
	{
		if (!game.hasSavedGame())
		{
			openMenu(Phase.OFF);
			return;
		}
		if (!ensurePlayable())
		{
			return;
		}
		DrawCallbacks inner = client.getDrawCallbacks();
		WorldView wv = client.getTopLevelWorldView();
		if (inner == null || wv == null)
		{
			message("Can't resume yet: the GPU plugin or scene is not ready.");
			return;
		}
		capturePlayer();
		game.rebase(playerX - pausedPlayerX, playerY - pausedPlayerY);
		pausedPlayerX = playerX;
		pausedPlayerY = playerY;
		wx = playerX + eyeOffsetX;
		wy = playerY + eyeOffsetY;
		resetMotion();
		savedYaw = client.getCameraYawTarget();
		savedPitch = client.getCameraPitchTarget();
		takeLook();
		lastX = Integer.MIN_VALUE;
		lastNanos = System.nanoTime();
		mouseFire = mouseAim = false;
		updateEye(wv);
		game.attach(wv);
		game.setMultiplayer(multiplayer);
		multiplayer.attach(game);
		beginSession(inner, wv);
		message("Game resumed: round " + game.round + ".");
	}

	private void beginSession(DrawCallbacks inner, WorldView wv)
	{
		hook = new FpsCallbacks(inner, this::applyEye);
		client.setDrawCallbacks(hook);
		baseGpuFlags = gpuFlags(inner);
		if (baseGpuFlags != -1)
		{
			client.setGpuFlags(baseGpuFlags | DrawCallbacks.ZBUF_ZONE_FRUSTUM_CHECK);
		}
		hideOverlays();
		active = true;
		phase = Phase.PLAYING;
		bindCanvasWheel();
		lockMouse(config.lockMouse());
		lockCheck = androidLock ? 60 : 0;
	}

	private void pauseGame(String msg)
	{
		if (phase != Phase.PLAYING)
		{
			return;
		}
		capturePlayer();
		eyeOffsetX = wx - playerX;
		eyeOffsetY = wy - playerY;
		pausedPlayerX = playerX;
		pausedPlayerY = playerY;
		active = false;
		phase = Phase.PAUSED;
		game.detach();
		if (multiplayer != null)
		{
			multiplayer.detach();
		}
		restoreNormal();
		clearKeys();
		if (msg != null)
		{
			message(msg);
		}
	}

	private void quitGame()
	{
		if (multiplayer != null)
		{
			multiplayer.detach();
		}
		if (game != null)
		{
			game.stop();
		}
		phase = Phase.OFF;
		menuReturn = Phase.OFF;
		active = false;
		message("Zombie survival ended.");
	}

	private void restoreNormal()
	{
		active = false;
		if (hook != null)
		{
			if (client.getDrawCallbacks() == hook)
			{
				client.setDrawCallbacks(hook.gpu);
			}
			hook = null;
		}
		if (baseGpuFlags != -1)
		{
			client.setGpuFlags(baseGpuFlags);
			baseGpuFlags = -1;
		}
		showOverlays();
		if (seeded)
		{
			client.setCameraYawTarget(savedYaw);
			client.setCameraPitchTarget(savedPitch);
		}
		eyeCam = null;
		lockMouse(false);
	}

	private void resetMotion()
	{
		air = vz = 0;
		jetpack = jumpHeld = false;
		fuel = FUEL;
		run = false;
		clearKeys();
	}

	private void clearKeys()
	{
		fwd = back = left = right = run = jump = turnL = turnR = lookU = lookD = false;
		mouseFire = mouseAim = false;
		takeLook();
		lastX = Integer.MIN_VALUE;
	}

	private boolean ensurePlayable()
	{
		if (client.getGameState() != GameState.LOGGED_IN || client.getLocalPlayer() == null
			|| client.getLocalPlayer().getLocalLocation() == null)
		{
			message("Log in before starting the game.");
			return false;
		}
		if (client.getTopLevelWorldView() == null)
		{
			message("The scene is not loaded yet.");
			return false;
		}
		if (client.getDrawCallbacks() == null)
		{
			message("FPS mode needs the GPU plugin. Turn GPU on first.");
			return false;
		}
		return true;
	}

	private void capturePlayer()
	{
		WorldView wv = client.getTopLevelWorldView();
		net.runelite.api.Player p = client.getLocalPlayer();
		if (wv == null || p == null || p.getLocalLocation() == null)
		{
			return;
		}
		LocalPoint lp = p.getLocalLocation();
		playerX = wv.getBaseX() * 128.0 + lp.getX();
		playerY = wv.getBaseY() * 128.0 + lp.getY();
	}

	// ---- camera and simulation ----

	/** Called by the draw wrapper on the client thread, just before the scene is drawn. */
	private void applyEye(float[] camera)
	{
		if (!active)
		{
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null)
		{
			return;
		}
		if (!seeded)
		{
			radians = Math.abs(camera[3]) < 7;
			double realYaw = radians ? camera[4] : camera[4] / UNITS;
			double gameYaw = client.getCameraYaw() / UNITS;
			yawSign = angle(realYaw - gameYaw) <= angle(realYaw + gameYaw) ? 1 : -1;
			float h = client.getCameraFpZ();
			heightIsY = Math.abs(camera[1] - h) <= Math.abs(camera[2] - h);
			yaw = realYaw;
			seeded = true;
		}
		float lx = (float) (wx - wv.getBaseX() * 128.0);
		float ly = (float) (wy - wv.getBaseY() * 128.0);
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
			if (phase == Phase.PLAYING)
			{
				pauseGame("Logged out. The game is saved; press backtick to resume after logging in.");
			}
		}
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied e)
	{
		if (active && game != null)
		{
			game.addHitsplat(e.getActor(), e.getHitsplat());
		}
	}

	@Subscribe
	public void onBeforeRender(BeforeRender e)
	{
		if (phase != Phase.PLAYING || !active)
		{
			return;
		}
		if (hook == null || client.getDrawCallbacks() != hook)
		{
			// The GPU plugin restarted and dropped our wrapper. Save the game instead of killing it.
			hook = null;
			// The new callbacks manage their own flags, so do not restore the old ones.
			baseGpuFlags = -1;
			active = false;
			phase = Phase.PAUSED;
			if (game != null)
			{
				game.detach();
			}
			showOverlays();
			lockMouse(false);
			if (seeded)
			{
				client.setCameraYawTarget(savedYaw);
				client.setCameraPitchTarget(savedPitch);
			}
			eyeCam = null;
			message("FPS mode paused: the GPU plugin changed. Backtick resumes the saved game.");
			return;
		}
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null)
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
		updateEye(wv);
		int buttons = androidLock ? lockedButtonsDown() : 0;
		boolean trigger = mouseFire || (buttons & 1) != 0;
		boolean aim = mouseAim || (buttons & 2) != 0;
		if (game == null)
		{
			return;
		}
		if (game.update(dt, wv, wx, wy, eyeHeight, air, yaw, pitch, trigger, aim,
			fwd || back || left || right))
		{
			int r = game.round, sc = game.score, k = game.kills;
			active = false;
			phase = Phase.DEAD;
			if (multiplayer != null)
			{
				multiplayer.detach();
			}
			game.detach();
			restoreNormal();
			message("You died on round " + r + ". Score " + sc + ", kills " + k + ".");
			openMenu(Phase.DEAD);
			return;
		}
		if (multiplayer != null)
		{
			int rotation = (int) Math.round((Math.PI - yaw) * UNITS) & 2047;
			multiplayer.tick(wx, wy, rotation, fwd || back || left || right);
		}
		String pending = game.takeMessage();
		if (pending != null)
		{
			message(pending);
		}
		if (seeded)
		{
			client.setCameraYawTarget((int) Math.round(yawSign * yaw * UNITS) & 2047);
			client.setCameraPitchTarget((int) Math.max(128, Math.min(383, Math.round(pitch * UNITS))));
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
		if (wv == null)
		{
			return;
		}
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
		int maxX = wv.getSizeX() * Perspective.LOCAL_TILE_SIZE - 1;
		int maxY = wv.getSizeY() * Perspective.LOCAL_TILE_SIZE - 1;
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
			jetpack = fuel > 0;
		}
		boolean thrust = jetpack && jump && fuel > 0;
		if (thrust)
		{
			fuel = Math.max(0, fuel - dt);
			vz = Math.min(MAX_RISE, vz + (THRUST - GRAVITY) * dt);
		}
		if (air > 0 || vz > 0)
		{
			vz -= thrust ? 0 : GRAVITY * dt * (jetpack && vz < 0 ? 0.35 : 1);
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
		int lx = (int) (wx - wv.getBaseX() * 128.0);
		int ly = (int) (wy - wv.getBaseY() * 128.0);
		lx = Math.max(0, Math.min(wv.getSizeX() * 128 - 1, lx));
		ly = Math.max(0, Math.min(wv.getSizeY() * 128 - 1, ly));
		LocalPoint lp = new LocalPoint(lx, ly, wv);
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
		if (bx < 0 || by < 0 || bx >= fl.length || by >= fl[0].length
			|| ax < 0 || ay < 0 || ax >= fl.length || ay >= fl[0].length)
		{
			return false;
		}
		int a = fl[ax][ay], b = fl[bx][by];
		if ((b & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_FLOOR)) != 0)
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

	// ---- mouse lock ----

	private void lockMouse(boolean on)
	{
		if (takeDelta != null)
		{
			if (on != androidLock)
			{
				androidLock = on;
				String uri = "rlmobile://pointer-lock?on=" + (on ? 1 : 0);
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

	// ---- overlay hiding ----

	private void hideOverlays()
	{
		hiddenOverlays.clear();
		overlayManager.removeIf(o ->
		{
			OverlayLayer l = o.getLayer();
			if (o != fuelOverlay && (l == OverlayLayer.ABOVE_SCENE || l == OverlayLayer.UNDER_WIDGETS))
			{
				hiddenOverlays.add(o);
				return true;
			}
			return false;
		});
	}

	private void showOverlays()
	{
		for (Overlay o : hiddenOverlays)
		{
			Plugin owner = o.getPlugin();
			if (owner == null || pluginManager.isPluginEnabled(owner))
			{
				overlayManager.add(o);
			}
		}
		hiddenOverlays.clear();
	}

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
					net.runelite.client.plugins.gpu.GpuPluginConfig c =
						(net.runelite.client.plugins.gpu.GpuPluginConfig) f.get(cb);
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

	// ---- overlay ----

	private final class FuelOverlay extends Overlay
	{
		FuelOverlay()
		{
			setPosition(OverlayPosition.DYNAMIC);
			setLayer(OverlayLayer.ABOVE_WIDGETS);
		}

		@Override
		public java.awt.Dimension render(java.awt.Graphics2D g)
		{
			// Client-thread read; the key handler runs on the AWT thread and only reads the result.
			// A focused chatbox owns the client's OnKeyListener; that is the reliable signal that
			// typed characters are going into chat rather than to the world.
			Widget chatbox = client.getWidget(InterfaceID.Chatbox.UNIVERSE);
			chatOpen = client.getFocusedInputFieldWidget() != null
				|| (chatbox != null && chatbox.getOnKeyListener() != null);
			int vw = client.getViewportWidth(), vh = client.getViewportHeight();
			int ox = client.getViewportXOffset(), oy = client.getViewportYOffset();
			if (phase == Phase.MENU && menu != null)
			{
				if (lobbyOpen && lobby != null)
				{
					lobby.render(g, ox, oy, vw, vh);
					return null;
				}
				menu.state(game.hasSavedGame(), game.isDead(), game.isStarted());
				menu.render(g, ox, oy, vw, vh);
				return null;
			}
			if (phase != Phase.PLAYING || !active || game == null)
			{
				return null;
			}
			game.render(g, eyeCam, heightIsY);
			double f = fuel / FUEL;
			if (f < 1 || jetpack)
			{
				int bw = 120, bx = ox + vw / 2 - bw / 2, by = oy + vh - 30;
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

	private void autoConfigure()
	{
		if (!config.autoConfigure() || menu == null)
		{
			return;
		}
		boolean android = takeDelta != null;
		boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
		menu.settings.maxZombies = android ? 18 : 24;
		menu.settings.blood = true;
		menu.settings.holes = true;
		configManager.setConfiguration("fpsmode", "lockMouse", true);
		configManager.setConfiguration("fpsmode", "sensitivity", android ? 45 : 35);
		configManager.setConfiguration("fpsmode", "invertY", false);
		menu.setAutoProfile(android ? "AUTO: ANDROID" : windows ? "AUTO: WINDOWS" : "AUTO: DESKTOP");
		log.info("FPS Mode auto-configured for {}", android ? "Android" : windows ? "Windows" : "desktop");
	}

	@Subscribe
	public void onPartyChanged(PartyChanged event)
	{
		if (multiplayer != null)
		{
			multiplayer.partyChanged();
		}
	}

	@Subscribe
	public void onUserJoin(UserJoin event)
	{
		if (multiplayer != null)
		{
			multiplayer.partyChanged();
		}
	}

	@Subscribe
	public void onUserPart(UserPart event)
	{
		if (multiplayer != null)
		{
			multiplayer.partyChanged();
		}
	}

	@Subscribe
	public void onFpsStateUpdate(FpsStateUpdate event)
	{
		if (multiplayer != null)
		{
			multiplayer.onState(event);
		}
	}

	@Subscribe
	public void onFpsDamageUpdate(FpsDamageUpdate event)
	{
		if (multiplayer != null)
		{
			multiplayer.onDamage(event);
		}
	}

	@Subscribe
	public void onFpsPickupUpdate(FpsPickupUpdate event)
	{
		if (multiplayer != null)
		{
			multiplayer.onPickup(event);
		}
	}

	@Subscribe
	public void onFpsPresenceUpdate(FpsPresenceUpdate event)
	{
		if (multiplayer != null)
		{
			multiplayer.onPresence(event);
		}
	}

	@Subscribe
	public void onFpsPlayerStateUpdate(FpsPlayerStateUpdate event)
	{
		if (multiplayer != null)
		{
			multiplayer.onPlayerState(event);
		}
	}

	@Subscribe
	public void onFpsShotUpdate(FpsShotUpdate event)
	{
		if (multiplayer != null)
		{
			multiplayer.onShot(event);
		}
	}

	@Subscribe
	public void onFpsLobbyReadyUpdate(FpsLobbyReadyUpdate event)
	{
		if (multiplayer != null)
		{
			multiplayer.onLobbyReady(event);
		}
	}

	@Subscribe
	public void onFpsLobbyStartUpdate(FpsLobbyStartUpdate event)
	{
		if (multiplayer == null || event.getMemberId() != multiplayer.lobbyHostId())
		{
			return;
		}
		log.info("FPS co-op: start received from host {}", event.getMemberId());
		clientThread.invokeLater(() ->
		{
			if (phase == Phase.MENU)
			{
				if (menu != null)
				{
					// The host owns the session rules. Make every joining player start in the
					// same mode so Sandbox co-op cannot mismatch Normal clients, and so point,
					// zombie-cap and boss-round settings match for everyone.
					if (event.mode >= ShooterGame.MODE_CASUAL && event.mode <= ShooterGame.MODE_SANDBOX)
					{
						menu.settings.mode = event.mode;
					}
					if (event.bossEvery >= 5 && event.bossEvery <= 7)
					{
						menu.settings.bossEvery = event.bossEvery;
					}
					if (event.maxZombies >= 1 && event.maxZombies <= 100)
					{
						menu.settings.maxZombies = event.maxZombies;
					}
					if (event.startPoints >= 0)
					{
						menu.settings.startPoints = event.startPoints;
					}
					menu.settings.blood = event.blood;
					menu.settings.holes = event.holes;
				}
				lobbyOpen = false;
				message("Party host started FPS co-op.");
				startNewGame();
			}
		});
	}

	private void message(String text)
	{
		client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", text, null);
	}

	// ---- input ----

	@Override
	public void keyTyped(KeyEvent e)
	{
		char c = e.getKeyChar();
		if (c == '`' || phase == Phase.PLAYING || phase == Phase.MENU)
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
		if (phase == Phase.MENU)
		{
			e.consume();
			if (lobbyOpen && lobby != null)
			{
				lobby.key(code);
				return;
			}
			clientThread.invokeLater(() -> handleMenuKey(code));
			return;
		}
		if (phase == Phase.PLAYING)
		{
			if (code == KeyEvent.VK_ESCAPE)
			{
				e.consume();
				clientThread.invokeLater(() -> pauseGame("Game paused. Backtick resumes it, M opens the menu."));
				return;
			}
			if (code == KeyEvent.VK_M)
			{
				e.consume();
				clientThread.invokeLater(() -> openMenu(Phase.PAUSED));
				return;
			}
			if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_7)
			{
				e.consume();
				int i = code - KeyEvent.VK_1;
				clientThread.invokeLater(() -> game.selectGun(i));
				return;
			}
			if (code == KeyEvent.VK_R)
			{
				e.consume();
				clientThread.invokeLater(() -> game.reload());
				return;
			}
			if (code == KeyEvent.VK_E)
			{
				e.consume();
				clientThread.invokeLater(this::interact);
				return;
			}
			if (code == KeyEvent.VK_Q)
			{
				e.consume();
				clientThread.invokeLater(() -> game.cycleGun(-1));
				return;
			}
			if (code == KeyEvent.VK_F)
			{
				e.consume();
				clientThread.invokeLater(() -> game.cycleGun(1));
				return;
			}
			run = e.isShiftDown();
			if (setKey(code, true))
			{
				e.consume();
			}
			return;
		}
		if (phase == Phase.PAUSED)
		{
			// While paused RuneScape is fully interactive, so only take M when chat is not open.
			if (code == KeyEvent.VK_M && !chatInputOpen())
			{
				e.consume();
				clientThread.invokeLater(() -> openMenu(Phase.PAUSED));
			}
			return;
		}
		if (phase == Phase.DEAD || phase == Phase.OFF)
		{
			if (code == KeyEvent.VK_M && !chatInputOpen())
			{
				e.consume();
				Phase from = phase;
				clientThread.invokeLater(() -> openMenu(from));
			}
		}
	}

	private boolean chatInputOpen()
	{
		return chatOpen;
	}

	private void handleMenuKey(int code)
	{
		switch (code)
		{
			case KeyEvent.VK_ESCAPE:
				closeMenu();
				break;
			case KeyEvent.VK_ENTER:
				startOrResume();
				break;
			case KeyEvent.VK_R:
				startNewGame();
				break;
			case KeyEvent.VK_1:
			case KeyEvent.VK_2:
			case KeyEvent.VK_3:
			case KeyEvent.VK_4:
				menu.settings.mode = code - KeyEvent.VK_1;
				break;
			default:
				break;
		}
	}

	private void interact()
	{
		if (game == null)
		{
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null)
		{
			return;
		}
		String msg = game.interact(wv);
		if (msg != null)
		{
			message(msg);
		}
	}

	@Override
	public void keyReleased(KeyEvent e)
	{
		run = e.isShiftDown();
		if (phase == Phase.PLAYING && setKey(e.getKeyCode(), false))
		{
			e.consume();
		}
	}

	private boolean setKey(int code, boolean down)
	{
		switch (code)
		{
			case KeyEvent.VK_W:
				fwd = down;
				return true;
			case KeyEvent.VK_S:
				back = down;
				return true;
			case KeyEvent.VK_A:
				left = down;
				return true;
			case KeyEvent.VK_D:
				right = down;
				return true;
			case KeyEvent.VK_SPACE:
				jump = down;
				return true;
			case KeyEvent.VK_LEFT:
				turnL = down;
				return true;
			case KeyEvent.VK_RIGHT:
				turnR = down;
				return true;
			case KeyEvent.VK_UP:
				lookU = down;
				return true;
			case KeyEvent.VK_DOWN:
				lookD = down;
				return true;
			default:
				return false;
		}
	}
}
