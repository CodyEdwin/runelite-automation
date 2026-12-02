package net.runelite.fpsmode;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RadialGradientPaint;
import java.awt.geom.Point2D;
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
		Color tint = packed ? new Color(255, 170, 50) : null;
		if (tint == null && rayGlow > 0)
		{
			tint = new Color(130, 255, 120);
		}
		double tintAmt = tint == null ? 0 : (packed ? 0.38 : 0.20 * rayGlow);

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
				drawRayBlast(g, mx, my, mz, focal, rayGlow, ox, oy, vw, vh, cx0, cy0, rnd);
			}
			else if (flash > 0)
			{
				drawMuzzleFlash(g, mx, my, mz, focal, rnd);
			}
		}
	}

	private static void drawMuzzleFlash(Graphics2D g, int mx, int my, double z, double focal, Random rnd)
	{
		int r = (int) (focal * 3.2 / Math.max(1, z));
		Polygon star = new Polygon();
		double rot = rnd.nextDouble();
		for (int i = 0; i < 16; i++)
		{
			double a = rot + i * Math.PI / 8, rr = (i % 2 == 0 ? r : r * 0.4);
			star.addPoint(mx + (int) (Math.cos(a) * rr), my + (int) (Math.sin(a) * rr));
		}
		g.setColor(new Color(255, 170, 40, 220));
		g.fillPolygon(star);
		g.setColor(new Color(255, 250, 200, 240));
		g.fillOval(mx - r / 3, my - r / 3, 2 * r / 3, 2 * r / 3);
	}

	private static void drawRayBlast(Graphics2D g, int mx, int my, double z, double focal, double glow,
		int ox, int oy, int vw, int vh, int cx, int cy, Random rnd)
	{
		double p = 1 - glow;
		int r = (int) (focal * (5.0 + 7.0 * p) / Math.max(1, z));
		int alpha = (int) (255 * glow);
		int screenAlpha = (int) (75 * glow);
		if (screenAlpha > 0)
		{
			g.setPaint(new RadialGradientPaint(new Point2D.Float(mx, my), Math.max(vw, vh) * 0.85f,
				new float[]{0f, 0.22f, 0.58f, 1f},
				new Color[]{new Color(120, 255, 150, screenAlpha),
					new Color(80, 230, 110, screenAlpha * 2 / 3),
					new Color(40, 170, 80, screenAlpha / 3), new Color(0, 0, 0, 0)}));
			g.fillRect(ox, oy, vw, vh);
		}
		g.setColor(new Color(70, 255, 120, Math.max(0, alpha / 5)));
		g.fillOval(mx - 2 * r, my - 2 * r, 4 * r, 4 * r);
		g.setStroke(new BasicStroke(2 + 3 * (float) glow, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int i = 0; i < 3; i++)
		{
			int rr = (int) (r * (1.0 + i * 0.55 + p * 0.7));
			g.setColor(new Color(70 + i * 30, 255, 110 + i * 20, Math.max(0, alpha / (i + 2))));
			g.drawOval(mx - rr, my - rr, 2 * rr, 2 * rr);
		}
		Polygon star = new Polygon();
		double rot = rnd.nextDouble() * Math.PI;
		for (int i = 0; i < 28; i++)
		{
			double a = rot + i * Math.PI / 14;
			double rr = (i % 2 == 0 ? r * (1.35 + 0.15 * Math.sin(i)) : r * 0.38);
			star.addPoint(mx + (int) (Math.cos(a) * rr), my + (int) (Math.sin(a) * rr));
		}
		g.setColor(new Color(120, 255, 130, Math.max(0, alpha)));
		g.fillPolygon(star);
		g.setColor(new Color(235, 255, 210, Math.max(0, alpha)));
		g.fillOval(mx - r / 2, my - r / 2, r, r);
		g.setColor(new Color(255, 255, 245, Math.max(0, alpha)));
		g.fillOval(mx - r / 4, my - r / 4, r / 2, r / 2);
		g.setStroke(new BasicStroke(Math.max(2, (int) (8 * glow)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(80, 255, 120, Math.max(0, alpha / 3)));
		g.drawLine(mx, my, cx, cy);
		g.setStroke(new BasicStroke(Math.max(1, (int) (3 * glow)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(235, 255, 220, Math.max(0, alpha)));
		g.drawLine(mx, my, cx, cy);
		g.setStroke(new BasicStroke(1));
	}

	static int clamp(double v)
	{
		return (int) Math.max(0, Math.min(255, v));
	}
}
