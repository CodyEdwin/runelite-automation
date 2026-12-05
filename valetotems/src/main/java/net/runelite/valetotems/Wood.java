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

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.gameval.ItemID;

public enum Wood
{
	OAK("Oak", 20, 2, ItemID.OAK_LOGS,
		new int[]{
			ItemID.UNSTRUNG_OAK_SHORTBOW, ItemID.OAK_SHORTBOW, ItemID.XBOWS_CROSSBOW_STOCK_OAK,
			ItemID.UNSTRUNG_OAK_LONGBOW, ItemID.OAK_LONGBOW, ItemID.OAK_SHIELD
		},
		new int[]{57066, 57065, 57067, 57068, 57069}),
	WILLOW("Willow", 35, 3, ItemID.WILLOW_LOGS,
		new int[]{
			ItemID.UNSTRUNG_WILLOW_SHORTBOW, ItemID.WILLOW_SHORTBOW, ItemID.XBOWS_CROSSBOW_STOCK_WILLOW,
			ItemID.UNSTRUNG_WILLOW_LONGBOW, ItemID.WILLOW_LONGBOW, ItemID.WILLOW_SHIELD
		},
		new int[]{57070, 57071, 57072, 57073, 57074}),
	MAPLE("Maple", 50, 4, ItemID.MAPLE_LOGS,
		new int[]{
			ItemID.UNSTRUNG_MAPLE_SHORTBOW, ItemID.MAPLE_SHORTBOW, ItemID.XBOWS_CROSSBOW_STOCK_MAPLE,
			ItemID.UNSTRUNG_MAPLE_LONGBOW, ItemID.MAPLE_LONGBOW, ItemID.MAPLE_SHIELD
		},
		new int[]{57075, 57076, 57077, 57078, 57079}),
	YEW("Yew", 65, 5, ItemID.YEW_LOGS,
		new int[]{
			ItemID.UNSTRUNG_YEW_SHORTBOW, ItemID.YEW_SHORTBOW, ItemID.XBOWS_CROSSBOW_STOCK_YEW,
			ItemID.UNSTRUNG_YEW_LONGBOW, ItemID.YEW_LONGBOW, ItemID.YEW_SHIELD
		},
		new int[]{57080, 57081, 57082, 57083, 57084}),
	MAGIC("Magic", 80, 6, ItemID.MAGIC_LOGS,
		new int[]{
			ItemID.UNSTRUNG_MAGIC_SHORTBOW, ItemID.MAGIC_SHORTBOW, ItemID.XBOWS_CROSSBOW_STOCK_MAGIC,
			ItemID.UNSTRUNG_MAGIC_LONGBOW, ItemID.MAGIC_LONGBOW, ItemID.MAGIC_SHIELD
		},
		new int[]{57085, 57086, 57087, 57088, 57089}),
	REDWOOD("Redwood", 90, 7, ItemID.REDWOOD_LOGS,
		new int[]{ItemID.REDWOOD_HIKING_STAFF, ItemID.REDWOOD_SHIELD},
		new int[]{57090, 57091, 57092, 57093, 57094});

	private final String label;
	private final int level;
	private final int maxDurability;
	private final int logId;
	private final int[] decorationIds;
	private final int[] objectIds;

	Wood(String label, int level, int maxDurability, int logId, int[] decorationIds, int[] objectIds)
	{
		this.label = label;
		this.level = level;
		this.maxDurability = maxDurability;
		this.logId = logId;
		this.decorationIds = decorationIds;
		this.objectIds = objectIds;
	}

	public String getLabel()
	{
		return label;
	}

	public int getLevel()
	{
		return level;
	}

	public int getMaxDurability()
	{
		return maxDurability;
	}

	public int getLogId()
	{
		return logId;
	}

	public int[] getDecorationIds()
	{
		return decorationIds;
	}

	public boolean isDecoration(int itemId)
	{
		for (int id : decorationIds)
		{
			if (id == itemId)
			{
				return true;
			}
		}
		return false;
	}

	public boolean isTotemObject(int objectId)
	{
		for (int id : objectIds)
		{
			if (id == objectId)
			{
				return true;
			}
		}
		return false;
	}

	public static Wood fromLogId(int itemId)
	{
		for (Wood wood : values())
		{
			if (wood.logId == itemId)
			{
				return wood;
			}
		}
		return null;
	}

	public static Wood fromDecorationId(int itemId)
	{
		for (Wood wood : values())
		{
			if (wood.isDecoration(itemId))
			{
				return wood;
			}
		}
		return null;
	}

	public static Wood fromObjectId(int objectId)
	{
		for (Wood wood : values())
		{
			if (wood.isTotemObject(objectId))
			{
				return wood;
			}
		}
		return null;
	}

	public static final Set<Integer> ALL_LOG_IDS;
	public static final Set<Integer> ALL_DECORATION_IDS;

	static
	{
		Set<Integer> logs = new HashSet<>();
		Set<Integer> decorations = new HashSet<>();
		for (Wood wood : values())
		{
			logs.add(wood.logId);
			Arrays.stream(wood.decorationIds).forEach(decorations::add);
		}
		ALL_LOG_IDS = Set.copyOf(logs);
		ALL_DECORATION_IDS = Set.copyOf(decorations);
	}
}
