/*
 * Copyright (c) 2026, reich
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.valetotems;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup(ValeTotemsConfig.GROUP)
public interface ValeTotemsConfig extends Config
{
	String GROUP = "valetotems";

	@ConfigItem(
		keyName = "wood",
		name = "Wood",
		description = "Which logs/decorations to track. Auto picks the best wood you have supplies for.",
		position = 0
	)
	default WoodMode wood()
	{
		return WoodMode.AUTO;
	}

	@ConfigItem(
		keyName = "showRoute",
		name = "Show route",
		description = "Draw the clockwise route between the totem sites on the ground",
		position = 1
	)
	default boolean showRoute()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showMinimapRoute",
		name = "Show minimap route",
		description = "Draw the route and totem markers on the minimap",
		position = 2
	)
	default boolean showMinimapRoute()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showTotemSites",
		name = "Show totem sites",
		description = "Label each site with its number, state and decorations",
		position = 3
	)
	default boolean showTotemSites()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightNext",
		name = "Highlight next totem",
		description = "Make the next unfinished totem stand out",
		position = 4
	)
	default boolean highlightNext()
	{
		return true;
	}

	@ConfigItem(
		keyName = "nextSiteMode",
		name = "Next totem",
		description = "How to pick the next unfinished totem",
		position = 5
	)
	default NextSiteMode nextSiteMode()
	{
		return NextSiteMode.NEAREST;
	}

	@ConfigItem(
		keyName = "showSpirits",
		name = "Show spirits",
		description = "Highlight the three spirits currently at each nearby site, with the carving key",
		position = 6
	)
	default boolean showSpirits()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showEntTrails",
		name = "Show ent trails",
		description = "Highlight ent trail patches and the current XP buff",
		position = 7
	)
	default boolean showEntTrails()
	{
		return true;
	}

	@Range(min = 5, max = 60)
	@ConfigItem(
		keyName = "spiritRadius",
		name = "Spirit radius",
		description = "Only draw spirits within this many tiles of you",
		position = 8
	)
	default int spiritRadius()
	{
		return 25;
	}

	@ConfigItem(
		keyName = "showWorldMap",
		name = "World map markers",
		description = "Add the eight totem sites to the world map",
		position = 9
	)
	default boolean showWorldMap()
	{
		return true;
	}
}
