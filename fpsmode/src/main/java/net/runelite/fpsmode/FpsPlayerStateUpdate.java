package net.runelite.fpsmode;

import net.runelite.client.party.messages.PartyMemberMessage;

/** Live FPS position/orientation for one party member, so co-op avatars can be drawn. */
public class FpsPlayerStateUpdate extends PartyMemberMessage
{
	public String name;
	public double x, y;
	public int rotation;
	public boolean moving;
	public int gun;

	public FpsPlayerStateUpdate()
	{
	}
}
