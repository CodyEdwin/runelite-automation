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

import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.Skill;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;

@PluginDescriptor(
	name = "Vale Totems",
	description = "Highlights the optimal totem route, the spirits to carve, ent trails, and the supplies each trip needs",
	tags = {"fletching", "varlamore", "auburnvale", "totem", "route", "minigame"}
)
public class ValeTotemsPlugin extends Plugin
{
	private static final int ENT_TRAIL_CLOSED = 57115;
	private static final int ENT_TRAIL_OPEN = 57116;
	private static final int SPIRIT_NPC_A = 14589;
	private static final int SPIRIT_NPC_E = 14593;
	private static final int TRAIL_BUFF_ACTIONS_VARBIT = 17608;
	private static final int BUFFS_VISIBLE_VARBIT = 17609;

	@Inject
	private Client client;

	@Inject
	private ValeTotemsConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ValeTotemsSceneOverlay sceneOverlay;

	@Inject
	private ValeTotemsMinimapOverlay minimapOverlay;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private WorldMapPointManager worldMapPointManager;

	private ValeTotemsPanel panel;
	private NavigationButton navButton;
	private final List<WorldMapPoint> worldMapPoints = new ArrayList<>();

	private final SiteState[] states = new SiteState[TotemSite.values().length];
	private final Map<TotemSite, Wood> siteWoods = new EnumMap<>(TotemSite.class);
	private final Map<Wood, Integer> logsInventory = new EnumMap<>(Wood.class);
	private final Map<Wood, Integer> logsBank = new EnumMap<>(Wood.class);
	private final Map<Wood, Integer> decorationsInventory = new EnumMap<>(Wood.class);
	private final Map<Wood, Integer> decorationsBank = new EnumMap<>(Wood.class);
	private final Map<WorldPoint, Integer> entTrails = new HashMap<>();

	private Wood selectedWood = Wood.OAK;
	private TotemSite nextSite;
	private int fletchingLevel;
	private int trailBuffActions;
	private boolean knife;
	private boolean fletchingKnife;
	private boolean logBasket;
	private boolean bowStringSpool;
	private boolean dirty = true;
	private int tickCount;

	public ValeTotemsPlugin()
	{
		for (TotemSite site : TotemSite.values())
		{
			states[site.ordinal()] = new SiteState();
		}
	}

	@Provides
	ValeTotemsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ValeTotemsConfig.class);
	}

	@Override
	protected void startUp()
	{
		panel = new ValeTotemsPanel();
		BufferedImage icon = itemManager.getImage(ItemID.OAK_LOGS);
		if (icon == null)
		{
			icon = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		}
		navButton = NavigationButton.builder()
			.tooltip("Vale Totems")
			.icon(icon)
			.priority(6)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		overlayManager.add(sceneOverlay);
		overlayManager.add(minimapOverlay);
		addWorldMapPoints();
		dirty = true;
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(sceneOverlay);
		overlayManager.remove(minimapOverlay);
		clientToolbar.removeNavigation(navButton);
		worldMapPointManager.removeIf(worldMapPoints::contains);
		worldMapPoints.clear();
		panel = null;
	}

	private void addWorldMapPoints()
	{
		BufferedImage image = itemManager.getImage(ItemID.OAK_LOGS);
		if (image == null)
		{
			image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		}
		for (TotemSite site : TotemSite.values())
		{
			WorldMapPoint point = WorldMapPoint.builder()
				.worldPoint(site.getPoint())
				.image(image)
				.tooltip("Vale totem " + site.getNumber())
				.build();
			worldMapPoints.add(point);
			worldMapPointManager.add(point);
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		++tickCount;
		if (tickCount % 5 == 0)
		{
			scanEntTrails();
		}
		if (tickCount % 10 == 0)
		{
			dirty = true;
		}
		update();
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		int varbit = event.getVarbitId();
		if (varbit == TRAIL_BUFF_ACTIONS_VARBIT || varbit == BUFFS_VISIBLE_VARBIT)
		{
			dirty = true;
			return;
		}
		for (TotemSite site : TotemSite.values())
		{
			int base = site.varbit(0);
			if (varbit >= base && varbit < base + TotemSite.VARBIT_STRIDE)
			{
				dirty = true;
				return;
			}
			if (varbit == site.trailBuffVarbit())
			{
				dirty = true;
				return;
			}
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.INV || event.getContainerId() == InventoryID.WORN
			|| event.getContainerId() == InventoryID.BANK)
		{
			dirty = true;
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		dirty = true;
	}

	private void update()
	{
		fletchingLevel = client.getBoostedSkillLevel(Skill.FLETCHING);
		trailBuffActions = client.getVarbitValue(TRAIL_BUFF_ACTIONS_VARBIT);
		siteWoods.clear();

		for (TotemSite site : TotemSite.values())
		{
			SiteState state = states[site.ordinal()];
			state.base = client.getVarbitValue(site.varbit(TotemSite.VARBIT_BASE_STATE));
			state.carved = client.getVarbitValue(site.varbit(TotemSite.VARBIT_BASE_CARVED));
			state.decorations = client.getVarbitValue(site.varbit(TotemSite.VARBIT_DECORATIONS));
			state.decay = client.getVarbitValue(site.varbit(TotemSite.VARBIT_DECAY));
			state.points = client.getVarbitValue(site.varbit(TotemSite.VARBIT_POINTS));
			state.trailBuff = client.getVarbitValue(site.trailBuffVarbit()) != 0;
			state.activeSpirits = readActiveSpirits(site, state);
			state.order = readSpiritOrder(site, state);
			Wood wood = findWoodNear(site);
			state.wood = wood;
			state.built = state.base != 0 || state.carved != 0 || state.decorations > 0 || wood != null;
			if (wood != null)
			{
				siteWoods.put(site, wood);
			}
		}

		readInventory();
		selectedWood = chooseWood();
		nextSite = chooseNextSite();
		if (dirty)
		{
			dirty = false;
			refreshPanel();
		}
	}

	private boolean[] readActiveSpirits(TotemSite site, SiteState state)
	{
		boolean[] active = new boolean[Spirit.values().length];
		boolean any = false;
		for (int i = 0; i < Spirit.values().length; i++)
		{
			active[i] = client.getVarbitValue(site.varbit(TotemSite.VARBIT_MULTIANIMAL_A + i)) != 0;
			any |= active[i];
		}
		if (!any)
		{
			WorldPoint sitePoint = site.getPoint();
			for (NPC npc : client.getNpcs())
			{
				WorldPoint location = npc.getWorldLocation();
				if (location == null || location.distanceTo2D(sitePoint) > 12)
				{
					continue;
				}
				int index = site.spiritIndex(npc.getId());
				if (index < 0 && npc.getId() >= SPIRIT_NPC_A && npc.getId() <= SPIRIT_NPC_E)
				{
					index = npc.getId() - SPIRIT_NPC_A;
				}
				if (index >= 0)
				{
					active[index] = true;
					any = true;
				}
			}
		}
		return active;
	}

	private Spirit[] readSpiritOrder(TotemSite site, SiteState state)
	{
		Spirit[] order = new Spirit[3];
		int count = 0;
		for (int i = 0; i < 3; i++)
		{
			Spirit spirit = Spirit.fromVarbit(client.getVarbitValue(site.varbit(TotemSite.VARBIT_ANIMAL_1 + i)));
			if (spirit != null)
			{
				order[count++] = spirit;
			}
		}
		if (count < 3)
		{
			for (int i = 0; i < Spirit.values().length && count < 3; i++)
			{
				if (state.activeSpirits[i] && !contains(order, Spirit.values()[i]))
				{
					order[count++] = Spirit.values()[i];
				}
			}
		}
		return order;
	}

	private static boolean contains(Spirit[] spirits, Spirit spirit)
	{
		for (Spirit value : spirits)
		{
			if (value == spirit)
			{
				return true;
			}
		}
		return false;
	}

	private Wood findWoodNear(TotemSite site)
	{
		LocalPoint local = LocalPoint.fromWorld(client, site.getPoint());
		if (local == null)
		{
			return null;
		}
		Tile[][][] tiles = client.getScene().getTiles();
		int plane = client.getPlane();
		if (plane < 0 || plane >= tiles.length)
		{
			return null;
		}
		int sx = local.getSceneX();
		int sy = local.getSceneY();
		for (int dx = -3; dx <= 3; dx++)
		{
			for (int dy = -3; dy <= 3; dy++)
			{
				int x = sx + dx;
				int y = sy + dy;
				if (x < 0 || y < 0 || x >= tiles[plane].length || y >= tiles[plane][x].length)
				{
					continue;
				}
				Tile tile = tiles[plane][x][y];
				if (tile == null)
				{
					continue;
				}
				Wood wood = woodFromTile(tile);
				if (wood != null)
				{
					return wood;
				}
			}
		}
		return null;
	}

	private static Wood woodFromTile(Tile tile)
	{
		GameObject[] gameObjects = tile.getGameObjects();
		if (gameObjects != null)
		{
			for (GameObject object : gameObjects)
			{
				if (object != null)
				{
					Wood wood = Wood.fromObjectId(object.getId());
					if (wood != null)
					{
						return wood;
					}
				}
			}
		}
		GroundObject ground = tile.getGroundObject();
		if (ground != null)
		{
			Wood wood = Wood.fromObjectId(ground.getId());
			if (wood != null)
			{
				return wood;
			}
		}
		DecorativeObject decorative = tile.getDecorativeObject();
		if (decorative != null)
		{
			Wood wood = Wood.fromObjectId(decorative.getId());
			if (wood != null)
			{
				return wood;
			}
		}
		WallObject wall = tile.getWallObject();
		if (wall != null)
		{
			return Wood.fromObjectId(wall.getId());
		}
		return null;
	}

	private void readInventory()
	{
		logsInventory.clear();
		logsBank.clear();
		decorationsInventory.clear();
		decorationsBank.clear();
		knife = false;
		fletchingKnife = false;
		logBasket = false;
		bowStringSpool = false;

		countContainer(client.getItemContainer(InventoryID.INV), logsInventory, decorationsInventory);
		countContainer(client.getItemContainer(InventoryID.WORN), logsInventory, decorationsInventory);
		countContainer(client.getItemContainer(InventoryID.BANK), logsBank, decorationsBank);

		knife = hasItem(InventoryID.INV, ItemID.KNIFE) || hasItem(InventoryID.WORN, ItemID.KNIFE);
		fletchingKnife = hasItem(InventoryID.INV, ItemID.FLETCHING_KNIFE) || hasItem(InventoryID.WORN, ItemID.FLETCHING_KNIFE);
		logBasket = hasItem(InventoryID.INV, ItemID.LOG_BASKET_CLOSED) || hasItem(InventoryID.INV, ItemID.LOG_BASKET_OPEN);
		bowStringSpool = hasItem(InventoryID.INV, ItemID.BOWSTRING_SPOOL) || hasItem(InventoryID.WORN, ItemID.BOWSTRING_SPOOL);
	}

	private static void countContainer(ItemContainer container, Map<Wood, Integer> logs, Map<Wood, Integer> decorations)
	{
		if (container == null)
		{
			return;
		}
		for (Item item : container.getItems())
		{
			if (item == null)
			{
				continue;
			}
			int id = item.getId();
			Wood log = Wood.fromLogId(id);
			if (log != null)
			{
				logs.merge(log, item.getQuantity(), Integer::sum);
			}
			Wood decoration = Wood.fromDecorationId(id);
			if (decoration != null)
			{
				decorations.merge(decoration, item.getQuantity(), Integer::sum);
			}
		}
	}

	private boolean hasItem(int containerId, int itemId)
	{
		ItemContainer container = client.getItemContainer(containerId);
		if (container == null)
		{
			return false;
		}
		for (Item item : container.getItems())
		{
			if (item != null && item.getId() == itemId)
			{
				return true;
			}
		}
		return false;
	}

	private Wood chooseWood()
	{
		Wood configured = config.wood().getWood();
		if (configured != null)
		{
			return configured;
		}
		Wood best = null;
		for (Wood wood : Wood.values())
		{
			if (fletchingLevel < wood.getLevel())
			{
				continue;
			}
			int supplies = logsInventory.getOrDefault(wood, 0) + decorationsInventory.getOrDefault(wood, 0)
				+ logsBank.getOrDefault(wood, 0) + decorationsBank.getOrDefault(wood, 0);
			if (supplies > 0)
			{
				best = wood;
			}
		}
		if (best == null)
		{
			for (Wood wood : Wood.values())
			{
				if (fletchingLevel >= wood.getLevel())
				{
					best = wood;
				}
			}
		}
		return best == null ? Wood.OAK : best;
	}

	private TotemSite chooseNextSite()
	{
		List<TotemSite> incomplete = new ArrayList<>();
		for (TotemSite site : TotemSite.values())
		{
			SiteState state = states[site.ordinal()];
			if (!state.isComplete())
			{
				incomplete.add(site);
			}
		}
		if (incomplete.isEmpty())
		{
			return null;
		}
		WorldPoint player = client.getLocalPlayer() == null ? null : client.getLocalPlayer().getWorldLocation();
		if (player == null)
		{
			return incomplete.get(0);
		}
		if (config.nextSiteMode() == NextSiteMode.NEAREST)
		{
			TotemSite best = null;
			int bestDistance = Integer.MAX_VALUE;
			for (TotemSite site : incomplete)
			{
				int distance = player.distanceTo2D(site.getPoint());
				if (distance < bestDistance)
				{
					bestDistance = distance;
					best = site;
				}
			}
			return best;
		}

		int nearestSegment = nearestSegment(player);
		for (int i = 0; i < Route.SEGMENTS.size(); i++)
		{
			Route.Segment segment = Route.SEGMENTS.get((nearestSegment + i) % Route.SEGMENTS.size());
			TotemSite destination = segment.getDestination();
			if (destination != null && incomplete.contains(destination))
			{
				return destination;
			}
		}
		return incomplete.get(0);
	}

	private static int nearestSegment(WorldPoint player)
	{
		int best = 0;
		int bestDistance = Integer.MAX_VALUE;
		for (int i = 0; i < Route.SEGMENTS.size(); i++)
		{
			for (WorldPoint point : Route.SEGMENTS.get(i).getPoints())
			{
				int distance = player.distanceTo2D(point);
				if (distance < bestDistance)
				{
					bestDistance = distance;
					best = i;
				}
			}
		}
		return best;
	}

	private void scanEntTrails()
	{
		entTrails.clear();
		Tile[][][] tiles = client.getScene().getTiles();
		int plane = client.getPlane();
		if (plane < 0 || plane >= tiles.length)
		{
			return;
		}
		for (Tile[] column : tiles[plane])
		{
			for (Tile tile : column)
			{
				if (tile == null)
				{
					continue;
				}
				int id = objectId(tile);
				if (id == ENT_TRAIL_CLOSED || id == ENT_TRAIL_OPEN)
				{
					entTrails.put(tile.getWorldLocation(), id);
				}
			}
		}
	}

	private static int objectId(Tile tile)
	{
		GameObject[] objects = tile.getGameObjects();
		if (objects != null)
		{
			for (GameObject object : objects)
			{
				if (object != null && (object.getId() == ENT_TRAIL_CLOSED || object.getId() == ENT_TRAIL_OPEN))
				{
					return object.getId();
				}
			}
		}
		GroundObject ground = tile.getGroundObject();
		if (ground != null && (ground.getId() == ENT_TRAIL_CLOSED || ground.getId() == ENT_TRAIL_OPEN))
		{
			return ground.getId();
		}
		DecorativeObject decorative = tile.getDecorativeObject();
		if (decorative != null && (decorative.getId() == ENT_TRAIL_CLOSED || decorative.getId() == ENT_TRAIL_OPEN))
		{
			return decorative.getId();
		}
		WallObject wall = tile.getWallObject();
		if (wall != null && (wall.getId() == ENT_TRAIL_CLOSED || wall.getId() == ENT_TRAIL_OPEN))
		{
			return wall.getId();
		}
		return -1;
	}

	private void refreshPanel()
	{
		ValeTotemsPanel current = panel;
		if (current != null)
		{
			String html = buildPanelHtml();
			javax.swing.SwingUtilities.invokeLater(() -> current.refresh(html));
		}
	}

	private String buildPanelHtml()
	{
		StringBuilder sb = new StringBuilder(2048);
		sb.append("<html><body style='background:#1e1e1e;color:#ddd;font-family:sans-serif;font-size:10px;width:200px'>");

		int remaining = 0;
		int missingDecorations = 0;
		for (TotemSite site : TotemSite.values())
		{
			SiteState state = states[site.ordinal()];
			if (!state.isComplete())
			{
				remaining++;
				missingDecorations += Math.max(0, 4 - state.decorations);
			}
		}

		sb.append("<h2 style='color:#e8c15a;margin:0 0 4px 0'>Vale Totems</h2>");
		sb.append("<div>Fletching: <b>").append(fletchingLevel).append("</b> (boosted)</div>");
		sb.append("<div>Wood: <b>").append(selectedWood.getLabel()).append("</b> (")
			.append(selectedWood.getLevel()).append(")</div>");
		sb.append("<div>Tools: ");
		sb.append(knife || fletchingKnife ? "<span style='color:#6f6'>knife</span>" : "<span style='color:#f66'>knife</span>");
		if (fletchingKnife)
		{
			sb.append(" <span style='color:#6f6'>fletching knife</span>");
		}
		if (logBasket)
		{
			sb.append(" <span style='color:#6f6'>log basket</span>");
		}
		if (bowStringSpool)
		{
			sb.append(" <span style='color:#6f6'>bow string spool</span>");
		}
		sb.append("</div>");

		int logsHave = logsInventory.getOrDefault(selectedWood, 0) + logsBank.getOrDefault(selectedWood, 0);
		int decorationsHave = decorationsInventory.getOrDefault(selectedWood, 0) + decorationsBank.getOrDefault(selectedWood, 0);
		sb.append("<div style='margin-top:4px'>Logs: <b>").append(logsHave).append("</b> (")
			.append(logsInventory.getOrDefault(selectedWood, 0)).append(" inv / ")
			.append(logsBank.getOrDefault(selectedWood, 0)).append(" bank)</div>");
		sb.append("<div>Decorations: <b>").append(decorationsHave).append("</b> (")
			.append(decorationsInventory.getOrDefault(selectedWood, 0)).append(" inv / ")
			.append(decorationsBank.getOrDefault(selectedWood, 0)).append(" bank)</div>");
		sb.append("<div>Unfinished: <b>").append(remaining).append("</b> sites, <b>")
			.append(missingDecorations).append("</b> decorations short</div>");
		int logsNeeded = remaining;
		int logsIfFletching = remaining + missingDecorations;
		sb.append("<div>Need: <b>").append(logsNeeded).append("</b> logs to build");
		if (missingDecorations > 0)
		{
			sb.append(", <b>").append(logsIfFletching).append("</b> logs if fletching decorations");
		}
		sb.append("</div>");
		if (trailBuffActions > 0)
		{
			sb.append("<div style='color:#e8c15a'>Ent trail buff: ").append(trailBuffActions).append(" actions</div>");
		}

		if (nextSite != null)
		{
			SiteState next = states[nextSite.ordinal()];
			sb.append("<div style='margin-top:4px;color:#e8c15a'>Next: #").append(nextSite.getNumber())
				.append(" ").append(next.describe()).append("</div>");
			sb.append("<div>Spirits: ").append(spiritText(next)).append("</div>");
		}

		sb.append("<table style='margin-top:6px;border-collapse:collapse;width:100%'>");
		sb.append("<tr style='color:#9b8cbf'><th align='left'>#</th><th align='left'>State</th>")
			.append("<th align='left'>Deco</th><th align='left'>Spirits</th></tr>");
		for (TotemSite site : TotemSite.values())
		{
			SiteState state = states[site.ordinal()];
			sb.append("<tr style='").append(site == nextSite ? "background:#2a1a4a" : "").append("'>");
			sb.append("<td>").append(site.getNumber()).append("</td>");
			sb.append("<td>").append(state.describe()).append("</td>");
			sb.append("<td>").append(state.decorations).append("/4</td>");
			sb.append("<td>").append(spiritText(state)).append("</td>");
			sb.append("</tr>");
		}
		sb.append("</table>");

		if (entTrails.size() >= 2)
		{
			sb.append("<div style='margin-top:4px;color:#9b8cbf'>Ent trails nearby: ").append(entTrails.size()).append("</div>");
		}
		sb.append("</body></html>");
		return sb.toString();
	}

	private static String spiritText(SiteState state)
	{
		StringBuilder sb = new StringBuilder();
		for (Spirit spirit : state.order)
		{
			if (spirit == null)
			{
				continue;
			}
			if (sb.length() > 0)
			{
				sb.append(", ");
			}
			sb.append("<span style='color:#").append(hex(spirit.getColor().getRGB())).append("'>")
				.append(spirit.getNumber()).append(" ").append(spirit.getLabel()).append("</span>");
		}
		return sb.length() == 0 ? "?" : sb.toString();
	}

	private static String hex(int rgb)
	{
		return String.format("%06x", rgb & 0xFFFFFF);
	}

	public SiteState getState(TotemSite site)
	{
		return states[site.ordinal()];
	}

	public Wood getWood(TotemSite site)
	{
		return siteWoods.get(site);
	}

	public Wood getSelectedWood()
	{
		return selectedWood;
	}

	public TotemSite getNextSite()
	{
		return nextSite;
	}

	public int getTrailBuffActions()
	{
		return trailBuffActions;
	}

	public Map<WorldPoint, Integer> getEntTrails()
	{
		return entTrails;
	}

	public int getLogs(Wood wood)
	{
		return logsInventory.getOrDefault(wood, 0) + logsBank.getOrDefault(wood, 0);
	}

	public int getDecorations(Wood wood)
	{
		return decorationsInventory.getOrDefault(wood, 0) + decorationsBank.getOrDefault(wood, 0);
	}

	public boolean hasKnife()
	{
		return knife || fletchingKnife;
	}

	public boolean hasFletchingKnife()
	{
		return fletchingKnife;
	}

	public boolean hasLogBasket()
	{
		return logBasket;
	}

	public boolean hasBowStringSpool()
	{
		return bowStringSpool;
	}

	public static final class SiteState
	{
		private int base;
		private int carved;
		private int decorations;
		private int decay;
		private int points;
		private boolean trailBuff;
		private boolean built;
		private boolean[] activeSpirits = new boolean[Spirit.values().length];
		private Spirit[] order = new Spirit[3];
		private Wood wood;

		public int getBase()
		{
			return base;
		}

		public boolean isBuilt()
		{
			return built;
		}

		public boolean isCarved()
		{
			return carved != 0;
		}

		public int getDecorations()
		{
			return decorations;
		}

		public int getDecay()
		{
			return decay;
		}

		public int getPoints()
		{
			return points;
		}

		public boolean hasTrailBuff()
		{
			return trailBuff;
		}

		public boolean[] getActiveSpirits()
		{
			return activeSpirits;
		}

		public Spirit[] getOrder()
		{
			return order;
		}

		public Wood getWood()
		{
			return wood;
		}

		public boolean isComplete()
		{
			return built && isCarved() && decorations >= 4;
		}

		public String describe()
		{
			if (!built)
			{
				return "empty";
			}
			StringBuilder sb = new StringBuilder(wood == null ? "built" : wood.getLabel().toLowerCase());
			if (isCarved())
			{
				sb.append(" carved");
			}
			if (decay > 0)
			{
				sb.append(" dur ").append(decay);
			}
			if (points > 0)
			{
				sb.append(" off ").append(points);
			}
			if (trailBuff)
			{
				sb.append(" *");
			}
			return sb.toString();
		}
	}
}
