package net.runelite.fpsmode;

import net.runelite.client.party.messages.PartyMemberMessage;

/** A client telling the host that it hit a zombie. */
public class FpsDamageUpdate extends PartyMemberMessage
{
	public int enemyId;
	public int damage;
	public boolean head;

	public FpsDamageUpdate()
	{
	}
}
