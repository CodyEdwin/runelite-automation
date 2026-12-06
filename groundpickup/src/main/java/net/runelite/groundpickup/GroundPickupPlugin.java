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
package net.runelite.groundpickup;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.KeyCode;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.PostMenuSort;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@PluginDescriptor(
	name = "Best Ground Item",
	description = "Makes the most valuable item on a stacked ground tile the left-click Take option",
	tags = {"ground", "items", "loot", "price", "pickup", "take", "menu"}
)
public class GroundPickupPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private ItemManager itemManager;

	@Inject
	private GroundPickupConfig config;

	@Provides
	GroundPickupConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GroundPickupConfig.class);
	}

	@Subscribe
	public void onPostMenuSort(PostMenuSort event)
	{
		if (client.isMenuOpen())
		{
			return;
		}

		MenuEntry[] entries = client.getMenu().getMenuEntries();
		Map<Long, MenuEntry> bestEntry = new HashMap<>();
		Map<Long, Long> bestPrice = new HashMap<>();
		Map<Long, Integer> tileCount = new HashMap<>();
		List<MenuEntry> winners = new ArrayList<>();

		for (MenuEntry entry : entries)
		{
			if (!isGroundItem(entry))
			{
				continue;
			}

			long tile = tileKey(entry);
			int itemId = itemId(entry);
			long price = priceOf(itemId);

			tileCount.put(tile, tileCount.getOrDefault(tile, 0) + 1);
			Long previous = bestPrice.get(tile);
			if (previous == null || price > previous)
			{
				bestPrice.put(tile, price);
				bestEntry.put(tile, entry);
			}
		}

		for (Map.Entry<Long, MenuEntry> best : bestEntry.entrySet())
		{
			long tile = best.getKey();
			MenuEntry winner = best.getValue();
			int count = tileCount.getOrDefault(tile, 0);
			boolean apply = count > 1 || !config.onlyWhenStacked();

			for (MenuEntry entry : entries)
			{
				if (isGroundItem(entry) && tileKey(entry) == tile)
				{
					boolean winnerEntry = apply && entry == winner;
					entry.setForceLeftClick(winnerEntry);
					if (winnerEntry)
					{
						winners.add(entry);
					}
				}
			}
		}

		// Shift-click (and the mobile sticky Shift key) executes the top menu entry and can
		// bypass force-left-click. Move the winners to the top of the menu so Shift cannot
		// override the best item. Menu order is bottom-to-top: the last entry is the top one.
		if (client.isKeyPressed(KeyCode.KC_SHIFT) && !winners.isEmpty())
		{
			MenuEntry[] reordered = new MenuEntry[entries.length];
			int index = 0;
			for (MenuEntry entry : entries)
			{
				if (!containsIdentity(winners, entry))
				{
					reordered[index++] = entry;
				}
			}
			for (MenuEntry winner : winners)
			{
				winner.setDeprioritized(false);
				reordered[index++] = winner;
			}
			if (index == entries.length && !sameOrder(entries, reordered))
			{
				client.setMenuEntries(reordered);
			}
		}
	}

	private static boolean containsIdentity(List<MenuEntry> entries, MenuEntry entry)
	{
		for (MenuEntry candidate : entries)
		{
			if (candidate == entry)
			{
				return true;
			}
		}
		return false;
	}

	private static boolean sameOrder(MenuEntry[] a, MenuEntry[] b)
	{
		if (a.length != b.length)
		{
			return false;
		}
		for (int i = 0; i < a.length; i++)
		{
			if (a[i] != b[i])
			{
				return false;
			}
		}
		return true;
	}

	private static boolean isGroundItem(MenuEntry entry)
	{
		MenuAction type = entry.getType();
		return type == MenuAction.GROUND_ITEM_FIRST_OPTION
			|| type == MenuAction.GROUND_ITEM_SECOND_OPTION
			|| type == MenuAction.GROUND_ITEM_THIRD_OPTION
			|| type == MenuAction.GROUND_ITEM_FOURTH_OPTION
			|| type == MenuAction.GROUND_ITEM_FIFTH_OPTION;
	}

	private static int itemId(MenuEntry entry)
	{
		int itemId = entry.getItemId();
		return itemId > 0 ? itemId : entry.getIdentifier();
	}

	private static long tileKey(MenuEntry entry)
	{
		// WorldView + scene tile; ground items on one tile share this key.
		return ((long) entry.getWorldViewId() << 42)
			^ ((long) entry.getParam0() << 21)
			^ entry.getParam1();
	}

	private long priceOf(int itemId)
	{
		if (itemId <= 0)
		{
			return 0;
		}

		if (config.useHighAlch())
		{
			ItemComposition composition = itemManager.getItemComposition(itemId);
			return composition == null ? 0 : composition.getHaPrice();
		}

		long price = itemManager.getItemPrice(itemId);
		if (price <= 0)
		{
			ItemComposition composition = itemManager.getItemComposition(itemId);
			price = composition == null ? 0 : composition.getPrice();
		}
		return price;
	}
}
