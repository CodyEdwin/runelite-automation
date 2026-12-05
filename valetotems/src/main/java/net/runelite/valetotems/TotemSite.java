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

import net.runelite.api.coords.WorldPoint;

/**
 * The eight Vale Totem sites, in the clockwise route order.
 */
public enum TotemSite
{
	ONE(1, 1452, 3342),
	TWO(2, 1477, 3333),
	THREE(3, 1438, 3305),
	FOUR(4, 1412, 3287),
	FIVE(5, 1384, 3274),
	SIX(6, 1346, 3320),
	SEVEN(7, 1369, 3374),
	EIGHT(8, 1397, 3329);

	public static final int VARBIT_BASE = 17611;
	public static final int VARBIT_STRIDE = 18;

	public static final int VARBIT_BASE_STATE = 0;
	public static final int VARBIT_BASE_CARVED = 1;
	public static final int VARBIT_BASE_MULTILOC = 2;
	public static final int VARBIT_LOW = 3;
	public static final int VARBIT_MID = 4;
	public static final int VARBIT_TOP = 5;
	public static final int VARBIT_DECORATIONS = 6;
	public static final int VARBIT_ANIMAL_1 = 7;
	public static final int VARBIT_ANIMAL_2 = 8;
	public static final int VARBIT_ANIMAL_3 = 9;
	public static final int VARBIT_DECAY = 10;
	public static final int VARBIT_POINTS = 11;
	public static final int VARBIT_MULTIANIMAL_A = 12;
	public static final int VARBIT_MULTIANIMAL_B = 13;
	public static final int VARBIT_MULTIANIMAL_C = 14;
	public static final int VARBIT_MULTIANIMAL_D = 15;
	public static final int VARBIT_MULTIANIMAL_E = 16;
	public static final int VARBIT_ALL_MULTIANIMALS = 17;

	private static final int SITE_OBJECT_BASE = 57016;
	private static final int SITE_OBJECT_STRIDE = 6;
	private static final int SPIRIT_NPC_BASE = 14594;
	private static final int[] TRAIL_BUFF_VARBITS = {17347, 17348, 17351, 17352, 17353, 17605, 17606, 17607};

	private static final int TOTEM_BASE_EMPTY = 57064;

	private final int number;
	private final WorldPoint point;

	TotemSite(int number, int x, int y)
	{
		this.number = number;
		this.point = new WorldPoint(x, y, 0);
	}

	public int getNumber()
	{
		return number;
	}

	public WorldPoint getPoint()
	{
		return point;
	}

	public int varbit(int offset)
	{
		return VARBIT_BASE + (number - 1) * VARBIT_STRIDE + offset;
	}

	public int siteObject(int offset)
	{
		return SITE_OBJECT_BASE + (number - 1) * SITE_OBJECT_STRIDE + offset;
	}

	public int trailBuffVarbit()
	{
		return TRAIL_BUFF_VARBITS[number - 1];
	}

	public int emptySiteObject()
	{
		return TOTEM_BASE_EMPTY;
	}

	public int spiritNpc(int spiritIndex)
	{
		return SPIRIT_NPC_BASE + (number - 1) * Spirit.values().length + spiritIndex;
	}

	/** @return the spirit index for one of this site's spirit NPCs, or -1 */
	public int spiritIndex(int npcId)
	{
		int index = npcId - (SPIRIT_NPC_BASE + (number - 1) * Spirit.values().length);
		return index >= 0 && index < Spirit.values().length ? index : -1;
	}

	public static TotemSite byNumber(int number)
	{
		for (TotemSite site : values())
		{
			if (site.number == number)
			{
				return site;
			}
		}
		return null;
	}
}
