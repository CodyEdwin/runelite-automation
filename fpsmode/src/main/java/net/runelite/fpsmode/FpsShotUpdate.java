package net.runelite.fpsmode;

import net.runelite.client.party.messages.PartyMemberMessage;

/** One trigger pull by a party member, for remote muzzle flashes, guns and tracers. */
public class FpsShotUpdate extends PartyMemberMessage
{
	public int gun;
	public double x, y, h;
	public double yaw, pitch;

	public FpsShotUpdate()
	{
	}
}
