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
package net.runelite.rsbuddy.routines;

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InventoryID;

/**
 * Fight Caves bank/inventory checklist for a ranged run (Toxic blowpipe or bow).
 * Pure data + a scan of the live containers; called on the client thread.
 */
final class FightCavesSetup
{
	static final class Row
	{
		final String label;
		final String item;
		final String state;
		final String note;

		Row(String label, String item, String state, String note)
		{
			this.label = label;
			this.item = item;
			this.state = state;
			this.note = note;
		}
	}

	private static final class Gear
	{
		final String label;
		final EquipmentInventorySlot slot;
		final int[] ids;

		Gear(String label, EquipmentInventorySlot slot, int[] ids)
		{
			this.label = label;
			this.slot = slot;
			this.ids = ids;
		}
	}

	private static final class Pot
	{
		final String label;
		final int[] ids;
		final int needed;
		final String note;

		Pot(String label, int[] ids, int needed, String note)
		{
			this.label = label;
			this.ids = ids;
			this.needed = needed;
			this.note = note;
		}
	}

	private static final Gear[] GEAR = {
		new Gear("Head", EquipmentInventorySlot.HEAD, new int[]{
			27226, 27235, 23971, 3749}),
		new Gear("Neck", EquipmentInventorySlot.AMULET, new int[]{
			19547, 19553, 6585, 1704}),
		new Gear("Cape", EquipmentInventorySlot.CAPE, new int[]{
			22109, 10499, 9756, 6570}),
		new Gear("Body", EquipmentInventorySlot.BODY, new int[]{
			27229, 27238, 23975, 4736, 2503}),
		new Gear("Legs", EquipmentInventorySlot.LEGS, new int[]{
			27232, 27241, 23979, 4738, 2497}),
		new Gear("Weapon", EquipmentInventorySlot.WEAPON, new int[]{
			12926, 12924, 25865, 20997, 11785, 9185, 4734, 12788}),
		new Gear("Shield", EquipmentInventorySlot.SHIELD, new int[]{
			21000, 22002, 11926, 23991}),
		new Gear("Ammo", EquipmentInventorySlot.AMMO, new int[]{
			11230, 25849, 811, 11212, 892, 9243}),
		new Gear("Hands", EquipmentInventorySlot.GLOVES, new int[]{
			26235, 7462, 11133}),
		new Gear("Feet", EquipmentInventorySlot.BOOTS, new int[]{
			13237, 29806, 19921, 19924, 19927, 19930, 19933, 19936, 6328}),
		new Gear("Ring", EquipmentInventorySlot.RING, new int[]{
			28310, 25975, 19710, 19550, 11771, 6733}),
	};

	private static final Pot[] POTS = {
		new Pot("Saradomin brews", new int[]{6685, 6687, 6689, 6691}, 6,
			"6 brews (4-dose)"),
		new Pot("Super restores", new int[]{3024, 3026, 3028, 3030}, 8,
			"8 restores (4-dose); 1 restore per 3 brew sips"),
		new Pot("Ranging potions", new int[]{2444, 169, 171, 173, 22461, 22464, 22467, 22470,
			23733, 23736, 23739, 23742}, 2, "2 ranging/bastion/divine ranging"),
		new Pot("Prayer potions (backup)", new int[]{2434, 139, 141, 143}, 2,
			"Optional backup for restores"),
		new Pot("Rune pouch (blood spells)", new int[]{12791}, 1,
			"Optional: Blood Rush/Blur for healing off safespotted Tz-Keks"),
		new Pot("Holy wrench", new int[]{6714}, 1,
			"Optional: +1 prayer per restore dose"),
	};

	private FightCavesSetup()
	{
	}

	static List<Row> scan(Client client)
	{
		List<Row> rows = new ArrayList<>();
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		ItemContainer inv = client.getItemContainer(InventoryID.INV);
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);

		for (Gear gear : GEAR)
		{
			int wornId = wornId(worn, gear.slot);
			if (contains(gear.ids, wornId))
			{
				rows.add(new Row(gear.label, name(client, wornId), "EQUIPPED", ""));
				continue;
			}
			int invId = firstIn(inv, gear.ids);
			if (invId > 0)
			{
				rows.add(new Row(gear.label, name(client, invId), "IN INVENTORY", "equip it"));
				continue;
			}
			int bankId = firstIn(bank, gear.ids);
			if (bankId > 0)
			{
				rows.add(new Row(gear.label, name(client, bankId), "IN BANK", "withdraw + equip"));
				continue;
			}
			rows.add(new Row(gear.label, "-", "MISSING", "no recommended item found"));
		}

		for (Pot pot : POTS)
		{
			int inInv = count(inv, pot.ids);
			int inBank = count(bank, pot.ids);
			String state;
			if (inInv >= pot.needed)
			{
				state = "READY (" + inInv + ")";
			}
			else if (inInv + inBank >= pot.needed)
			{
				state = "IN BANK (" + inBank + ", need " + (pot.needed - inInv) + " more)";
			}
			else
			{
				state = "LOW (" + (inInv + inBank) + "/" + pot.needed + ")";
			}
			rows.add(new Row(pot.label, pot.note, state, ""));
		}

		if (bank == null)
		{
			rows.add(new Row("Bank scan", "Open the bank before scanning", "BANK CLOSED", ""));
		}
		return rows;
	}

	private static int wornId(ItemContainer worn, EquipmentInventorySlot slot)
	{
		return worn == null ? -1 : itemId(worn, slot.getSlotIdx());
	}

	private static int itemId(ItemContainer container, int slot)
	{
		if (container == null)
		{
			return -1;
		}
		Item[] items = container.getItems();
		if (slot < 0 || slot >= items.length || items[slot] == null)
		{
			return -1;
		}
		return items[slot].getId();
	}

	private static boolean contains(int[] ids, int id)
	{
		if (id <= 0)
		{
			return false;
		}
		for (int candidate : ids)
		{
			if (candidate == id)
			{
				return true;
			}
		}
		return false;
	}

	private static int firstIn(ItemContainer container, int[] ids)
	{
		if (container == null)
		{
			return -1;
		}
		for (Item item : container.getItems())
		{
			if (item != null && contains(ids, item.getId()))
			{
				return item.getId();
			}
		}
		return -1;
	}

	private static int count(ItemContainer container, int[] ids)
	{
		if (container == null)
		{
			return 0;
		}
		int count = 0;
		for (Item item : container.getItems())
		{
			if (item != null && contains(ids, item.getId()))
			{
				++count;
			}
		}
		return count;
	}

	private static String name(Client client, int id)
	{
		try
		{
			ItemComposition composition = client.getItemDefinition(id);
			return composition == null ? Integer.toString(id) : composition.getName();
		}
		catch (RuntimeException ex)
		{
			return Integer.toString(id);
		}
	}
}
