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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Prayer;
import net.runelite.api.Skill;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.rsbuddy.routine.RoutineSetting;
import net.runelite.rsbuddy.routine.TaskRoutine;

/**
 * Ranged Fight Caves run: waits on the setup screen, enters the cave, protects
 * against the correct style, drinks brews/restores/ranging potions and fights
 * the waves in the wiki kill order. On wave 63 it prayer-flicks Jad from his
 * animations and tags the healers once each before finishing him.
 */
public final class FightCavesRoutine extends TaskRoutine
{
	private static final int FIGHT_CAVE_REGION = 9551;
	private static final long RANGING_POTION_COOLDOWN_MS = 4 * 60 * 1000L;

	private static final int TZ_KIH_A = 3116;
	private static final int TZ_KIH_B = 3117;
	private static final int TZ_KEK_A = 3118;
	private static final int TZ_KEK_B = 3119;
	private static final int TZ_KEK_SPAWN = 3120;
	private static final int TOK_XIL_A = 3121;
	private static final int TOK_XIL_B = 3122;
	private static final int YT_MEJKOT_A = 3123;
	private static final int YT_MEJKOT_B = 3124;
	private static final int KET_ZEK_A = 3125;
	private static final int KET_ZEK_B = 3126;
	private static final int TZTOK_JAD = 3127;
	private static final int YT_HURKOT = 3128;

	private static final int[] CRAWLERS = {
		TZ_KIH_A, TZ_KIH_B, TZ_KEK_A, TZ_KEK_B, TZ_KEK_SPAWN,
		TOK_XIL_A, TOK_XIL_B, YT_MEJKOT_A, YT_MEJKOT_B, KET_ZEK_A, KET_ZEK_B};

	private static final int[] BREWS = {6685, 6687, 6689, 6691};
	private static final int[] RESTORES = {3024, 3026, 3028, 3030};
	private static final int[] PRAYER_POTS = {2434, 139, 141, 143};
	private static final int[] RANGING_POTS = {2444, 169, 171, 173};
	private static final int[] BASTION_POTS = {22461, 22464, 22467, 22470};
	private static final int[] DIVINE_RANGING = {23733, 23736, 23739, 23742};

	private volatile FightCavesSetupWindow window;
	private volatile boolean armed;
	private int brewsSinceRestore;
	private long lastRangingPotionAt;
	private long lastSipAt;
	private long lastTabClickAt;
	private long lastPrayerClickAt;
	private Prayer lastPrayer;
	private final Set<Integer> taggedHealers = new HashSet<>();
	private String targetName = "-";
	private String prayerName = "-";

	public FightCavesRoutine()
	{
		super("Fight Caves", "Ranged Fight Caves: setup check, wave combat, potions and Jad prayer switching.");
	}

	@Override
	public List<RoutineSetting> getRoutineSettings()
	{
		return Arrays.asList(
			RoutineSetting.integer("fightCavesEatAt", "Eat at HP %", "Drink a brew at or below this HP percentage", 55),
			RoutineSetting.integer("fightCavesPrayAt", "Restore at prayer", "Drink a restore at or below this prayer points", 20),
			RoutineSetting.bool("fightCavesAutoPray", "Auto protection prayers", "Switch Protect from Magic/Missiles/Melee automatically", true),
			RoutineSetting.bool("fightCavesAutoEnter", "Auto enter cave", "Click a nearby Cave entrance with Enter when outside", true));
	}

	@Override
	protected void setup()
	{
		if (window == null)
		{
			window = new FightCavesSetupWindow();
			FightCavesSetupWindow current = window;
			SwingUtilities.invokeLater(() -> current.setVisible(true));
		}

		task("setup", () -> !armed, this::tickSetup);
		task("enter", () -> !inCave(), this::enterCave);
		task("jad", () -> jad() != null, this::tickJad);
		task("eat", () -> hpPercent() <= integer("fightCavesEatAt") && (hasPotion(BREWS) || hasPotion(RESTORES)), this::eat);
		task("restore", () -> prayerPoints() <= integer("fightCavesPrayAt") && (hasPotion(RESTORES) || hasPotion(PRAYER_POTS)), this::drinkRestore);
		task("ranging", () -> needsRangingPotion() && hasPotion(RANGING_POTS), this::drinkRangingPotion);
		task("protect", () -> bool("fightCavesAutoPray"), this::tickProtection);
		task("attack", () -> true, this::tickAttack);
	}

	@Override
	protected void onStop()
	{
		FightCavesSetupWindow current = window;
		window = null;
		if (current != null)
		{
			SwingUtilities.invokeLater(current::dispose);
		}
	}

	private void tickSetup()
	{
		FightCavesSetupWindow current = window;
		if (current == null)
		{
			current = new FightCavesSetupWindow();
			window = current;
			FightCavesSetupWindow shown = current;
			SwingUtilities.invokeLater(() -> shown.setVisible(true));
		}
		if (current.consumeScanRequest())
		{
			try
			{
				current.setReport(FightCavesSetup.scan(client()));
			}
			catch (RuntimeException ex)
			{
				current.scanFailed("Scan failed: " + ex.getMessage());
			}
		}
		if (current.isReady())
		{
			armed = true;
			SwingUtilities.invokeLater(current::dispose);
			window = null;
			setStatus("Setup confirmed - heading into the cave");
		}
		else
		{
			setStatus("Waiting on the setup screen");
		}
	}

	private void enterCave()
	{
		if (!bool("fightCavesAutoEnter"))
		{
			setStatus("Enter the Fight Cave manually");
			return;
		}

		java.util.Optional<GameObject> entrance = getContext().getTargets().findObject("Cave entrance", "Enter", 15);
		if (!entrance.isPresent())
		{
			entrance = getContext().getTargets().findObject("Cave", "Enter", 15);
		}
		if (!entrance.isPresent())
		{
			setStatus("Walk to the Fight Cave entrance in Mor Ul Rek");
			return;
		}

		GameObject cave = entrance.get();
		if (actions.goAndClick(() -> cave, null, "cave", new String[]{"enter"}, "", 8))
		{
			setStatus("Entering the Fight Cave");
		}
	}

	private void tickJad()
	{
		NPC jad = jad();
		if (jad == null)
		{
			return;
		}

		boolean meleeRange = player() != null && player().getWorldLocation() != null
			&& jad.getWorldLocation() != null
			&& player().getWorldLocation().distanceTo(jad.getWorldLocation()) <= 2;
		int animation = jad.getAnimation();
		if (meleeRange && animation != AnimationID.LORDMAGMUS_FIRE && animation != AnimationID.LORDMAGMUS_SMASH)
		{
			pray(Prayer.PROTECT_FROM_MELEE, "protect from melee");
		}
		else if (animation == AnimationID.LORDMAGMUS_FIRE)
		{
			pray(Prayer.PROTECT_FROM_MAGIC, "protect from magic");
		}
		else if (animation == AnimationID.LORDMAGMUS_SMASH)
		{
			pray(Prayer.PROTECT_FROM_MISSILES, "protect from missiles");
		}

		if (hpPercent() <= integer("fightCavesEatAt"))
		{
			eat();
			return;
		}
		if (prayerPoints() <= integer("fightCavesPrayAt"))
		{
			drinkRestore();
			return;
		}

		NPC healer = untaggedHealer(jad);
		if (healer != null)
		{
			taggedHealers.add(healer.getIndex());
			attack(healer, "healer");
			return;
		}

		if (player() != null && player().getInteracting() != jad)
		{
			attack(jad, "Jad");
		}
	}

	private void tickProtection()
	{
		if (anyAlive(KET_ZEK_A, KET_ZEK_B))
		{
			pray(Prayer.PROTECT_FROM_MAGIC, "protect from magic");
		}
		else if (anyAlive(TOK_XIL_A, TOK_XIL_B))
		{
			pray(Prayer.PROTECT_FROM_MISSILES, "protect from missiles");
		}
		else if (nearbyMelee())
		{
			pray(Prayer.PROTECT_FROM_MELEE, "protect from melee");
		}
	}

	private void tickAttack()
	{
		NPC target = bestTarget();
		if (target == null)
		{
			targetName = "-";
			setStatus("Wave clear - waiting for the next spawn");
			return;
		}
		targetName = nameOf(target);
		if (player() == null || player().getInteracting() != target)
		{
			attack(target, targetName);
		}
	}

	private NPC bestTarget()
	{
		NPC best = null;
		int bestRank = Integer.MAX_VALUE;
		double bestDistance = Double.MAX_VALUE;
		if (player() == null || player().getWorldLocation() == null)
		{
			return null;
		}

		for (NPC npc : client().getNpcs())
		{
			if (npc == null || npc.isDead() || npc.getWorldLocation() == null)
			{
				continue;
			}
			int rank = rank(npc.getId());
			if (rank == Integer.MAX_VALUE)
			{
				continue;
			}
			double distance = player().getWorldLocation().distanceTo(npc.getWorldLocation());
			if (distance > 15)
			{
				continue;
			}
			if (rank < bestRank || (rank == bestRank && distance < bestDistance))
			{
				best = npc;
				bestRank = rank;
				bestDistance = distance;
			}
		}
		return best;
	}

	private static int rank(int npcId)
	{
		switch (npcId)
		{
			case TZ_KIH_A:
			case TZ_KIH_B:
				return 1;
			case TOK_XIL_A:
			case TOK_XIL_B:
				return 2;
			case KET_ZEK_A:
			case KET_ZEK_B:
				return 3;
			case YT_MEJKOT_A:
			case YT_MEJKOT_B:
				return 4;
			case TZ_KEK_A:
			case TZ_KEK_B:
			case TZ_KEK_SPAWN:
				return 5;
			default:
				return Integer.MAX_VALUE;
		}
	}

	private NPC untaggedHealer(NPC jad)
	{
		if (player() == null || player().getWorldLocation() == null)
		{
			return null;
		}
		for (NPC npc : client().getNpcs())
		{
			if (npc != null && npc.getId() == YT_HURKOT && !npc.isDead()
				&& npc.getWorldLocation() != null && !taggedHealers.contains(npc.getIndex())
				&& player().getWorldLocation().distanceTo(npc.getWorldLocation()) <= 15)
			{
				return npc;
			}
		}
		return null;
	}

	private boolean anyAlive(int... ids)
	{
		for (NPC npc : client().getNpcs())
		{
			if (npc == null || npc.isDead())
			{
				continue;
			}
			for (int id : ids)
			{
				if (npc.getId() == id)
				{
					return true;
				}
			}
		}
		return false;
	}

	private boolean nearbyMelee()
	{
		if (player() == null || player().getWorldLocation() == null)
		{
			return false;
		}
		for (NPC npc : client().getNpcs())
		{
			if (npc != null && !npc.isDead() && (npc.getId() == YT_MEJKOT_A || npc.getId() == YT_MEJKOT_B)
				&& npc.getWorldLocation() != null
				&& player().getWorldLocation().distanceTo(npc.getWorldLocation()) <= 2)
			{
				return true;
			}
		}
		return false;
	}

	private boolean inCave()
	{
		for (int region : client().getMapRegions())
		{
			if (region == FIGHT_CAVE_REGION)
			{
				return true;
			}
		}
		return jad() != null || bestTarget() != null;
	}

	private NPC jad()
	{
		for (NPC npc : client().getNpcs())
		{
			if (npc != null && npc.getId() == TZTOK_JAD && !npc.isDead())
			{
				return npc;
			}
		}
		return null;
	}

	private boolean pray(Prayer prayer, String action)
	{
		long now = System.currentTimeMillis();
		if (client().isPrayerActive(prayer))
		{
			prayerName = action;
			lastPrayer = prayer;
			return true;
		}
		// The varbit needs a tick to update after a click. Clicking again in that gap
		// would toggle the prayer straight back off.
		if (prayer == lastPrayer && now - lastPrayerClickAt < 1500)
		{
			prayerName = action;
			return true;
		}
		if (!ensurePrayerTab())
		{
			prayerName = action + " (opening prayer tab)";
			return false;
		}

		Widget widget = findPrayerWidget(action);
		if (widget != null)
		{
			boolean clicked = actions.clickWidget(widget, "prayer " + action, new String[]{"activate"}, "");
			prayerName = action;
			if (clicked)
			{
				lastPrayer = prayer;
				lastPrayerClickAt = now;
			}
			return clicked;
		}

		prayerName = action + " (prayer icon not found)";
		dumpPrayerTreeOnce(action);
		return false;
	}

	/** The prayer icons are not always direct PRAYER1..30 children; walk the whole panel. */
	private Widget findPrayerWidget(String action)
	{
		Widget root = client().getWidget(InterfaceID.Prayerbook.UNIVERSE);
		if (root == null)
		{
			return null;
		}
		java.util.IdentityHashMap<Widget, Boolean> seen = new java.util.IdentityHashMap<>();
		java.util.ArrayDeque<Widget> queue = new java.util.ArrayDeque<>();
		queue.add(root);
		int visited = 0;
		while (!queue.isEmpty() && visited++ < 1000)
		{
			Widget widget = queue.poll();
			if (widget == null || seen.put(widget, Boolean.TRUE) != null)
			{
				continue;
			}
			if (widget != root && widgetMatches(widget, action))
			{
				return widget;
			}
			addChildren(queue, widget.getChildren());
			addChildren(queue, widget.getStaticChildren());
			addChildren(queue, widget.getDynamicChildren());
			addChildren(queue, widget.getNestedChildren());
		}
		return null;
	}

	private static void addChildren(java.util.ArrayDeque<Widget> queue, Widget[] children)
	{
		if (children == null)
		{
			return;
		}
		for (Widget child : children)
		{
			if (child != null)
			{
				queue.add(child);
			}
		}
	}

	private static boolean widgetMatches(Widget widget, String action)
	{
		String[] actions = widget.getActions();
		boolean activates = false;
		if (actions != null)
		{
			for (String candidate : actions)
			{
				if (candidate == null)
				{
					continue;
				}
				String lower = candidate.toLowerCase(Locale.ROOT);
				if (lower.contains("activate"))
				{
					activates = true;
				}
				if (lower.contains(action))
				{
					return true;
				}
			}
		}
		if (!activates)
		{
			return false;
		}
		String name = widget.getName();
		if (name != null && name.toLowerCase(Locale.ROOT).contains(action))
		{
			return true;
		}
		String text = widget.getText();
		return text != null && text.toLowerCase(Locale.ROOT).contains(action);
	}

	private boolean prayerTreeDumped;

	private void dumpPrayerTreeOnce(String action)
	{
		if (prayerTreeDumped)
		{
			return;
		}
		prayerTreeDumped = true;
		StringBuilder out = new StringBuilder("[FightCaves] no widget for '").append(action).append("'. Prayer panel:\n");
		Widget root = client().getWidget(InterfaceID.Prayerbook.UNIVERSE);
		if (root == null)
		{
			out.append("  root null");
			System.out.println(out);
			return;
		}
		java.util.IdentityHashMap<Widget, Boolean> seen = new java.util.IdentityHashMap<>();
		java.util.ArrayDeque<Widget> queue = new java.util.ArrayDeque<>();
		queue.add(root);
		int visited = 0;
		while (!queue.isEmpty() && visited++ < 120)
		{
			Widget widget = queue.poll();
			if (widget == null || seen.put(widget, Boolean.TRUE) != null || widget.isHidden())
			{
				continue;
			}
			out.append("  id=").append(widget.getId())
				.append(" name='").append(widget.getName())
				.append("' actions=").append(java.util.Arrays.toString(widget.getActions()))
				.append(" bounds=").append(widget.getBounds())
				.append('\n');
			addChildren(queue, widget.getChildren());
		}
		System.out.println(out);
	}

	private void eat()
	{
		if (brewsSinceRestore >= 3 && drinkPotion(RESTORES))
		{
			brewsSinceRestore = 0;
			setStatus("Drinking a restore after brews");
			return;
		}
		if (drinkPotion(BREWS))
		{
			++brewsSinceRestore;
			setStatus("Drinking a Saradomin brew");
		}
		else if (drinkPotion(RESTORES))
		{
			brewsSinceRestore = 0;
			setStatus("Out of brews - drinking a restore");
		}
	}

	private void drinkRestore()
	{
		if (drinkPotion(RESTORES))
		{
			brewsSinceRestore = 0;
			setStatus("Drinking a super restore");
		}
		else if (drinkPotion(PRAYER_POTS))
		{
			setStatus("Drinking a prayer potion");
		}
	}

	private void drinkRangingPotion()
	{
		long now = System.currentTimeMillis();
		if (now - lastRangingPotionAt < RANGING_POTION_COOLDOWN_MS)
		{
			return;
		}
		if (drinkPotion(RANGING_POTS) || drinkPotion(BASTION_POTS) || drinkPotion(DIVINE_RANGING))
		{
			lastRangingPotionAt = now;
			setStatus("Drinking a ranging potion");
		}
	}

	private boolean drinkPotion(int[] ids)
	{
		if (System.currentTimeMillis() - lastSipAt < 900)
		{
			return false;
		}
		if (!ensureInventoryTab())
		{
			return false;
		}
		for (int id : ids)
		{
			if (getContext().getInventory().countItem(id) > 0)
			{
				if (actions.clickItem(id, "drink"))
				{
					lastSipAt = System.currentTimeMillis();
					return true;
				}
				return false;
			}
		}
		return false;
	}

	private boolean ensurePrayerTab()
	{
		return ensureTab(InterfaceID.Prayerbook.UNIVERSE,
			InterfaceID.ToplevelOsrsStretch.ICON5,
			InterfaceID.Toplevel.ICON5,
			InterfaceID.ToplevelOsm.ICON5,
			InterfaceID.ToplevelPreEoc.ICON5);
	}

	private boolean ensureInventoryTab()
	{
		return ensureTab(InterfaceID.Inventory.ITEMS,
			InterfaceID.ToplevelOsrsStretch.ICON3,
			InterfaceID.Toplevel.ICON3,
			InterfaceID.ToplevelOsm.ICON3,
			InterfaceID.ToplevelPreEoc.ICON3);
	}

	/** Opens the side tab by clicking whichever toplevel icon is present, then retries next tick. */
	private boolean ensureTab(int panelId, int... iconIds)
	{
		if (tabOpen(panelId))
		{
			return true;
		}
		for (int iconId : iconIds)
		{
			Widget icon = client().getWidget(iconId);
			if (icon != null && !icon.isHidden() && icon.getBounds() != null
				&& icon.getBounds().width > 0 && icon.getBounds().height > 0)
			{
				clickTab(iconId);
				return tabOpen(panelId);
			}
		}
		// No known side-tab icon: let the caller try the panel widgets directly.
		return true;
	}

	private boolean tabOpen(int componentId)
	{
		Widget widget = client().getWidget(componentId);
		if (widget == null || widget.isHidden() || widget.getBounds() == null)
		{
			return false;
		}
		return widget.getBounds().width > 0 && widget.getBounds().height > 0;
	}

	private boolean clickTab(int iconComponentId)
	{
		long now = System.currentTimeMillis();
		if (now - lastTabClickAt < 1500)
		{
			return false;
		}
		Widget icon = client().getWidget(iconComponentId);
		if (icon == null || icon.isHidden() || icon.getBounds() == null
			|| icon.getBounds().width <= 0 || icon.getBounds().height <= 0)
		{
			return false;
		}
		if (actions.clickWidget(icon, "sidebar tab", new String[]{""}, ""))
		{
			lastTabClickAt = now;
			setStatus("Opening the side tab");
		}
		return true;
	}

	private boolean hasPotion(int[] ids)
	{
		for (int id : ids)
		{
			if (getContext().getInventory().countItem(id) > 0)
			{
				return true;
			}
		}
		return false;
	}

	private boolean needsRangingPotion()
	{
		Player player = player();
		if (player == null)
		{
			return false;
		}
		return client().getBoostedSkillLevel(Skill.RANGED) <= client().getRealSkillLevel(Skill.RANGED)
			&& (hasPotion(RANGING_POTS) || hasPotion(BASTION_POTS) || hasPotion(DIVINE_RANGING));
	}

	private void attack(NPC npc, String label)
	{
		String name = nameOf(npc);
		actions.clickNpc(npc, "npc " + label, new String[]{"attack"}, name.toLowerCase(Locale.ROOT));
	}

	private static String nameOf(NPC npc)
	{
		String name = npc.getName();
		if (name == null)
		{
			return "npc";
		}
		return name.replaceAll("<[^>]*>", "");
	}

	private int hpPercent()
	{
		int max = client().getRealSkillLevel(Skill.HITPOINTS);
		return max <= 0 ? 100 : client().getBoostedSkillLevel(Skill.HITPOINTS) * 100 / max;
	}

	private int prayerPoints()
	{
		return client().getBoostedSkillLevel(Skill.PRAYER);
	}

	private Client client()
	{
		return getContext().getClient();
	}

	private Player player()
	{
		return client().getLocalPlayer();
	}

	@Override
	public List<String> getOverlayLines()
	{
		List<String> lines = new ArrayList<>();
		lines.add("Fight Caves");
		lines.add("HP " + client().getBoostedSkillLevel(Skill.HITPOINTS) + "/"
			+ client().getRealSkillLevel(Skill.HITPOINTS));
		lines.add("Prayer " + prayerPoints());
		lines.add("Prayer: " + prayerName);
		lines.add("Target: " + targetName);
		lines.add("Enemies: " + countAlive());
		return lines;
	}

	private int countAlive()
	{
		int count = 0;
		for (NPC npc : client().getNpcs())
		{
			if (npc != null && !npc.isDead() && (rank(npc.getId()) != Integer.MAX_VALUE || npc.getId() == TZTOK_JAD))
			{
				++count;
			}
		}
		return count;
	}
}
