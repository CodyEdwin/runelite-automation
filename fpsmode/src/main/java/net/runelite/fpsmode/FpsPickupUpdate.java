package net.runelite.fpsmode;

import net.runelite.client.party.messages.PartyMemberMessage;

/** A client telling the host that it picked up a ground power-up. */
public class FpsPickupUpdate extends PartyMemberMessage
{
	public int powerupId;

	public FpsPickupUpdate()
	{
	}
}
