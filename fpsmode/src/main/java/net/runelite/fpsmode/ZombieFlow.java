package net.runelite.fpsmode;

import java.util.Arrays;
import java.util.Random;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.WorldView;

/**
 * Tile flow field for zombie navigation and spawn selection.
 *
 * <p>A breadth-first distance field is rebuilt from the player a few times per
 * second. Zombies walk toward the neighbouring tile with the lowest distance,
 * so they follow corners instead of clipping through walls. Spawns are chosen
 * only from tiles that are actually reachable from the player, which stops
 * zombies appearing on the wrong side of a wall or on top of the player.</p>
 */
final class ZombieFlow
{
	private int[] flow, flowQueue;
	private int flowW, flowH, flowPx, flowPy;
	private double flowT = -999;

	void reset()
	{
		flow = null;
		flowT = -999;
	}

	void ensure(WorldView wv, double ex, double ey, double time)
	{
		int sizeX = wv.getSizeX(), sizeY = wv.getSizeY();
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		int px = Math.max(1, Math.min(sizeX - 2, (int) (ex - baseX) >> 7));
		int py = Math.max(1, Math.min(sizeY - 2, (int) (ey - baseY) >> 7));
		if (flow != null && flowW == sizeX && flowH == sizeY && time - flowT < 0.35
			&& px == flowPx && py == flowPy)
		{
			return;
		}
		if (flow == null || flow.length != sizeX * sizeY)
		{
			flow = new int[sizeX * sizeY];
			flowQueue = new int[sizeX * sizeY];
		}
		Arrays.fill(flow, -1);
		flowW = sizeX;
		flowH = sizeY;
		int sx = px, sy = py;
		if (!walkableTile(wv, sx, sy))
		{
			int best = -1, bestD = Integer.MAX_VALUE;
			for (int ty = Math.max(1, py - 4); ty <= Math.min(sizeY - 2, py + 4); ty++)
			{
				for (int tx = Math.max(1, px - 4); tx <= Math.min(sizeX - 2, px + 4); tx++)
				{
					if (!walkableTile(wv, tx, ty))
					{
						continue;
					}
					int d = Math.abs(tx - px) + Math.abs(ty - py);
					if (d < bestD)
					{
						bestD = d;
						best = ty * sizeX + tx;
					}
				}
			}
			if (best < 0)
			{
				flowT = time;
				flowPx = px;
				flowPy = py;
				return;
			}
			sx = best % sizeX;
			sy = best / sizeX;
		}
		flowPx = sx;
		flowPy = sy;
		flowT = time;
		int head = 0, tail = 0;
		flow[sy * sizeX + sx] = 0;
		flowQueue[tail++] = sy * sizeX + sx;
		final int[] dx = {1, -1, 0, 0}, dy = {0, 0, 1, -1};
		while (head < tail)
		{
			int cur = flowQueue[head++];
			int cx = cur % sizeX, cy = cur / sizeX;
			int cd = flow[cur];
			for (int i = 0; i < 4; i++)
			{
				int nx = cx + dx[i], ny = cy + dy[i];
				if (nx < 1 || ny < 1 || nx >= sizeX - 1 || ny >= sizeY - 1)
				{
					continue;
				}
				int ni = ny * sizeX + nx;
				if (flow[ni] >= 0 || !walkableTile(wv, nx, ny))
				{
					continue;
				}
				if (!FpsModePlugin.canMove(wv, (cx << 7) + 64, (cy << 7) + 64,
					(nx << 7) + 64, (ny << 7) + 64))
				{
					continue;
				}
				flow[ni] = cd + 1;
				flowQueue[tail++] = ni;
			}
		}
	}

	boolean walkableTile(WorldView wv, int tx, int ty)
	{
		if (tx < 2 || ty < 2 || tx >= wv.getSizeX() - 2 || ty >= wv.getSizeY() - 2)
		{
			return false;
		}
		return walkable(wv, wv.getBaseX() * 128.0 + (tx << 7) + 64,
			wv.getBaseY() * 128.0 + (ty << 7) + 64);
	}

	boolean canSee(WorldView wv, double ax, double ay, double bx, double by)
	{
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		double dx = bx - ax, dy = by - ay;
		double d = Math.hypot(dx, dy);
		if (d < 1)
		{
			return true;
		}
		int steps = Math.max(1, (int) Math.ceil(d / 32));
		double px = ax, py = ay;
		for (int i = 1; i <= steps; i++)
		{
			double nx = ax + dx * i / steps, ny = ay + dy * i / steps;
			if (!FpsModePlugin.canMove(wv, px - baseX, py - baseY, nx - baseX, ny - baseY))
			{
				return false;
			}
			px = nx;
			py = ny;
		}
		return true;
	}

	double[] randomSpawn(WorldView wv, double ex, double ey, double min, double max, Random rnd)
	{
		if (flow == null)
		{
			return null;
		}
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		int sizeX = wv.getSizeX(), sizeY = wv.getSizeY();
		// Prefer tiles that are behind cover so zombies do not pop into view in front of the player.
		for (int pass = 0; pass < 2; pass++)
		{
			for (int tries = 0; tries < 80; tries++)
			{
				double a = rnd.nextDouble() * 2 * Math.PI;
				double d = (min + rnd.nextDouble() * (max - min)) * 128;
				int tx = (int) (ex + Math.cos(a) * d - baseX) >> 7;
				int ty = (int) (ey + Math.sin(a) * d - baseY) >> 7;
				if (tx < 2 || ty < 2 || tx >= sizeX - 2 || ty >= sizeY - 2)
				{
					continue;
				}
				int fd = flow[ty * sizeX + tx];
				if (fd < min || fd > max || !walkableTile(wv, tx, ty))
				{
					continue;
				}
				double x = baseX + (tx << 7) + 64, y = baseY + (ty << 7) + 64;
				if (pass == 0 && canSee(wv, x, y, ex, ey))
				{
					continue;
				}
				return new double[]{x, y};
			}
		}
		// Confined areas may not have a ring at the requested distance. Use the farthest
		// reachable tile instead of dropping a zombie on top of the player.
		int best = -1, bestD = -1;
		for (int ty = 2; ty < sizeY - 2; ty++)
		{
			for (int tx = 2; tx < sizeX - 2; tx++)
			{
				int fd = flow[ty * sizeX + tx];
				if (fd >= min && fd > bestD && walkableTile(wv, tx, ty))
				{
					bestD = fd;
					best = ty * sizeX + tx;
				}
			}
		}
		if (best < 0)
		{
			for (int ty = 2; ty < sizeY - 2; ty++)
			{
				for (int tx = 2; tx < sizeX - 2; tx++)
				{
					int fd = flow[ty * sizeX + tx];
					if (fd >= 3 && fd > bestD && walkableTile(wv, tx, ty))
					{
						bestD = fd;
						best = ty * sizeX + tx;
					}
				}
			}
		}
		if (best < 0)
		{
			return null;
		}
		int tx = best % sizeX, ty = best / sizeX;
		return new double[]{baseX + (tx << 7) + 64, baseY + (ty << 7) + 64};
	}

	static boolean walkable(WorldView wv, double x, double y)
	{
		int tx = (int) (x - wv.getBaseX() * 128.0) >> 7;
		int ty = (int) (y - wv.getBaseY() * 128.0) >> 7;
		if (tx < 2 || ty < 2 || tx >= wv.getSizeX() - 2 || ty >= wv.getSizeY() - 2)
		{
			return false;
		}
		CollisionData[] maps = wv.getCollisionMaps();
		if (maps == null || maps[wv.getPlane()] == null)
		{
			return true;
		}
		int[][] fl = maps[wv.getPlane()].getFlags();
		return (fl[tx][ty] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_FLOOR)) == 0;
	}
	/**
	 * Returns the next point a zombie should walk toward: the centre of the
	 * lowest-flow neighbouring tile, the player when already in the player's
	 * tile, or null when no reachable path exists.
	 */
	double[] nextTarget(WorldView wv, double x, double y, double ex, double ey)
	{
		if (flow == null || flowW <= 0 || flowH <= 0)
		{
			return null;
		}
		double baseX = wv.getBaseX() * 128.0, baseY = wv.getBaseY() * 128.0;
		int zx = (int) (x - baseX) >> 7, zy = (int) (y - baseY) >> 7;
		if (zx < 1 || zy < 1 || zx >= flowW - 1 || zy >= flowH - 1)
		{
			return null;
		}
		int cur = flow[zy * flowW + zx];
		if (cur < 0)
		{
			return null;
		}
		if (cur == 0)
		{
			return new double[]{ex, ey};
		}
		int best = cur, bx = zx, by = zy;
		final int[] ox = {1, -1, 0, 0}, oy = {0, 0, 1, -1};
		for (int i = 0; i < 4; i++)
		{
			int nx = zx + ox[i], ny = zy + oy[i];
			if (nx < 1 || ny < 1 || nx >= flowW - 1 || ny >= flowH - 1)
			{
				continue;
			}
			int fd = flow[ny * flowW + nx];
			if (fd >= 0 && fd < best)
			{
				best = fd;
				bx = nx;
				by = ny;
			}
		}
		if (best < cur)
		{
			return new double[]{baseX + (bx << 7) + 64, baseY + (by << 7) + 64};
		}
		return new double[]{ex, ey};
	}

}
