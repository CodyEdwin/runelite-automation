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

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.coords.WorldPoint;

/**
 * The wiki's clockwise route around the eight Vale Totem sites. The points are
 * the wiki map's main-path waypoints, with the bank/totem ends added so each
 * segment joins the next.
 */
public final class Route
{
	public static final WorldPoint BANK = new WorldPoint(1416, 3350, 0);

	public static final List<Segment> SEGMENTS = List.of(
		segment("Bank to 1", TotemSite.ONE,
			new int[][]{{1417, 3348}, {1422, 3348}, {1425, 3346}, {1441, 3346}, {1445, 3342}, {1448, 3342}}),
		segment("1 to 2", TotemSite.TWO,
			new int[][]{{1436, 3346}, {1436, 3335}, {1444, 3327}, {1455, 3327}, {1460, 3322}, {1463, 3322},
				{1466, 3319}, {1471, 3319}, {1478, 3325}, {1478, 3330}}),
		segment("2 to 3", TotemSite.THREE,
			new int[][]{{1471, 3319}, {1471, 3315}, {1469, 3313}, {1448, 3313}, {1446, 3315}, {1438, 3315},
				{1438, 3308}}),
		segment("3 to 4", TotemSite.FOUR,
			new int[][]{{1438, 3315}, {1435, 3317}, {1430, 3317}, {1429, 3318}, {1424, 3318}, {1424, 3309},
				{1420, 3305}, {1420, 3297}, {1413, 3290}, {1413, 3289}}),
		segment("4 to 5", TotemSite.FIVE,
			new int[][]{{1411, 3289}, {1411, 3295}, {1407, 3299}, {1400, 3299}, {1398, 3297}, {1387, 3297},
				{1379, 3290}, {1379, 3282}}),
		segment("5 to 6", TotemSite.SIX,
			new int[][]{{1383, 3277}, {1383, 3278}, {1379, 3282}, {1374, 3282}, {1370, 3286}, {1367, 3286},
				{1362, 3296}, {1358, 3297}, {1355, 3300}, {1355, 3311}, {1354, 3312}, {1352, 3312},
				{1346, 3318}}),
		segment("6 to 7", TotemSite.SEVEN,
			new int[][]{{1346, 3323}, {1352, 3329}, {1357, 3329}, {1359, 3331}, {1359, 3336}, {1360, 3337},
				{1361, 3337}, {1369, 3344}, {1369, 3350}, {1364, 3355}, {1364, 3362}, {1368, 3366},
				{1368, 3372}}),
		segment("7 to 8", TotemSite.EIGHT,
			new int[][]{{1370, 3372}, {1374, 3369}, {1374, 3368}, {1380, 3363}, {1383, 3363}, {1385, 3361},
				{1385, 3354}, {1386, 3353}, {1386, 3350}, {1385, 3349}, {1385, 3346}, {1389, 3346},
				{1391, 3344}, {1391, 3341}, {1395, 3337}, {1395, 3331}}),
		segment("8 to bank", null,
			new int[][]{{1398, 3331}, {1403, 3331}, {1409, 3337}, {1413, 3337}, {1417, 3341}, {1417, 3349},
				{1416, 3350}})
	);

	private Route()
	{
	}

	private static Segment segment(String label, TotemSite destination, int[][] points)
	{
		List<WorldPoint> line = new ArrayList<>();
		if (destination == null)
		{
			line.add(TotemSite.EIGHT.getPoint());
		}
		else if (destination.ordinal() > 0)
		{
			line.add(TotemSite.values()[destination.ordinal() - 1].getPoint());
		}
		else
		{
			line.add(BANK);
		}
		for (int[] point : points)
		{
			line.add(new WorldPoint(point[0], point[1], 0));
		}
		if (destination != null)
		{
			line.add(destination.getPoint());
		}
		else
		{
			line.add(BANK);
		}
		return new Segment(label, destination, line);
	}

	public static final class Segment
	{
		private final String label;
		private final TotemSite destination;
		private final List<WorldPoint> points;

		Segment(String label, TotemSite destination, List<WorldPoint> points)
		{
			this.label = label;
			this.destination = destination;
			this.points = List.copyOf(points);
		}

		public String getLabel()
		{
			return label;
		}

		public TotemSite getDestination()
		{
			return destination;
		}

		public List<WorldPoint> getPoints()
		{
			return points;
		}
	}
}
