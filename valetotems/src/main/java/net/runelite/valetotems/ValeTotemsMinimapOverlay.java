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

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

public class ValeTotemsMinimapOverlay extends Overlay
{
	private static final Color ROUTE_COLOR = new Color(0, 180, 255, 190);
	private static final Color ROUTE_NEXT_COLOR = new Color(255, 205, 40, 230);

	private final Client client;
	private final ValeTotemsPlugin plugin;
	private final ValeTotemsConfig config;

	@Inject
	ValeTotemsMinimapOverlay(Client client, ValeTotemsPlugin plugin, ValeTotemsConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		setPriority(PRIORITY_LOW);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showMinimapRoute())
		{
			return null;
		}

		TotemSite next = plugin.getNextSite();
		if (config.showRoute())
		{
			for (Route.Segment segment : Route.SEGMENTS)
			{
				boolean isNext = config.highlightNext() && segment.getDestination() == next;
				drawPath(graphics, segment.getPoints(), isNext ? ROUTE_NEXT_COLOR : ROUTE_COLOR);
			}
		}

		for (TotemSite site : TotemSite.values())
		{
			Point point = toMinimap(site.getPoint());
			if (point == null)
			{
				continue;
			}
			boolean isNext = config.highlightNext() && site == next;
			Color color = siteColor(plugin.getState(site), isNext);
			graphics.setColor(Color.BLACK);
			graphics.fillOval(point.getX() - 4, point.getY() - 4, 8, 8);
			graphics.setColor(color);
			graphics.fillOval(point.getX() - 3, point.getY() - 3, 6, 6);
			OverlayUtil.renderTextLocation(graphics, new Point(point.getX() + 4, point.getY() + 2),
				Integer.toString(site.getNumber()), isNext ? Color.YELLOW : color);
		}

		if (config.showEntTrails())
		{
			for (Map.Entry<WorldPoint, Integer> entry : plugin.getEntTrails().entrySet())
			{
				Point point = toMinimap(entry.getKey());
				if (point == null)
				{
					continue;
				}
				graphics.setColor(entry.getValue() == 57116 ? new Color(120, 255, 120) : new Color(255, 235, 80));
				graphics.fillRect(point.getX() - 1, point.getY() - 1, 3, 3);
			}
		}
		return null;
	}

	private void drawPath(Graphics2D graphics, List<WorldPoint> points, Color color)
	{
		graphics.setColor(color);
		for (int i = 0; i < points.size() - 1; i++)
		{
			WorldPoint from = points.get(i);
			WorldPoint to = points.get(i + 1);
			int steps = Math.max(Math.abs(from.getX() - to.getX()), Math.abs(from.getY() - to.getY()));
			for (int step = 0; step <= steps; step++)
			{
				int x = from.getX() + (to.getX() - from.getX()) * step / Math.max(1, steps);
				int y = from.getY() + (to.getY() - from.getY()) * step / Math.max(1, steps);
				Point point = toMinimap(new WorldPoint(x, y, from.getPlane()));
				if (point != null)
				{
					graphics.fillRect(point.getX(), point.getY(), 2, 2);
				}
			}
		}
	}

	private Point toMinimap(WorldPoint worldPoint)
	{
		LocalPoint local = LocalPoint.fromWorld(client, worldPoint);
		if (local == null)
		{
			return null;
		}
		return Perspective.localToMinimap(client, local);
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
}
