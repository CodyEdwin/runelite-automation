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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Stroke;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

public class ValeTotemsSceneOverlay extends Overlay
{
	private static final Color ROUTE_COLOR = new Color(0, 180, 255, 70);
	private static final Color ROUTE_NEXT_COLOR = new Color(255, 205, 40, 120);
	private static final Color ROUTE_LINE_COLOR = new Color(0, 180, 255, 180);
	private static final Color NEXT_LINE_COLOR = new Color(255, 205, 40, 220);
	private static final BasicStroke ROUTE_STROKE = new BasicStroke(2);
	private static final BasicStroke NEXT_STROKE = new BasicStroke(3);
	private static final int SPIRIT_NPC_A = 14589;
	private static final int SPIRIT_NPC_E = 14593;

	private final Client client;
	private final ValeTotemsPlugin plugin;
	private final ValeTotemsConfig config;

	@Inject
	ValeTotemsSceneOverlay(Client client, ValeTotemsPlugin plugin, ValeTotemsConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (client.getLocalPlayer() == null)
		{
			return null;
		}

		if (config.showRoute())
		{
			drawRoute(graphics);
		}
		if (config.showTotemSites())
		{
			drawSites(graphics);
		}
		if (config.showSpirits())
		{
			drawSpirits(graphics);
		}
		if (config.showEntTrails())
		{
			drawEntTrails(graphics);
		}
		return null;
	}

	private void drawRoute(Graphics2D graphics)
	{
		TotemSite next = plugin.getNextSite();
		for (Route.Segment segment : Route.SEGMENTS)
		{
			boolean isNext = config.highlightNext() && segment.getDestination() == next;
			drawPath(graphics, segment.getPoints(), isNext ? ROUTE_NEXT_COLOR : ROUTE_COLOR);
		}
	}

	private void drawPath(Graphics2D graphics, List<WorldPoint> points, Color color)
	{
		for (int i = 0; i < points.size() - 1; i++)
		{
			WorldPoint from = points.get(i);
			WorldPoint to = points.get(i + 1);
			int steps = Math.max(Math.abs(from.getX() - to.getX()), Math.abs(from.getY() - to.getY()));
			for (int step = 0; step <= steps; step++)
			{
				int x = from.getX() + (to.getX() - from.getX()) * step / Math.max(1, steps);
				int y = from.getY() + (to.getY() - from.getY()) * step / Math.max(1, steps);
				fillTile(graphics, new WorldPoint(x, y, from.getPlane()), color);
			}
		}
	}

	private void fillTile(Graphics2D graphics, WorldPoint worldPoint, Color color)
	{
		LocalPoint local = LocalPoint.fromWorld(client, worldPoint);
		if (local == null)
		{
			return;
		}
		Polygon poly = Perspective.getCanvasTilePoly(client, local);
		if (poly == null)
		{
			return;
		}
		graphics.setColor(color);
		graphics.fill(poly);
	}

	private void drawSites(Graphics2D graphics)
	{
		TotemSite next = plugin.getNextSite();
		for (TotemSite site : TotemSite.values())
		{
			LocalPoint local = LocalPoint.fromWorld(client, site.getPoint());
			if (local == null)
			{
				continue;
			}
			ValeTotemsPlugin.SiteState state = plugin.getState(site);
			boolean isNext = config.highlightNext() && site == next;
			Color color = siteColor(state, isNext);
			Polygon poly = Perspective.getCanvasTilePoly(client, local);
			if (poly != null)
			{
				graphics.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 110));
				graphics.fill(poly);
				Stroke old = graphics.getStroke();
				graphics.setStroke(isNext ? NEXT_STROKE : ROUTE_STROKE);
				graphics.setColor(color);
				graphics.draw(poly);
				graphics.setStroke(old);
			}

			String text = "#" + site.getNumber() + (isNext ? " NEXT" : "") + " " + state.describe();
			Point textLocation = Perspective.getCanvasTextLocation(client, graphics, local, text, 120);
			if (textLocation != null)
			{
				OverlayUtil.renderTextLocation(graphics, textLocation, text, isNext ? Color.YELLOW : color);
			}
		}
	}

	private static Color siteColor(ValeTotemsPlugin.SiteState state, boolean next)
	{
		if (next)
		{
			return new Color(255, 215, 0);
		}
		if (!state.isBuilt())
		{
			return new Color(220, 220, 220);
		}
		if (state.isComplete())
		{
			return new Color(80, 220, 80);
		}
		if (state.isCarved())
		{
			return new Color(255, 190, 40);
		}
		return new Color(255, 120, 40);
	}

	private void drawSpirits(Graphics2D graphics)
	{
		WorldPoint player = client.getLocalPlayer().getWorldLocation();
		int radius = config.spiritRadius();
		for (NPC npc : client.getNpcs())
		{
			if (npc == null)
			{
				continue;
			}
			WorldPoint npcLocation = npc.getWorldLocation();
			if (npcLocation == null || npcLocation.distanceTo2D(player) > radius)
			{
				continue;
			}
			for (TotemSite site : TotemSite.values())
			{
				int index = site.spiritIndex(npc.getId());
				if (index < 0 && npc.getId() >= SPIRIT_NPC_A && npc.getId() <= SPIRIT_NPC_E
					&& npcLocation.distanceTo2D(site.getPoint()) <= 12)
				{
					index = npc.getId() - SPIRIT_NPC_A;
				}
				if (index < 0 || !plugin.getState(site).getActiveSpirits()[index])
				{
					continue;
				}
				Spirit spirit = Spirit.values()[index];
				Polygon poly = npc.getCanvasTilePoly();
				if (poly != null)
				{
					graphics.setColor(new Color(spirit.getColor().getRed(), spirit.getColor().getGreen(),
						spirit.getColor().getBlue(), 90));
					graphics.fill(poly);
					graphics.setColor(spirit.getColor());
					graphics.draw(poly);
				}
				String text = spirit.getNumber() + " " + spirit.getLabel();
				Point textLocation = npc.getCanvasTextLocation(graphics, text, npc.getLogicalHeight() + 30);
				if (textLocation != null)
				{
					OverlayUtil.renderTextLocation(graphics, textLocation, text, spirit.getColor());
				}
			}
		}
	}

	private void drawEntTrails(Graphics2D graphics)
	{
		Map<WorldPoint, Integer> trails = plugin.getEntTrails();
		for (Map.Entry<WorldPoint, Integer> entry : trails.entrySet())
		{
			LocalPoint local = LocalPoint.fromWorld(client, entry.getKey());
			if (local == null)
			{
				continue;
			}
			boolean open = entry.getValue() == 57116;
			Color color = open ? new Color(120, 255, 120) : new Color(255, 235, 80);
			Polygon poly = Perspective.getCanvasTilePoly(client, local);
			if (poly != null)
			{
				graphics.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 100));
				graphics.fill(poly);
				graphics.setColor(color);
				graphics.draw(poly);
			}
			Point textLocation = Perspective.getCanvasTextLocation(client, graphics, local,
				open ? "Trail open" : "Trail", 60);
			if (textLocation != null)
			{
				OverlayUtil.renderTextLocation(graphics, textLocation, open ? "Trail open" : "Trail", color);
			}
		}

		if (trails.size() < 2)
		{
			return;
		}
		WorldPoint[] points = trails.keySet().toArray(new WorldPoint[0]);
		for (int i = 0; i < points.length; i++)
		{
			WorldPoint nearest = null;
			int nearestDistance = 15;
			for (int j = 0; j < points.length; j++)
			{
				if (i == j)
				{
					continue;
				}
				int distance = points[i].distanceTo2D(points[j]);
				if (distance < nearestDistance)
				{
					nearestDistance = distance;
					nearest = points[j];
				}
			}
			if (nearest == null)
			{
				continue;
			}
			Point a = centerOfTile(graphics, points[i]);
			Point b = centerOfTile(graphics, nearest);
			if (a != null && b != null)
			{
				graphics.setColor(ROUTE_LINE_COLOR);
				graphics.setStroke(NEXT_STROKE);
				graphics.drawLine(a.getX(), a.getY(), b.getX(), b.getY());
			}
		}
		graphics.setStroke(new BasicStroke(1));
	}

	private Point centerOfTile(Graphics2D graphics, WorldPoint worldPoint)
	{
		LocalPoint local = LocalPoint.fromWorld(client, worldPoint);
		if (local == null)
		{
			return null;
		}
		Polygon poly = Perspective.getCanvasTilePoly(client, local);
		if (poly == null)
		{
			return null;
		}
		return new Point((int) poly.getBounds().getCenterX(), (int) poly.getBounds().getCenterY());
	}
}
