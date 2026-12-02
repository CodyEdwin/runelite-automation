package net.runelite.fpsmode;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Tiny flat-shaded polygon mesh used by the first-person viewmodel renderer.
 * Faces are sorted back-to-front by the renderer, so no depth buffer is needed.
 */
	final class GunMesh
	{
		static final class Face
		{
			final double[][] pts;
			final double[] normal;
			final Color color;
			final double depthBias;

			Face(double[][] pts, double[] normal, Color color)
			{
				this(pts, normal, color, 0);
			}

			Face(double[][] pts, double[] normal, Color color, double depthBias)
			{
				this.pts = pts;
				this.normal = normal;
				this.color = color;
				this.depthBias = depthBias;
			}
		}

		final List<Face> faces = new ArrayList<>();
		double[] muzzle = {0, 0, 0};

		GunMesh box(double x, double y, double z, double w, double h, double d, Color c)
		{
			double x0 = x - w / 2, x1 = x + w / 2, y0 = y - h / 2, y1 = y + h / 2, z0 = z - d / 2, z1 = z + d / 2;
			quad(c, 0, 0, -1, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
			quad(c, 0, 0, 1, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1);
			quad(c, -1, 0, 0, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1);
			quad(c, 1, 0, 0, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
			quad(c, 0, -1, 0, x0, y0, z0, x0, y0, z1, x1, y0, z1, x1, y0, z0);
			quad(c, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
			return this;
		}

		GunMesh tube(double x, double y, double z0, double z1, double r, Color c)
		{
			int n = 10;
			for (int i = 0; i < n; i++)
			{
				double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n, am = (a0 + a1) / 2;
				double xa = x + Math.cos(a0) * r, ya = y + Math.sin(a0) * r;
				double xb = x + Math.cos(a1) * r, yb = y + Math.sin(a1) * r;
				quad(c, Math.cos(am), Math.sin(am), 0, xa, ya, z0, xa, ya, z1, xb, yb, z1, xb, yb, z0);
			}
			double[][] front = new double[n][], back = new double[n][];
			for (int i = 0; i < n; i++)
			{
				double a = 2 * Math.PI * i / n;
				front[n - 1 - i] = new double[]{x + Math.cos(a) * r, y + Math.sin(a) * r, z1};
				back[i] = new double[]{x + Math.cos(a) * r, y + Math.sin(a) * r, z0};
			}
			faces.add(new Face(front, new double[]{0, 0, 1}, c.darker()));
			faces.add(new Face(back, new double[]{0, 0, -1}, c));
			return this;
		}

		GunMesh tubeBetween(double x0, double y0, double z0, double x1, double y1, double z1,
			double r0, double r1, Color c)
		{
			double ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
			double len = Math.sqrt(ax * ax + ay * ay + az * az);
			if (len < 1e-6)
			{
				return this;
			}
			double ux = 0, uy = 0, uz = 1;
			if (Math.abs(az) > 0.9 * len)
			{
				uy = 1;
				uz = 0;
			}
			double b1x = ay * uz - az * uy, b1y = az * ux - ax * uz, b1z = ax * uy - ay * ux;
			double bl = Math.sqrt(b1x * b1x + b1y * b1y + b1z * b1z);
			if (bl < 1e-6)
			{
				b1x = 1;
				b1y = 0;
				b1z = 0;
			}
			else
			{
				b1x /= bl;
				b1y /= bl;
				b1z /= bl;
			}
			double b2x = (ay * b1z - az * b1y) / len;
			double b2y = (az * b1x - ax * b1z) / len;
			double b2z = (ax * b1y - ay * b1x) / len;
			int n = 8;
			double[][] ring0 = new double[n][], ring1 = new double[n][];
			for (int i = 0; i < n; i++)
			{
				double a = 2 * Math.PI * i / n, ca = Math.cos(a), sa = Math.sin(a);
				ring0[i] = new double[]{x0 + (b1x * ca + b2x * sa) * r0,
					y0 + (b1y * ca + b2y * sa) * r0, z0 + (b1z * ca + b2z * sa) * r0};
				ring1[i] = new double[]{x1 + (b1x * ca + b2x * sa) * r1,
					y1 + (b1y * ca + b2y * sa) * r1, z1 + (b1z * ca + b2z * sa) * r1};
			}
			for (int i = 0; i < n; i++)
			{
				int j = (i + 1) % n;
				double a = 2 * Math.PI * (i + 0.5) / n, ca = Math.cos(a), sa = Math.sin(a);
				double nx = b1x * ca + b2x * sa, ny = b1y * ca + b2y * sa, nz = b1z * ca + b2z * sa;
				addFace(new double[][]{ring0[i], ring1[i], ring1[j], ring0[j]}, new double[]{nx, ny, nz}, c);
			}
			double nax = ax / len, nay = ay / len, naz = az / len;
			double[][] front = new double[n][], back = new double[n][];
			for (int i = 0; i < n; i++)
			{
				front[i] = ring1[i];
				back[n - 1 - i] = ring0[i];
			}
			addFace(front, new double[]{nax, nay, naz}, c.darker());
			addFace(back, new double[]{-nax, -nay, -naz}, c);
			return this;
		}

		GunMesh ring(double cx, double cy, double cz, double radius, double tubeRadius, Color c)
		{
			int n = 10;
			for (int i = 0; i < n; i++)
			{
				double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
				double x0 = cx + Math.cos(a0) * radius, y0 = cy + Math.sin(a0) * radius;
				double x1 = cx + Math.cos(a1) * radius, y1 = cy + Math.sin(a1) * radius;
				tubeBetween(x0, y0, cz, x1, y1, cz, tubeRadius, tubeRadius, c);
			}
			return this;
		}

		GunMesh ringYZ(double cx, double cy, double cz, double radius, double tubeRadius, Color c)
		{
			int n = 12;
			for (int i = 0; i < n; i++)
			{
				double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
				double y0 = cy + Math.cos(a0) * radius, z0 = cz + Math.sin(a0) * radius;
				double y1 = cy + Math.cos(a1) * radius, z1 = cz + Math.sin(a1) * radius;
				tubeBetween(cx, y0, z0, cx, y1, z1, tubeRadius, tubeRadius, c);
			}
			return this;
		}

		GunMesh ellipsoid(double cx, double cy, double cz, double rx, double ry, double rz, Color c)
		{
			int lat = 7, lon = 12;
			double[][] grid = new double[(lat + 1) * (lon + 1)][];
			for (int i = 0; i <= lat; i++)
			{
				double t = Math.PI * i / lat;
				double sy = Math.cos(t), sr = Math.sin(t);
				for (int j = 0; j <= lon; j++)
				{
					double p = 2 * Math.PI * j / lon;
					grid[i * (lon + 1) + j] = new double[]{
						cx + Math.cos(p) * sr * rx,
						cy + sy * ry,
						cz + Math.sin(p) * sr * rz};
				}
			}
			for (int i = 0; i < lat; i++)
			{
				for (int j = 0; j < lon; j++)
				{
					double[][] pts = {grid[i * (lon + 1) + j], grid[(i + 1) * (lon + 1) + j],
						grid[(i + 1) * (lon + 1) + j + 1], grid[i * (lon + 1) + j + 1]};
					double mx = (pts[0][0] + pts[1][0] + pts[2][0] + pts[3][0]) / 4 - cx;
					double my = (pts[0][1] + pts[1][1] + pts[2][1] + pts[3][1]) / 4 - cy;
					double mz = (pts[0][2] + pts[1][2] + pts[2][2] + pts[3][2]) / 4 - cz;
					double l = Math.sqrt(mx * mx / (rx * rx) + my * my / (ry * ry) + mz * mz / (rz * rz));
					if (l < 1e-9)
					{
						continue;
					}
					addFace(pts, new double[]{mx / (rx * rx) / l, my / (ry * ry) / l, mz / (rz * rz) / l}, c);
				}
			}
			return this;
		}

		GunMesh sideDisc(double x, double cy, double cz, double r, Color c)
		{
			int n = 22;
			for (int i = 0; i < n; i++)
			{
				double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
				addFace(new double[][]{{x, cy, cz},
					{x, cy + Math.cos(a0) * r, cz + Math.sin(a0) * r},
					{x, cy + Math.cos(a1) * r, cz + Math.sin(a1) * r}},
					new double[]{-1, 0, 0}, c, -0.45);
			}
			return this;
		}

		GunMesh sideSector(double x, double cy, double cz, double r0, double r1,
			double a0, double a1, Color c, int steps)
		{
			for (int i = 0; i < steps; i++)
			{
				double b0 = a0 + (a1 - a0) * i / steps, b1 = a0 + (a1 - a0) * (i + 1) / steps;
				double[][] pts = {
					{x, cy + Math.cos(b0) * r0, cz + Math.sin(b0) * r0},
					{x, cy + Math.cos(b1) * r0, cz + Math.sin(b1) * r0},
					{x, cy + Math.cos(b1) * r1, cz + Math.sin(b1) * r1},
					{x, cy + Math.cos(b0) * r1, cz + Math.sin(b0) * r1}};
				addFace(pts, new double[]{-1, 0, 0}, c, -0.7);
			}
			return this;
		}

		GunMesh muzzle(double x, double y, double z)
		{
			muzzle = new double[]{x, y, z};
			return this;
		}

		GunMesh copy()
		{
			GunMesh m = new GunMesh();
			for (Face f : faces)
			{
				double[][] pts = new double[f.pts.length][];
				for (int i = 0; i < pts.length; i++)
				{
					pts[i] = f.pts[i].clone();
				}
				m.faces.add(new Face(pts, f.normal.clone(), f.color, f.depthBias));
			}
			m.muzzle = muzzle.clone();
			return m;
		}

		GunMesh scale(double s)
		{
			for (Face f : faces)
			{
				for (double[] p : f.pts)
				{
					p[0] *= s;
					p[1] *= s;
					p[2] *= s;
				}
			}
			muzzle[0] *= s;
			muzzle[1] *= s;
			muzzle[2] *= s;
			return this;
		}

		void addFace(double[][] pts, double[] normal, Color c)
		{
			faces.add(new Face(pts, normal, c));
		}

		void addFace(double[][] pts, double[] normal, Color c, double depthBias)
		{
			faces.add(new Face(pts, normal, c, depthBias));
		}

		void merge(GunMesh other)
		{
			faces.addAll(other.faces);
		}

		private void quad(Color c, double nx, double ny, double nz, double... v)
		{
			faces.add(new Face(new double[][]{
				{v[0], v[1], v[2]}, {v[3], v[4], v[5]}, {v[6], v[7], v[8]}, {v[9], v[10], v[11]}},
				new double[]{nx, ny, nz}, c));
		}

		static double[] normalOf(double[][] pts)
		{
			double ax = pts[1][0] - pts[0][0], ay = pts[1][1] - pts[0][1], az = pts[1][2] - pts[0][2];
			double bx = pts[2][0] - pts[0][0], by = pts[2][1] - pts[0][1], bz = pts[2][2] - pts[0][2];
			double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
			double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
			if (l < 1e-9)
			{
				return null;
			}
			return new double[]{nx / l, ny / l, nz / l};
		}

		void addPoly(Color c, double[]... pts)
		{
			double[] n = normalOf(pts);
			if (n != null)
			{
				faces.add(new Face(pts, n, c));
			}
		}
	}
