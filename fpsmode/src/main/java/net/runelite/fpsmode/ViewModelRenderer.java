package net.runelite.fpsmode;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Software-rendered first-person viewmodel. Draws the sorted gun/arm polygons,
 * applies the ADS pose, and owns the Ray Gun plasma muzzle effect.
 */
final class ViewModelRenderer
{
	static final double RAY_BLAST_TIME = 0.24;

	static Color blend(Color a, Color b, double t)
	{
		return new Color(
			(int) (a.getRed() + (b.getRed() - a.getRed()) * t),
			(int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
			(int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
	}

	static void draw(Graphics2D g, int ox, int oy, int vw, int vh, Gun gn,
		double aimT, double bobT, double switchT, double reloadT, double recoil,
		double flash, double rayBlast, boolean packed, Random rnd)
	{
		if (gn.mesh == null)
		{
			return;
		}
		double focal = vh * 1.1;
		double aim = aimT;
		double bob = Math.sin(bobT * 9) * 0.5 * (1 - 0.85 * aim);
		double sway = Math.cos(bobT * 4.5) * 0.6 * (1 - 0.85 * aim);
		double drop = switchT / 0.35 * 14
			+ (reloadT > 0 ? 6 * Math.sin(Math.min(1, reloadT / Math.max(0.01, gn.reload)) * Math.PI) : 0);
		double kickBack = recoil * 3.5 * (1 - 0.5 * aim);
		double kickUp = recoil * 0.22 * (1 - 0.5 * aim);
		double hipX = 7.5 + sway, hipY = 8.5 + bob + drop, hipZ = gn.view.hipZ - kickBack;
		double adsX = 0, adsY = -gn.view.sightY + drop, adsZ = gn.view.adsZ - kickBack * 0.4;
		double baseX = hipX + (adsX - hipX) * aim;
		double baseY = hipY + (adsY - hipY) * aim;
		double baseZ = hipZ + (adsZ - hipZ) * aim;
		double cu = Math.cos(-kickUp), su = Math.sin(-kickUp);
		double yaw = -0.06 * (1 - aim);
		double cyr = Math.cos(yaw), syr = Math.sin(yaw);
		int cx0 = ox + vw / 2, cy0 = oy + vh / 2;

		boolean rayGun = "Ray Gun".equals(gn.name);
		double rayGlow = rayGun ? Math.max(0, Math.min(1, rayBlast / RAY_BLAST_TIME)) : 0;
		// Only Pack-a-Punch tints the gun itself. The Ray Gun's green energy is drawn
		// as a forward muzzle blast so it reads as coming out of the barrel, not as a
		// green wash over the viewmodel.
		Color tint = packed ? new Color(255, 170, 50) : null;
		double tintAmt = tint == null ? 0 : 0.38;

		List<double[]> polys = new ArrayList<>();
		List<Color> colors = new ArrayList<>();
		for (GunMesh.Face face : gn.mesh.faces)
		{
			int n = face.pts.length;
			if (aim > 0.45)
			{
				double lz = 0;
				for (double[] p : face.pts)
				{
					lz += p[2];
				}
				// In ADS the butt stock is behind the shooter's eye. Hiding the rear of the
				// model keeps the sight picture clean and avoids a wall of polygons.
				if (lz / n < gn.view.sightZ - 1.2)
				{
					continue;
				}
			}
			double[] xs = new double[n], ys = new double[n], zs = new double[n];
			double depth = 0, cxc = 0, cyc = 0, czc = 0;
			boolean near = false;
			for (int i = 0; i < n; i++)
			{
				double[] p = face.pts[i];
				double x = p[0], y = p[1], z = p[2];
				double y1 = y * cu - z * su, z1 = y * su + z * cu;
				double x2 = x * cyr + z1 * syr, z2 = -x * syr + z1 * cyr;
				xs[i] = x2 + baseX;
				ys[i] = y1 + baseY;
				zs[i] = z2 + baseZ;
				depth += zs[i];
				cxc += xs[i];
				cyc += ys[i];
				czc += zs[i];
				if (zs[i] < 1)
				{
					near = true;
				}
			}
			if (near)
			{
				continue;
			}
			cxc /= n;
			cyc /= n;
			czc /= n;
			double[] nrm = face.normal;
			double ny1 = nrm[1] * cu - nrm[2] * su, nz1 = nrm[1] * su + nrm[2] * cu;
			double nx2 = nrm[0] * cyr + nz1 * syr, nz2 = -nrm[0] * syr + nz1 * cyr;
			if (nx2 * cxc + ny1 * cyc + nz2 * czc >= 0)
			{
				continue;
			}
			double diff = Math.max(0, -0.35 * nx2 - 0.72 * ny1 - 0.55 * nz2);
			double rim = Math.max(0, 0.55 * nx2 - 0.30 * ny1 - 0.20 * nz2);
			double spec = Math.pow(Math.max(0, -0.15 * nx2 - 0.55 * ny1 - 0.82 * nz2), 22) * 0.28;
			double light = 0.50 + 0.60 * diff + 0.20 * rim;
			double[] poly = new double[2 * n + 1];
			poly[0] = depth / n + face.depthBias;
			for (int i = 0; i < n; i++)
			{
				double z = Math.max(1, zs[i]);
				poly[1 + 2 * i] = cx0 + xs[i] * focal / z;
				poly[2 + 2 * i] = cy0 + ys[i] * focal / z;
			}
			polys.add(poly);
			Color c = face.color;
			int red = clamp(c.getRed() * light + 255 * spec);
			int green = clamp(c.getGreen() * light + 255 * spec);
			int blue = clamp(c.getBlue() * light + 255 * spec + 22 * rim);
			c = new Color(red, green, blue);
			if (tint != null)
			{
				c = blend(c, tint, tintAmt);
			}
			colors.add(c);
		}
		Integer[] order = new Integer[polys.size()];
		for (int i = 0; i < order.length; i++)
		{
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Double.compare(polys.get(b)[0], polys.get(a)[0]));
		for (int idx : order)
		{
			double[] poly = polys.get(idx);
			int n = (poly.length - 1) / 2;
			Polygon p = new Polygon();
			for (int i = 0; i < n; i++)
			{
				p.addPoint((int) Math.round(poly[1 + 2 * i]), (int) Math.round(poly[2 + 2 * i]));
			}
			g.setColor(colors.get(idx));
			g.fillPolygon(p);
		}

		double[] t = gn.mesh.muzzle;
		double my1 = t[1] * cu - t[2] * su, mz1 = t[1] * su + t[2] * cu;
		double mx2 = t[0] * cyr + mz1 * syr, mz2 = -t[0] * syr + mz1 * cyr;
		double mz = mz2 + baseZ;
		if (mz > 0.4)
		{
			int mx = (int) (cx0 + (mx2 + baseX) * focal / mz);
			int my = (int) (cy0 + (my1 + baseY) * focal / mz);
			if (rayGlow > 0)
			{
				drawRayBlast(g, mx, my, mz, focal, rayGlow, cx0, cy0, rnd);
			}
			else if (flash > 0)
			{
				drawMuzzleFlash(g, mx, my, mz, focal, cx0, cy0, rnd);
			}
		}
	}

	private static void drawMuzzleFlash(Graphics2D g, int mx, int my, double z, double focal,
		int cx, int cy, Random rnd)
	{
		int r = (int) (focal * 2.7 / Math.max(1, z));
		// Point the flash at the crosshair, away from the gun body, instead of drawing
		// a star centred on the muzzle that overlaps the receiver.
		double dx = cx - mx, dy = cy - my;
		double dl = Math.hypot(dx, dy);
		if (dl < 1)
		{
			dx = 0;
			dy = -1;
			dl = 1;
		}
		dx /= dl;
		dy /= dl;
		double px = -dy, py = dx;
		double len = r * (1.8 + rnd.nextDouble() * 0.4);
		double width = r * (0.55 + rnd.nextDouble() * 0.15);
		int bx = (int) (mx + dx * len), by = (int) (my + dy * len);

		for (int layer = 0; layer < 3; layer++)
		{
			double l = len * (1.0 - layer * 0.22);
			double w = width * (1.0 - layer * 0.28);
			int ex = (int) (mx + dx * l), ey = (int) (my + dy * l);
			Polygon flame = new Polygon();
			flame.addPoint(mx, my);
			flame.addPoint((int) (mx + dx * l * 0.45 + px * w), (int) (my + dy * l * 0.45 + py * w));
			flame.addPoint((int) (ex + px * w), (int) (ey + py * w));
			flame.addPoint((int) (ex + dx * w * 0.4), (int) (ey + dy * w * 0.4));
			flame.addPoint((int) (ex - px * w), (int) (ey - py * w));
			flame.addPoint((int) (mx + dx * l * 0.45 - px * w), (int) (my + dy * l * 0.45 - py * w));
			Color c = layer == 0 ? new Color(255, 120, 20, 150)
				: layer == 1 ? new Color(255, 190, 50, 220)
				: new Color(255, 250, 210, 245);
			g.setColor(c);
			g.fillPolygon(flame);
		}

		// Forward sparks.
		double base = Math.atan2(dy, dx);
		g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int i = 0; i < 5; i++)
		{
			double a = base + (rnd.nextDouble() - 0.5) * 1.0;
			double rr = r * (1.2 + rnd.nextDouble() * 1.4);
			g.setColor(new Color(255, 210, 110, 200));
			g.drawLine(mx, my, (int) (mx + Math.cos(a) * rr), (int) (my + Math.sin(a) * rr));
		}
		g.setStroke(new BasicStroke(1));
		g.setColor(new Color(255, 250, 210, 245));
		g.fillOval(mx - r / 3, my - r / 3, 2 * r / 3, 2 * r / 3);
	}

	private static void drawRayBlast(Graphics2D g, int mx, int my, double z, double focal, double glow,
		int cx, int cy, Random rnd)
	{
		double p = 1 - glow;
		int r = (int) (focal * (4.5 + 7.0 * p) / Math.max(1, z));
		int alpha = (int) (255 * glow);

		// The muzzle is at the far end of the barrel. Point the blast toward the crosshair
		// so the visible flame/cone is always ahead of the barrel instead of around/behind it.
		double dx = cx - mx, dy = cy - my;
		double dl = Math.hypot(dx, dy);
		if (dl < 1)
		{
			dx = 0;
			dy = -1;
			dl = 1;
		}
		dx /= dl;
		dy /= dl;
		double px = -dy, py = dx;

		// Layered forward cone. Deliberately no halo around/behind the gun; the green
		// energy should read as firing out of the barrel and away from the player.
		double len = r * (2.1 + 1.4 * p);
		double width = r * (0.8 + 0.5 * p);
		for (int layer = 0; layer < 3; layer++)
		{
			double l = len * (1.0 - layer * 0.24);
			double w = width * (1.0 - layer * 0.30);
			int bx = (int) (mx + dx * l), by = (int) (my + dy * l);
			Polygon cone = new Polygon();
			cone.addPoint(mx, my);
			cone.addPoint((int) (bx + px * w), (int) (by + py * w));
			cone.addPoint((int) (bx + dx * w * 0.35), (int) (by + dy * w * 0.35));
			cone.addPoint((int) (bx - px * w), (int) (by - py * w));
			Color c = layer == 0 ? new Color(55, 230, 95, Math.max(0, alpha / 3))
				: layer == 1 ? new Color(120, 255, 135, Math.max(0, alpha / 2))
				: new Color(235, 255, 210, Math.max(0, alpha));
			g.setColor(c);
			g.fillPolygon(cone);
		}

		// Forward sparks: only in the half-plane ahead of the muzzle.
		g.setStroke(new BasicStroke(Math.max(1, (float) (2.0 * glow)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		double baseAngle = Math.atan2(dy, dx);
		for (int i = 0; i < 8; i++)
		{
			double a = baseAngle + (rnd.nextDouble() - 0.5) * 1.3;
			double rr = r * (1.0 + 1.8 * rnd.nextDouble());
			g.setColor(new Color(100 + i * 12, 255, 110, Math.max(0, alpha / (2 + i % 3))));
			g.drawLine(mx, my, (int) (mx + Math.cos(a) * rr), (int) (my + Math.sin(a) * rr));
		}

		// Hot core at the barrel mouth.
		g.setColor(new Color(230, 255, 200, Math.max(0, alpha)));
		g.fillOval(mx - r / 2, my - r / 2, r, r);
		g.setColor(new Color(255, 255, 245, Math.max(0, alpha)));
		g.fillOval(mx - r / 4, my - r / 4, r / 2, r / 2);

		// Short forward centerline, not a full screen-wide beam.
		g.setStroke(new BasicStroke(Math.max(1, (int) (4 * glow)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(220, 255, 210, Math.max(0, alpha)));
		g.drawLine(mx, my, (int) (mx + dx * len * 0.7), (int) (my + dy * len * 0.7));
		g.setStroke(new BasicStroke(1));
	}

	static int clamp(double v)
	{
		return (int) Math.max(0, Math.min(255, v));
	}
}
