package net.runelite.fpsmode;

import net.runelite.client.party.messages.PartyMemberMessage;

/** Host pressed START CO-OP in the lobby. */
public class FpsLobbyStartUpdate extends PartyMemberMessage
{
	/** Host's game rules, applied by every client before it starts. */
	public int mode;
	public int bossEvery;
	public int startPoints;
	public int maxZombies;
	public boolean blood;
	public boolean holes;

	public FpsLobbyStartUpdate()
	{
	}
}
