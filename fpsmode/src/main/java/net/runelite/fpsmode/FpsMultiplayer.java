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
	static final long STATE_MS = 200;
	static final long PRESENCE_MS = 1000;
	static final long PRESENCE_TIMEOUT_MS = 5000;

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

	private ShooterGame game;
	private volatile boolean active;
	private volatile boolean host;
	private volatile long hostId = -1;
	private long lastStateSent, lastPresenceSent;
	private volatile long lastStateReceived;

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
	}

	void partyChanged()
	{
		if (game == null || !config.partyCoop())
		{
			active = false;
			host = false;
			hostId = -1;
			return;
		}
		// The host role is fixed for a session. Party churn only affects presence.
		active = party.isInParty();
		if (active && hostId < 0)
		{
			refreshRole();
		}
	}

	void tick()
	{
		if (game == null || !config.partyCoop() || !party.isInParty())
		{
			active = false;
			return;
		}
		active = true;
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

	void onState(FpsStateUpdate update)
	{
		if (!isClient() || update.getMemberId() != hostId)
		{
			return;
		}
		lastStateReceived = System.currentTimeMillis();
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

	void onPresence(FpsPresenceUpdate update)
	{
		presence.put(update.getMemberId(), update);
		presenceSeen.put(update.getMemberId(), System.currentTimeMillis());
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
