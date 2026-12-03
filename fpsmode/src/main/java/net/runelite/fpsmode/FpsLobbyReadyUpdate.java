package net.runelite.fpsmode;

import net.runelite.client.party.messages.PartyMemberMessage;

/** Lobby ready flag for one party member. */
public class FpsLobbyReadyUpdate extends PartyMemberMessage
{
	public boolean ready;

	public FpsLobbyReadyUpdate()
	{
	}
}
