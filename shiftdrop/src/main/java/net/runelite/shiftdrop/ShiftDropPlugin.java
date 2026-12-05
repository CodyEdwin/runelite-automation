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
package net.runelite.shiftdrop;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.KeyCode;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.PostMenuSort;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@PluginDescriptor(
	name = "Shift+D Drop",
	description = "Hold Shift and D, then left-click an inventory item to drop it",
	tags = {"inventory", "items", "drop", "hotkey", "shift"}
)
public class ShiftDropPlugin extends Plugin
{
	/**
	 * The client's menu identifier for inventory option 5 ("Drop"/"Destroy").
	 * RuneLite's item ops are offset: identifiers 2-4 are ops 1-3, 6 is op 4,
	 * and 7 is op 5. Identifier 5 is not an item op.
	 */
	private static final int DROP_OPTION_ID = 7;
	private static final String DROP_OPTION = "Drop";

	@Inject
	private Client client;

	@Subscribe
	public void onPostMenuSort(PostMenuSort event)
	{
		if (!client.isKeyPressed(KeyCode.KC_SHIFT) || !client.isKeyPressed(KeyCode.KC_D))
		{
			return;
		}

		final Menu menu = client.getMenu();
		final MenuEntry[] entries = menu.getMenuEntries();

		// Menu entries are ordered bottom to top, so the last entry is what a
		// left click will use. Find the top-most inventory item entry, turn it
		// into "Drop", and make sure it stays on top.
		for (int i = entries.length - 1; i >= 0; --i)
		{
			final MenuEntry entry = entries[i];
			if (!isInventoryItemOp(entry))
			{
				continue;
			}

			entry
				.setOption(DROP_OPTION)
				.setIdentifier(DROP_OPTION_ID)
				.setType(MenuAction.CC_OP)
				.setForceLeftClick(true);

			if (i != entries.length - 1)
			{
				entries[i] = entries[entries.length - 1];
				entries[entries.length - 1] = entry;
				menu.setMenuEntries(entries);
			}

			return;
		}
	}

	private static boolean isInventoryItemOp(MenuEntry entry)
	{
		final MenuAction type = entry.getType();
		if (type != MenuAction.CC_OP && type != MenuAction.CC_OP_LOW_PRIORITY)
		{
			return false;
		}

		final Widget widget = entry.getWidget();
		if (widget == null || WidgetUtil.componentToInterface(widget.getId()) != InterfaceID.INVENTORY)
		{
			return false;
		}

		return entry.getItemId() > 0;
	}
}
