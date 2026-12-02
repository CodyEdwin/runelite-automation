package net.runelite.fpsmode;

import net.runelite.client.party.messages.PartyMemberMessage;

/** Scoreboard/health presence for one party member. */
public class FpsPresenceUpdate extends PartyMemberMessage
{
	public long updatedAt;
	public boolean playing;
	public String name;
	public int round, score, kills, health, maxHealth;

	public FpsPresenceUpdate()
	{
	}
}
