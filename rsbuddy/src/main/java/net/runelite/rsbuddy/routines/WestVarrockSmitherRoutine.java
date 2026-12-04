/*
 * Copyright (c) 2026, reich
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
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

import java.awt.event.KeyEvent;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.widgets.Widget;
import net.runelite.rsbuddy.input.GameInput;
import net.runelite.rsbuddy.inventory.Inventory;
import net.runelite.rsbuddy.routine.RoutineContext;
import net.runelite.rsbuddy.routine.TaskRoutine;

/**
 * Smiths bars into the selected item at the anvil across from the Varrock west
 * bank. Withdraws the bars, walks to the anvil, chooses the item and quantity,
 * waits for the batch, then banks the products and repeats.
 * <p>
 * Every action waits a random 300-8000 ms, so clicks and key presses are never
 * sent back to back.
 */
public final class WestVarrockSmitherRoutine extends TaskRoutine
{
	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(WestVarrockSmitherRoutine.class);

	private static final WorldPoint ANVIL_TILE = new WorldPoint(3188, 3426, 0);
	private static final int BANK_SEARCH_DISTANCE = 25;
	private static final int ANVIL_SEARCH_DISTANCE = 20;
	private static final int ANVIL_REACH = 4;
	private static final int BANK_LOAD_TICKS = 4;
	private static final int DEPOSIT_ATTEMPTS = 6;
	private static final int WITHDRAW_FAIL_LIMIT = 8;
	private static final int MENU_WAIT_TICKS = 12;
	private static final int MENU_ATTEMPTS = 4;
	private static final int RESTART_LIMIT = 6;
	private static final int LEVEL_UP_CLICK_ATTEMPTS = 3;
	private static final long ACTION_DELAY_MIN_MS = 300L;
	private static final long ACTION_DELAY_MAX_MS = 8000L;

	/** Metal choices. Names match the plugin's WestVarrockSmithMetal. */
	enum Metal
	{
		BRONZE(ItemID.BRONZE_BAR),
		IRON(ItemID.IRON_BAR),
		STEEL(ItemID.STEEL_BAR),
		MITHRIL(ItemID.MITHRIL_BAR),
		ADAMANT(ItemID.ADAMANTITE_BAR),
		RUNE(ItemID.RUNITE_BAR);

		private final int barId;

		Metal(int barId)
		{
			this.barId = barId;
		}
	}

	/** Item choices. Product ids follow the metal order above. */
	enum Item
	{
		DAGGER("Dagger", 1, 1205, 1203, 1207, 1209, 1211, 1213),
		SWORD("Sword", 1, 1277, 1279, 1281, 1285, 1287, 1289),
		LONGSWORD("Longsword", 2, 1291, 1293, 1295, 1299, 1301, 1303),
		TWO_HANDED_SWORD("2h sword", 3, 1307, 1309, 1311, 1315, 1317, 1319),
		SCIMITAR("Scimitar", 2, 1321, 1323, 1325, 1329, 1331, 1333),
		MACE("Mace", 1, 1422, 1420, 1424, 1428, 1430, 1432),
		WARHAMMER("Warhammer", 3, 1337, 1335, 1339, 1343, 1345, 1347),
		AXE("Axe", 1, 1351, 1349, 1353, 1355, 1357, 1359),
		BATTLEAXE("Battleaxe", 3, 1375, 1363, 1365, 1369, 1371, 1373),
		CLAWS("Claws", 2, 3095, 3096, 3097, 3099, 3100, 3101),
		CHAINBODY("Chainbody", 3, 1103, 1101, 1105, 1109, 1111, 1113),
		PLATELEGS("Platelegs", 3, 1075, 1067, 1069, 1071, 1073, 1079),
		PLATESKIRT("Plateskirt", 3, 1087, 1081, 1083, 1085, 1091, 1093),
		PLATEBODY("Platebody", 5, 1117, 1115, 1119, 1121, 1123, 1127),
		MED_HELM("Med helm", 1, 1139, 1137, 1141, 1143, 1145, 1147),
		FULL_HELM("Full helm", 2, 1155, 1153, 1157, 1159, 1161, 1163),
		SQ_SHIELD("Sq shield", 2, 1173, 1175, 1177, 1181, 1183, 1185),
		KITESHIELD("Kiteshield", 3, 1189, 1191, 1193, 1197, 1199, 1201),
		KEEL_PARTS("Keel parts", 5, 31999, 32002, 32005, 32008, 32011, 32014),
		LARGE_KEEL_PARTS("Large keel parts", 5, true, 32020, 32023, 32026, 32029, 32032, 32035);

		private final String label;
		private final int bars;
		private final boolean keelPartsInput;
		private final int[] productIds;

		Item(String label, int bars, int... productIds)
		{
			this(label, bars, false, productIds);
		}

		Item(String label, int bars, boolean keelPartsInput, int... productIds)
		{
			this.label = label;
			this.bars = bars;
			this.keelPartsInput = keelPartsInput;
			this.productIds = productIds;
		}

		int productId(Metal metal)
		{
			return productIds[metal.ordinal()];
		}

		int ingredientId(Metal metal)
		{
			return keelPartsInput ? KEEL_PARTS.productId(metal) : metal.barId;
		}

		boolean usesKeelParts()
		{
			return keelPartsInput;
		}
	}

	private enum Phase
	{
		BANK,
		ANVIL,
		WAIT_MENU,
		CHOOSE_ITEM,
		SMITHING
	}

	private enum BankStage
	{
		DEPOSIT,
		WITHDRAW,
		LEAVE
	}

	private final Metal metal;
	private final Item item;
	private final SkillInterruptWatcher interruptWatcher = new SkillInterruptWatcher(Skill.SMITHING);

	private Phase phase;
	private BankStage bankStage;
	private int itemsToMake;
	private int tripStartInput = -1;

	private int bankTicks;
	private int depositAttempts;
	private int withdrawFailures;
	private int leaveAttempts;
	private int bankAnvilAttempts;
	private int menuWaitTicks;
	private int menuAttempts;
	private int quantityAttempts;
	private int levelUpAttempts;
	private int restarts;

	private boolean optionPressed;
	private boolean anvilClicked;
	private boolean quantityClicked;
	private int lastInputCount = -1;
	private long nextActionAt;

	public WestVarrockSmitherRoutine()
	{
		this(Metal.STEEL.name(), Item.KEEL_PARTS.name());
	}

	/**
	 * @param metalName a {@link Metal} name
	 * @param itemName an {@link Item} name
	 */
	public WestVarrockSmitherRoutine(String metalName, String itemName)
	{
		super("West Varrock Smither",
			"Smiths bars at the anvil across from the Varrock west bank, banking the products.");
		this.metal = parseMetal(metalName);
		this.item = parseItem(itemName);
	}

	private static Metal parseMetal(String name)
	{
		try
		{
			return name == null ? Metal.STEEL : Metal.valueOf(name);
		}
		catch (IllegalArgumentException ex)
		{
			return Metal.STEEL;
		}
	}

	private static Item parseItem(String name)
	{
		try
		{
			return name == null ? Item.KEEL_PARTS : Item.valueOf(name);
		}
		catch (IllegalArgumentException ex)
		{
			return Item.KEEL_PARTS;
		}
	}

	@Override
	public boolean useFastMouse()
	{
		return true;
	}

	@Override
	protected void setup()
	{
		phase = null;
		bankStage = BankStage.DEPOSIT;
		itemsToMake = 0;
		tripStartInput = -1;
		bankTicks = 0;
		depositAttempts = 0;
		withdrawFailures = 0;
		leaveAttempts = 0;
		bankAnvilAttempts = 0;
		menuWaitTicks = 0;
		menuAttempts = 0;
		quantityAttempts = 0;
		levelUpAttempts = 0;
		restarts = 0;
		optionPressed = false;
		anvilClicked = false;
		quantityClicked = false;
		lastInputCount = -1;
		nextActionAt = System.nanoTime() + randomActionDelayNanos();
		setPhase(Phase.BANK, "started: " + metal.name() + " " + item.name());
		setStatus("Ready: " + metal.name() + " " + item.name());
		actions.allowWithBankOpen("anvil");

		task("dismiss level up", this::levelUpOpen, this::dismissLevelUp);
		task("bank", () -> phase == Phase.BANK, this::bankStep);
		task("anvil", () -> phase == Phase.ANVIL, this::goToAnvil);
		task("anvil menu", () -> phase == Phase.WAIT_MENU || phase == Phase.CHOOSE_ITEM, this::menuStep);
		task("smithing", () -> phase == Phase.SMITHING, this::smithingStep);
	}

	private void setPhase(Phase next, String reason)
	{
		if (next != phase)
		{
			log.info("[WestVarrockSmither] {} -> {}: {}", phase, next, reason);
			phase = next;
			menuWaitTicks = 0;
			menuAttempts = 0;
			quantityAttempts = 0;
			optionPressed = false;
			quantityClicked = false;
			leaveAttempts = 0;
			bankAnvilAttempts = 0;
		}
	}

	private void stop(String reason)
	{
		log.info("[WestVarrockSmither] halting: {}", reason);
		super.halt("Stopped: " + reason);
	}

	// ----------------------------------------------------------------- bank

	private void bankStep()
	{
		RoutineContext context = getContext();
		Inventory inventory = context.getInventory();

		if (makeMenuOpen())
		{
			enterMenu();
			return;
		}

		if (bankStage == BankStage.LEAVE)
		{
			if (!actions.bankOpen())
			{
				setPhase(Phase.ANVIL, "bank closed, going to the anvil");
				setStatus("Walking to the anvil");
				return;
			}

			// The anvil is usually visible across the street even with the
			// bank open. Click it first; only close the bank if it is covered.
			TileObject anvil = findAnvil();
			if (anvil != null && context.getInput().objectCenter(anvil) != null
				&& bankAnvilAttempts < 8)
			{
				if (!actionReady())
				{
					setStatus("Clicking the anvil with the bank open");
					return;
				}

				++bankAnvilAttempts;
				if (actions.clickObject(anvil, "anvil", new String[]{"smith"}, "anvil"))
				{
					bankAnvilAttempts = 0;
					anvilClicked = true;
					setPhase(Phase.WAIT_MENU, "clicked the anvil with the bank open");
					menuWaitTicks = 0;
				}
				else
				{
					setStatus("Clicking the anvil with the bank open");
				}
				actionDone();
				return;
			}

			bankAnvilAttempts = 0;
			closeBankForAnvil(context);
			return;
		}

		if (!actions.bankOpen())
		{
			if (actionReady())
			{
				actions.openNearestBank(BANK_SEARCH_DISTANCE, true);
				actionDone();
			}
			return;
		}

		++bankTicks;

		switch (bankStage)
		{
			case DEPOSIT:
				deposit(context, inventory);
				break;
			case WITHDRAW:
				withdraw(context, inventory);
				break;
			default:
				break;
		}
	}

	private void deposit(RoutineContext context, Inventory inventory)
	{
		// A locked hammer keeps slot 1 filled, so the inventory is never completely
		// empty. Treat the deposit as done once no inputs or products are left.
		if (hasSmitherItems(inventory))
		{
			if (depositAttempts >= DEPOSIT_ATTEMPTS)
			{
				stop("Deposit inventory did not clear the inputs or products (are they in a locked slot?)");
				return;
			}

			Widget deposit = context.getTargets().findWidget(InterfaceID.Bankmain.DEPOSITINV).orElse(null);
			GameInput input = context.getInput();
			if (deposit != null && !input.isBusy())
			{
				if (actionReady())
				{
					if (input.click(deposit))
					{
						++depositAttempts;
					}
					actionDone();
				}
			}
			setStatus("Depositing");
			return;
		}

		tripStartInput = -1;
		itemsToMake = 0;
		if (!planTrip(context, inventory))
		{
			return;
		}

		bankStage = BankStage.WITHDRAW;
		bankTicks = 0;
		depositAttempts = 0;
		withdrawFailures = 0;
		setStatus("Withdrawing " + ingredientName());
	}

	private boolean planTrip(RoutineContext context, Inventory inventory)
	{
		ItemContainer bank = context.getClient().getItemContainer(InventoryID.BANK);
		if (bank == null)
		{
			setStatus("Waiting for the bank items");
			return false;
		}

		int available = bank.count(item.ingredientId(metal));
		int maxBySlots = inventory.getEmptySlots() / item.bars;

		if (available < item.bars)
		{
			if (bankTicks < BANK_LOAD_TICKS)
			{
				setStatus("Waiting for the bank items");
				return false;
			}
			stop("bank has no " + ingredientName() + " for a "
				+ item.label.toLowerCase(Locale.ROOT));
			return false;
		}

		if (maxBySlots <= 0)
		{
			stop("not enough free inventory slots for a " + item.label.toLowerCase(Locale.ROOT));
			return false;
		}

		return true;
	}

	private void withdraw(RoutineContext context, Inventory inventory)
	{
		int ingredientId = item.ingredientId(metal);
		int held = inventory.countItem(ingredientId);
		if (held < item.bars)
		{
			// The bank's left click is expected to be Withdraw-All, so fill
			// the inventory in one click. For large keel parts this also
			// removes a whole inventory of small keel parts.
			GameInput input = context.getInput();
			if (!actionReady())
			{
				setStatus("Withdrawing " + ingredientName());
				return;
			}

			if (input.clickBankItem(ingredientId))
			{
				withdrawFailures = 0;
			}
			else if (++withdrawFailures >= WITHDRAW_FAIL_LIMIT)
			{
				stop("could not withdraw " + ingredientName()
					+ " (set its bank left click to Withdraw-All and keep it in the first tab)");
				return;
			}

			actionDone();
			setStatus("Withdrawing " + ingredientName());
			return;
		}

		bankStage = BankStage.LEAVE;
		bankTicks = 0;
		leaveAttempts = 0;
		setStatus("Leaving the bank with " + ingredientName());
	}

	// ---------------------------------------------------------------- anvil

	private void goToAnvil()
	{
		if (makeMenuOpen())
		{
			enterMenu();
			return;
		}

		if (actions.bankOpen())
		{
			closeBankForAnvil(getContext());
			return;
		}

		if (anvilClicked && !actions.isMoving() && atAnvil())
		{
			// The large keel metal menu can open without being recognised
			// here; once the character reaches the anvil, press the key.
			setPhase(Phase.CHOOSE_ITEM, "at the anvil, pressing the item key");
			return;
		}

		if (!actionReady())
		{
			setStatus("Walking to the anvil");
			return;
		}

		if (actions.goAndClick(this::findAnvil, ANVIL_TILE, "anvil",
			new String[]{"smith"}, "anvil", ANVIL_REACH))
		{
			anvilClicked = true;
			setPhase(Phase.WAIT_MENU, "clicked the anvil");
			menuWaitTicks = 0;
		}
		else
		{
			setStatus("Walking to the anvil");
		}
		actionDone();
	}

	private void closeBankForAnvil(RoutineContext context)
	{
		if (!actionReady())
		{
			setStatus("Closing the bank to reach the anvil");
			return;
		}

		if (++leaveAttempts > 4)
		{
			context.getInput().closeInterface(InterfaceID.Bankmain.UNIVERSE);
		}
		else if (actions.pressKey(KeyEvent.VK_ESCAPE))
		{
			// Key sent; the random action gap below spaces the next attempt.
		}
		actionDone();
		setStatus("Closing the bank to reach the anvil");
	}

	private TileObject findAnvil()
	{
		return getContext().getTargets().findObject(ObjectID.ANVIL, ANVIL_SEARCH_DISTANCE)
			.orElseGet(() -> getContext().getTargets()
				.findObject("Anvil", "Smith", ANVIL_SEARCH_DISTANCE).orElse(null));
	}

	private void menuStep()
	{
		RoutineContext context = getContext();
		boolean menuOpen = makeMenuOpen();

		if (phase == Phase.WAIT_MENU)
		{
			if (menuOpen)
			{
				enterMenu();
				return;
			}
			if (anvilClicked && !actions.isMoving() && atAnvil())
			{
				if (++menuWaitTicks >= 2)
				{
					setPhase(Phase.CHOOSE_ITEM, "at the anvil, pressing the item key");
				}
				return;
			}
			if (++menuWaitTicks >= MENU_WAIT_TICKS)
			{
				setPhase(Phase.ANVIL, "the anvil menu did not open");
			}
			return;
		}

		if (!menuOpen)
		{
			if (phase == Phase.CHOOSE_ITEM && !optionPressed)
			{
				// Fallback for the large keel menu: after reaching the anvil,
				// press the key even if its interface was not recognised.
				if (++menuWaitTicks < 2)
				{
					setStatus("Waiting for the anvil menu");
					return;
				}
				GameInput input = context.getInput();
				int key = itemKey();
				if (!input.isBusy() && actionReady())
				{
					if (input.pressKey(key))
					{
						optionPressed = true;
					}
					actionDone();
				}
				setStatus("Pressing " + itemKeyLabel() + " for " + productName(context));
				return;
			}
			if (optionPressed)
			{
				startSmithing();
			}
			else if (++menuWaitTicks >= MENU_WAIT_TICKS)
			{
				setPhase(Phase.ANVIL, "the anvil menu closed before an item was chosen");
			}
			return;
		}

		if (!optionPressed)
		{
			GameInput input = context.getInput();
			int key = itemKey();
			if (!input.isBusy() && actionReady())
			{
				if (input.pressKey(key))
				{
					optionPressed = true;
				}
				actionDone();
			}
			setStatus("Pressing " + itemKeyLabel() + " for " + productName(context));
			return;
		}

		Widget quantity = findQuantityButton();
		GameInput input = context.getInput();
		if (!quantityClicked)
		{
			if (quantity == null || quantity.isHidden())
			{
				if (++quantityAttempts >= MENU_ATTEMPTS)
				{
					stop("the anvil menu has no All button");
				}
				setStatus("Choosing All");
				return;
			}

			if (!input.isBusy() && actionReady())
			{
				if (input.click(quantity))
				{
					quantityClicked = true;
				}
				actionDone();
			}
			setStatus("Choosing All");
			return;
		}

		if (!input.isBusy() && actionReady())
		{
			if (quantity != null && !quantity.isHidden())
			{
				input.click(quantity);
			}
			actionDone();
			if (++menuAttempts >= MENU_ATTEMPTS)
			{
				stop("the anvil menu did not start");
			}
		}
	}

	private void enterMenu()
	{
		setPhase(Phase.CHOOSE_ITEM, "anvil menu open");
		menuWaitTicks = 0;
		menuAttempts = 0;
		quantityAttempts = 0;
		optionPressed = false;
		quantityClicked = false;
		levelUpAttempts = 0;
		setStatus("Choosing " + productName(getContext()));
	}

	private void startSmithing()
	{
		optionPressed = false;
		anvilClicked = false;
		quantityClicked = false;
		menuAttempts = 0;
		quantityAttempts = 0;

		int held = getContext().getInventory().countItem(item.ingredientId(metal));
		if (tripStartInput < 0)
		{
			tripStartInput = held;
			int fromInventory = held / item.bars;
			itemsToMake = fromInventory;
		}

		lastInputCount = held;
		interruptWatcher.reset(getContext().getClient());
		setPhase(Phase.SMITHING, "item chosen, smithing");
		setStatus("Smithing " + productName(getContext()));
	}

	private void smithingStep()
	{
		RoutineContext context = getContext();
		if (makeMenuOpen())
		{
			enterMenu();
			return;
		}

		Inventory inventory = context.getInventory();
		int held = inventory.countItem(item.ingredientId(metal));
		int usedFromTrip = tripStartInput < 0 ? 0 : tripStartInput - held;
		boolean batchDone = held < item.bars
			|| (itemsToMake > 0 && usedFromTrip >= itemsToMake * item.bars);
		if (batchDone)
		{
			bankStage = BankStage.DEPOSIT;
			bankTicks = 0;
			depositAttempts = 0;
			tripStartInput = -1;
			itemsToMake = 0;
			restarts = 0;
			setPhase(Phase.BANK, "trip complete, banking");
			setStatus("Walking back to the bank");
			return;
		}

		Player player = context.getPlayer();
		boolean animating = player != null && player.getAnimation() != -1;
		boolean usedInput = lastInputCount >= 0 && held < lastInputCount;
		lastInputCount = held;
		if (usedInput)
		{
			restarts = 0;
		}

		String interrupt = interruptWatcher.update(context.getClient(), animating, usedInput);
		if (interrupt == null)
		{
			setStatus("Smithing " + productName(context) + " (" + held + " " + ingredientName() + " left)");
			return;
		}

		if (++restarts > RESTART_LIMIT)
		{
			stop("smithing keeps stopping with input left");
			return;
		}

		setPhase(Phase.ANVIL, "restart: " + interrupt);
		setStatus("Restarting the anvil");
	}

	// -------------------------------------------------------------- helpers

	private boolean atAnvil()
	{
		WorldPoint location = getContext().getPlayerLocation();
		return location != null && location.distanceTo2D(ANVIL_TILE) <= ANVIL_REACH;
	}

	/** @return true once the random delay after the previous action has passed */
	private boolean actionReady()
	{
		return System.nanoTime() >= nextActionAt;
	}

	/** Starts the random 300-8000 ms gap before the next action. */
	private void actionDone()
	{
		nextActionAt = System.nanoTime() + randomActionDelayNanos();
	}

	/** Random delay inside (300 ms, 8000 ms), never a round value. */
	private static long randomActionDelayNanos()
	{
		ThreadLocalRandom random = ThreadLocalRandom.current();
		long nanos;
		do
		{
			nanos = random.nextLong(ACTION_DELAY_MIN_MS * 1_000_000L + 1, ACTION_DELAY_MAX_MS * 1_000_000L);
		}
		while (nanos % 100_000_000L == 0 || (nanos / 1_000_000L) % 100 == 0);
		return nanos;
	}

	private boolean makeMenuOpen()
	{
		// Standard anvil items use the Smithing interface. Large keel parts
		// use its metal-choice make menu, which can be the generic Skillmulti
		// interface used by fletching, cooking and gem cutting. Check loaded
		// widgets directly: some menu roots report themselves as hidden while
		// their children are visible.
		return menuWidget(InterfaceID.Smithing.UNIVERSE)
			|| menuWidget(InterfaceID.Smithing.FRAME)
			|| menuWidget(InterfaceID.Smithing.MAKE_ALL)
			|| menuWidget(InterfaceID.Skillmulti.UNIVERSE)
			|| menuWidget(InterfaceID.Skillmulti.QUANTITIES)
			|| menuWidget(InterfaceID.Skillmulti.ALL);
	}

	private boolean menuWidget(int widgetId)
	{
		return getContext().getClient().getWidget(widgetId) != null;
	}

	private Widget findQuantityButton()
	{
		Widget quantity = getContext().getTargets().findWidget(InterfaceID.Smithing.MAKE_ALL).orElse(null);
		if (quantity == null || quantity.isHidden())
		{
			quantity = getContext().getTargets().findWidget(InterfaceID.Skillmulti.ALL).orElse(null);
		}
		return quantity;
	}

	private int itemKey()
	{
		return item.usesKeelParts() ? KeyEvent.VK_1 + metal.ordinal() : KeyEvent.VK_SPACE;
	}

	private String itemKeyLabel()
	{
		return item.usesKeelParts() ? Integer.toString(metal.ordinal() + 1) : "Space";
	}

	private boolean hasSmitherItems(Inventory inventory)
	{
		int productId = item.productId(metal);
		int ingredientId = item.ingredientId(metal);
		for (net.runelite.api.Item inventoryItem : inventory.getItems())
		{
			if (inventoryItem != null
				&& (inventoryItem.getId() == ingredientId || inventoryItem.getId() == productId))
			{
				return true;
			}
		}
		return false;
	}

	private String ingredientName()
	{
		return item.usesKeelParts() ? "keel parts"
			: metal.name().toLowerCase(Locale.ROOT) + " bars";
	}

	private String productName(RoutineContext context)
	{
		int productId = item.productId(metal);
		ItemComposition composition = context.getClient().getItemDefinition(productId);
		String name = composition == null ? null : composition.getName();
		return name != null ? name : metal.name() + " " + item.label;
	}

	private boolean levelUpOpen()
	{
		Widget dialog = getContext().getClient().getWidget(InterfaceID.LevelupDisplay.UNIVERSE);
		return dialog != null && !dialog.isHidden();
	}

	private void dismissLevelUp()
	{
		RoutineContext context = getContext();
		GameInput input = context.getInput();
		if (!input.isBusy() && actionReady())
		{
			Widget cont = context.getClient().getWidget(InterfaceID.LevelupDisplay.CONTINUE);
			boolean clicked = ++levelUpAttempts <= LEVEL_UP_CLICK_ATTEMPTS
				&& cont != null && !cont.isHidden() && input.click(cont);
			if (!clicked)
			{
				input.pressKey(KeyEvent.VK_SPACE);
			}
			actionDone();
		}
		setStatus("Dismissing level up");
	}

	@Override
	public List<String> getOverlayLines()
	{
		return Arrays.asList(
			"Status: " + getStatus(),
			"Metal: " + metal.name() + " | Item: " + item.label,
			"State: " + (phase == null ? "-" : phase.name()) + " | Input left: "
				+ (lastInputCount < 0 ? "-" : lastInputCount));
	}
}
