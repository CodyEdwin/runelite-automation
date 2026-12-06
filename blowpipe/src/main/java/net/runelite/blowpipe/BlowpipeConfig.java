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
package net.runelite.blowpipe;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup(BlowpipeConfig.GROUP)
public interface BlowpipeConfig extends Config
{
	String GROUP = "blowpipe";

	@ConfigItem(
		keyName = "showHits",
		name = "Floating hit numbers",
		description = "Animate damage numbers above the target",
		position = 0
	)
	default boolean showHits()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showCombo",
		name = "Show combo",
		description = "Show the consecutive-hit combo counter",
		position = 1
	)
	default boolean showCombo()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showGraph",
		name = "Show hit graph",
		description = "Show a small animated graph of recent hits",
		position = 2
	)
	default boolean showGraph()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showXpBar",
		name = "Show XP progress bar",
		description = "Show a bar with the percentage and XP to the next Ranged level, plus XP per hit",
		position = 3
	)
	default boolean showXpBar()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showXp",
		name = "Show XP",
		description = "Show Ranged/HP XP and XP per hour",
		position = 4
	)
	default boolean showXp()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showToxicProgress",
		name = "Show Toxic unlock",
		description = "Show progress towards 75 Ranged for the toxic blowpipe",
		position = 5
	)
	default boolean showToxicProgress()
	{
		return true;
	}

	@Range(min = 75, max = 150)
	@ConfigItem(
		keyName = "scale",
		name = "Scale (%)",
		description = "Overlay text and panel scale",
		position = 6
	)
	default int scale()
	{
		return 100;
	}
}
