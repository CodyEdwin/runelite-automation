package net.runelite.fpsmode;

import java.util.ArrayList;
import java.util.List;
import net.runelite.client.party.messages.PartyMemberMessage;

/**
 * Host-authoritative game state. Sent only by the party host and only a few
 * times per second; clients render this instead of running their own spawn/AI.
 */
public class FpsStateUpdate extends PartyMemberMessage
{
	public long sentAt;
	public int round;
	public boolean roundActive;
	public boolean bossRound;
	public int toSpawn;
	public int spawned;
	public double roundBreak;
	public List<FpsEnemySnap> enemies = new ArrayList<>();
	public List<FpsPowerupSnap> powerups = new ArrayList<>();

	public FpsStateUpdate()
	{
	}
}
