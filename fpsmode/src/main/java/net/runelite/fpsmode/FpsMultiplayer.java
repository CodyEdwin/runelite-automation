package net.runelite.fpsmode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.party.PartyMember;
import net.runelite.client.party.PartyService;
import net.runelite.client.party.messages.PartyMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * RuneLite Party co-op transport.
 *
 * <p>Only the lowest party member id at game start is the host. The host owns
 * zombies, rounds, power-ups and damage. Clients send hits/pickups and render
 * host snapshots. No external server is involved beyond RuneLite's normal party
 * websocket.</p>
 */
final class FpsMultiplayer
{
	private static final Logger log = LoggerFactory.getLogger(FpsMultiplayer.class);

	static final long STATE_MS = 200;
	static final long PRESENCE_MS = 1000;
	static final long PRESENCE_TIMEOUT_MS = 5000;
	static final long PLAYER_STATE_MS = 100;
	static final long PLAYER_TIMEOUT_MS = 3000;

	static final class Status
	{
		String name;
		int round, score, kills, health, maxHealth;
		boolean host;
	}

	private final Client client;
	private final ClientThread clientThread;
	private final PartyService party;
	private final FpsModeConfig config;
	private final Map<Long, FpsPresenceUpdate> presence = new ConcurrentHashMap<>();
	private final Map<Long, Long> presenceSeen = new ConcurrentHashMap<>();
	private final Map<Long, Boolean> lobbyReady = new ConcurrentHashMap<>();
	private final Map<Long, FpsPlayerStateUpdate> playerStates = new ConcurrentHashMap<>();
	private final Map<Long, Long> playerSeen = new ConcurrentHashMap<>();

	private ShooterGame game;
	private volatile boolean active;
	private volatile boolean host;
	private volatile long hostId = -1;
	private long lastStateSent, lastPresenceSent, lastPlayerStateSent;
	private volatile long lastStateReceived;
	private double localX, localY;
	private int localRotation;
	private boolean localMoving;
	private boolean loggedState;

	FpsMultiplayer(Client client, ClientThread clientThread, PartyService party, FpsModeConfig config)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.party = party;
		this.config = config;
	}

	void attach(ShooterGame game)
	{
		this.game = game;
		refreshRole();
		active = party.isInParty() && config.partyCoop();
		loggedState = false;
		log.info("FPS co-op attached: party={}, host={}, hostId={}, active={}",
			party.isInParty(), host, hostId, active);
		if (active)
		{
			sendPresence();
		}
	}

	void detach()
	{
		if (active)
		{
			sendPresence(false);
		}
		game = null;
		active = false;
		playerStates.clear();
		playerSeen.clear();
	}

	void partyChanged()
	{
		if (game == null || !config.partyCoop())
		{
			active = false;
			host = false;
			hostId = -1;
			playerStates.clear();
			playerSeen.clear();
			return;
		}
		// The host role is fixed for a session. Party churn only affects presence.
		active = party.isInParty();
		if (!active)
		{
			playerStates.clear();
			playerSeen.clear();
			return;
		}
		if (hostId < 0)
		{
			refreshRole();
		}
	}

	void tick(double x, double y, int rotation, boolean moving)
	{
		if (game == null || !config.partyCoop() || !party.isInParty())
		{
			active = false;
			return;
		}
		active = true;
		localX = x;
		localY = y;
		localRotation = rotation;
		localMoving = moving;
		long now = System.currentTimeMillis();
		if (host)
		{
			if (now - lastStateSent >= STATE_MS)
			{
				lastStateSent = now;
				sendState();
			}
		}
		if (now - lastPresenceSent >= PRESENCE_MS)
		{
			lastPresenceSent = now;
			sendPresence();
		}
		if (now - lastPlayerStateSent >= PLAYER_STATE_MS)
		{
			lastPlayerStateSent = now;
			sendPlayerState();
		}
	}

	boolean isActive()
	{
		return active && game != null && config.partyCoop() && party.isInParty();
	}

	boolean isHost()
	{
		return isActive() && host;
	}

	boolean isClient()
	{
		return isActive() && !host;
	}

	void sendDamage(int enemyId, int damage, boolean head)
	{
		if (!isClient())
		{
			return;
		}
		FpsDamageUpdate update = new FpsDamageUpdate();
		update.enemyId = enemyId;
		update.damage = damage;
		update.head = head;
		safeSend(update);
	}

	void sendPickup(int powerupId)
	{
		if (!isClient())
		{
			return;
		}
		FpsPickupUpdate update = new FpsPickupUpdate();
		update.powerupId = powerupId;
		safeSend(update);
	}

	void sendShot(int gun, double x, double y, double h, double yaw, double pitch)
	{
		if (!isActive())
		{
			return;
		}
		FpsShotUpdate update = new FpsShotUpdate();
		update.gun = gun;
		update.x = x;
		update.y = y;
		update.h = h;
		update.yaw = yaw;
		update.pitch = pitch;
		safeSend(update);
	}

	void onState(FpsStateUpdate update)
	{
		if (!isClient() || update.getMemberId() != hostId)
		{
			return;
		}
		lastStateReceived = System.currentTimeMillis();
		if (!loggedState)
		{
			loggedState = true;
			log.info("FPS co-op: receiving host state from member {}", hostId);
		}
		clientThread.invoke(() ->
		{
			if (game != null)
			{
				game.applyRemoteState(update);
			}
		});
	}

	void onDamage(FpsDamageUpdate update)
	{
		if (!isHost())
		{
			return;
		}
		clientThread.invoke(() ->
		{
			if (game != null)
			{
				game.applyRemoteDamage(update.enemyId, update.damage, update.head);
			}
		});
	}

	void onPickup(FpsPickupUpdate update)
	{
		if (!isHost())
		{
			return;
		}
		clientThread.invoke(() ->
		{
			if (game != null)
			{
				game.applyRemotePickup(update.powerupId);
			}
		});
	}

	void onShot(FpsShotUpdate update)
	{
		if (!party.isInParty() || update.getMemberId() == localMemberId())
		{
			return;
		}
		clientThread.invoke(() ->
		{
			if (game != null)
			{
				game.applyRemoteShot(update);
			}
		});
	}

	void onPresence(FpsPresenceUpdate update)
	{
		presence.put(update.getMemberId(), update);
		presenceSeen.put(update.getMemberId(), System.currentTimeMillis());
	}

	void onPlayerState(FpsPlayerStateUpdate update)
	{
		if (!party.isInParty() || update.getMemberId() == localMemberId())
		{
			return;
		}
		if (playerStates.put(update.getMemberId(), update) == null)
		{
			log.info("FPS co-op: avatar state from member {} ({})", update.getMemberId(), update.name);
		}
		playerSeen.put(update.getMemberId(), System.currentTimeMillis());
	}

	List<FpsPlayerStateUpdate> playerStates()
	{
		long now = System.currentTimeMillis();
		List<FpsPlayerStateUpdate> states = new ArrayList<>();
		for (Map.Entry<Long, FpsPlayerStateUpdate> entry : playerStates.entrySet())
		{
			Long seen = playerSeen.get(entry.getKey());
			if (seen == null || now - seen > PLAYER_TIMEOUT_MS)
			{
				playerStates.remove(entry.getKey(), entry.getValue());
				playerSeen.remove(entry.getKey());
				continue;
			}
			states.add(entry.getValue());
		}
		return states;
	}

	List<Status> statuses()
	{
		long now = System.currentTimeMillis();
		List<Status> statuses = new ArrayList<>();
		for (Map.Entry<Long, FpsPresenceUpdate> entry : presence.entrySet())
		{
			Long seen = presenceSeen.get(entry.getKey());
			if (seen == null || now - seen > PRESENCE_TIMEOUT_MS)
			{
				continue;
			}
			FpsPresenceUpdate update = entry.getValue();
			Status status = new Status();
			status.name = update.name == null || update.name.isEmpty() ? "Player" : update.name;
			status.round = update.round;
			status.score = update.score;
			status.kills = update.kills;
			status.health = update.health;
			status.maxHealth = update.maxHealth;
			status.host = entry.getKey() == hostId;
			statuses.add(status);
		}
		statuses.sort(Comparator.comparingInt((Status s) -> s.score).reversed()
			.thenComparing(s -> s.name == null ? "" : s.name));
		return statuses;
	}

	boolean waitingForHost()
	{
		return isClient() && System.currentTimeMillis() - lastStateReceived > 4000;
	}

	boolean lobbyConnected()
	{
		return party.isInParty();
	}

	String partyCode()
	{
		return party.getPartyPassphrase();
	}

	/** Shared one-click lobby code: everyone using FPS Mode on this world joins the same party. */
	String autoPartyCode()
	{
		int world = client.getWorld();
		return world <= 0 ? null : "fpsmode-world-" + world;
	}

	boolean isAutoParty()
	{
		String code = party.getPartyPassphrase();
		return code != null && code.startsWith("fpsmode-world-");
	}

	long lobbyHostId()
	{
		PartyMember local = party.getLocalMember();
		if (local == null)
		{
			return -1;
		}
		long lowest = local.getMemberId();
		for (PartyMember member : party.getMembers())
		{
			lowest = Math.min(lowest, member.getMemberId());
		}
		return lowest;
	}

	boolean isLobbyHost()
	{
		PartyMember local = party.getLocalMember();
		return local != null && local.getMemberId() == lobbyHostId();
	}

	long localMemberId()
	{
		PartyMember local = party.getLocalMember();
		return local == null ? -1 : local.getMemberId();
	}

	List<PartyMember> lobbyMembers()
	{
		return new ArrayList<>(party.getMembers());
	}

	boolean isLobbyReady(long memberId)
	{
		return Boolean.TRUE.equals(lobbyReady.get(memberId));
	}

	boolean isLocalLobbyReady()
	{
		return isLobbyReady(localMemberId());
	}

	void sendLobbyReady(boolean ready)
	{
		lobbyReady.put(localMemberId(), ready);
		FpsLobbyReadyUpdate update = new FpsLobbyReadyUpdate();
		update.ready = ready;
		safeSend(update);
	}

	void onLobbyReady(FpsLobbyReadyUpdate update)
	{
		lobbyReady.put(update.getMemberId(), update.ready);
	}

	void sendLobbyStart(ShooterGame.Settings settings)
	{
		log.info("FPS co-op: host starting party game with mode {}", settings.mode);
		FpsLobbyStartUpdate update = new FpsLobbyStartUpdate();
		update.mode = settings.mode;
		update.bossEvery = settings.bossEvery;
		update.startPoints = settings.startPoints;
		update.maxZombies = settings.maxZombies;
		update.blood = settings.blood;
		update.holes = settings.holes;
		safeSend(update);
	}

	private void refreshRole()
	{
		if (!party.isInParty())
		{
			active = false;
			host = false;
			hostId = -1;
			return;
		}
		PartyMember local = party.getLocalMember();
		if (local == null)
		{
			active = false;
			host = false;
			hostId = -1;
			return;
		}
		long lowest = local.getMemberId();
		for (PartyMember member : party.getMembers())
		{
			lowest = Math.min(lowest, member.getMemberId());
		}
		hostId = lowest;
		host = local.getMemberId() == lowest;
		active = true;
	}

	private void sendState()
	{
		if (game == null || !game.isStarted())
		{
			return;
		}
		FpsStateUpdate update = game.snapshotState();
		if (update != null)
		{
			update.sentAt = System.currentTimeMillis();
			safeSend(update);
		}
	}

	private void sendPlayerState()
	{
		if (game == null || !game.isStarted())
		{
			return;
		}
		FpsPlayerStateUpdate update = new FpsPlayerStateUpdate();
		update.name = client.getLocalPlayer() == null ? "Player" : client.getLocalPlayer().getName();
		update.x = localX;
		update.y = localY;
		update.rotation = localRotation;
		update.moving = localMoving;
		update.gun = game.currentGun();
		safeSend(update);
	}

	private void sendPresence()
	{
		sendPresence(true);
	}

	private void sendPresence(boolean playing)
	{
		if (game == null)
		{
			return;
		}
		FpsPresenceUpdate update = game.snapshotPresence();
		update.updatedAt = System.currentTimeMillis();
		update.playing = playing && game.isStarted() && !game.isDead();
		if (client.getLocalPlayer() != null)
		{
			update.name = client.getLocalPlayer().getName();
		}
		safeSend(update);
		PartyMember local = party.getLocalMember();
		if (local != null)
		{
			presence.put(local.getMemberId(), update);
			presenceSeen.put(local.getMemberId(), System.currentTimeMillis());
		}
	}

	private void safeSend(PartyMessage message)
	{
		try
		{
			party.send(message);
		}
		catch (RuntimeException ignored)
		{
			// Party can transiently disconnect while changing worlds.
		}
	}
}
