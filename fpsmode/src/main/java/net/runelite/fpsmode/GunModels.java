package net.runelite.fpsmode;

import java.awt.Color;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads the bundled CC0 viewmodels, scales them into view space, and builds the
 * first-person weapon definitions. The arms/hands are kept in this class behind
 * SHOW_ARMS so the pose can be polished without touching gameplay code.
 */
final class GunModels
{
	private static final Map<String, GunMesh> MODEL_CACHE = new HashMap<>();
	private static final String MODEL_DIR = "/net/runelite/fpsmode/models/";
	// Arms are modelled and ready; flip this back on once the hand/grip pose is polished.
	private static final boolean SHOW_ARMS = false;

	// ---- CC0 model resources ----

	private static List<String> readResource(String name) throws IOException
	{
		InputStream in = GunModels.class.getResourceAsStream(MODEL_DIR + name);
		if (in == null)
		{
			throw new IOException("missing resource " + name);
		}
		List<String> lines = new ArrayList<>();
		try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)))
		{
			String line;
			while ((line = r.readLine()) != null)
			{
				lines.add(line);
			}
		}
		return lines;
	}

	private static Map<String, Color> loadMtl(String name)
	{
		Map<String, Color> colors = new HashMap<>();
		try
		{
			String cur = null;
			for (String raw : readResource(name))
			{
				String line = raw.trim();
				if (line.startsWith("newmtl "))
				{
					cur = line.substring(7).trim();
				}
				else if (line.startsWith("Kd ") && cur != null)
				{
					String[] t = line.split("\\s+");
					colors.put(cur, materialColor(Double.parseDouble(t[1]), Double.parseDouble(t[2]), Double.parseDouble(t[3])));
				}
			}
		}
		catch (Exception ignored)
		{
		}
		return colors;
	}

	private static Color materialColor(double r, double g, double b)
	{
		int rr = Math.max(62, srgb(r));
		int gg = Math.max(64, srgb(g));
		int bb = Math.max(68, srgb(b));
		return new Color(Math.min(255, (int) (rr * 1.12)), Math.min(255, (int) (gg * 1.12)), Math.min(255, (int) (bb * 1.12)));
	}

	private static int srgb(double v)
	{
		v = Math.max(0, Math.min(1, v));
		double s = v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
		return (int) Math.round(s * 255);
	}

	private static GunMesh loadModel(String file, double targetLength)
	{
		String key = file + "|" + targetLength;
		GunMesh cached = MODEL_CACHE.get(key);
		if (cached != null)
		{
			return cached.copy();
		}
		try
		{
			List<String> lines = readResource(file);
			Map<String, Color> colors = new HashMap<>();
			for (String raw : lines)
			{
				String line = raw.trim();
				if (line.startsWith("mtllib "))
				{
					colors.putAll(loadMtl(line.substring(7).trim()));
				}
			}
			List<double[]> verts = new ArrayList<>();
			GunMesh mesh = new GunMesh();
			Color fallback = new Color(90, 94, 102);
			String obj = "", mat = "";
			for (String raw : lines)
			{
				String line = raw.trim();
				if (line.startsWith("v "))
				{
					String[] t = line.split("\\s+");
					verts.add(new double[]{Double.parseDouble(t[1]), Double.parseDouble(t[2]), Double.parseDouble(t[3])});
				}
				else if (line.startsWith("o ") || line.startsWith("g "))
				{
					obj = line.substring(2).trim();
				}
				else if (line.startsWith("usemtl "))
				{
					mat = line.substring(7).trim();
				}
				else if (line.startsWith("f "))
				{
					String[] t = line.split("\\s+");
					double[][] pts = new double[t.length - 1][];
					boolean ok = true;
					for (int i = 1; i < t.length; i++)
					{
						String[] parts = t[i].split("/");
						int idx = Integer.parseInt(parts[0]);
						if (idx < 0)
						{
							idx = verts.size() + idx;
						}
						else
						{
							idx--;
						}
						if (idx < 0 || idx >= verts.size())
						{
							ok = false;
							break;
						}
						pts[i - 1] = verts.get(idx).clone();
						// Blender's +Y is up and the guns point down -Z. Our view space has +Y down
						// and +Z forward, so rotate the model 180 degrees around X as it is loaded.
						pts[i - 1][1] = -pts[i - 1][1];
						pts[i - 1][2] = -pts[i - 1][2];
					}
					if (ok && pts.length >= 3)
					{
						double[] n = GunMesh.normalOf(pts);
						if (n != null)
						{
							mesh.faces.add(new GunMesh.Face(pts, n, colors.getOrDefault(mat, fallback)));
						}
					}
				}
			}
			if (mesh.faces.isEmpty())
			{
				return null;
			}
			double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
			for (GunMesh.Face f : mesh.faces)
			{
				for (double[] p : f.pts)
				{
					minY = Math.min(minY, p[1]);
					maxY = Math.max(maxY, p[1]);
					minZ = Math.min(minZ, p[2]);
					maxZ = Math.max(maxZ, p[2]);
				}
			}
			double len = Math.max(0.0001, maxZ - minZ);
			double scale = targetLength / len;
			mesh.scale(scale);
			minZ *= scale;
			maxZ *= scale;
			double frontCut = maxZ - Math.max(0.8, targetLength * 0.025);
			double sx = 0, sy = 0;
			int n = 0;
			for (GunMesh.Face f : mesh.faces)
			{
				for (double[] p : f.pts)
				{
					if (p[2] >= frontCut)
					{
						sx += p[0];
						sy += p[1];
						n++;
					}
				}
			}
			mesh.muzzle((n == 0 ? 0 : sx / n), (n == 0 ? 0 : sy / n), maxZ);
			MODEL_CACHE.put(key, mesh.copy());
			return mesh;
		}
		catch (Exception e)
		{
			return null;
		}
	}

	private static GunView viewFor(GunMesh mesh)
	{
		double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (GunMesh.Face f : mesh.faces)
		{
			for (double[] p : f.pts)
			{
				minY = Math.min(minY, p[1]);
				maxY = Math.max(maxY, p[1]);
				minZ = Math.min(minZ, p[2]);
				maxZ = Math.max(maxZ, p[2]);
			}
		}
		double h = Math.max(1, maxY - minY), l = Math.max(1, maxZ - minZ);
		double sightY = minY + Math.max(0.7, h * 0.035);
		double sightZ = minZ + l * 0.28;
		double gripY = maxY - Math.max(1.4, h * 0.16);
		double gripZ = minZ + l * 0.30;
		double foreY = minY + h * 0.32;
		double foreZ = minZ + l * 0.62;
		// The downloaded models are centred around the origin. Put their butt stock roughly where the
		// old procedural guns' rear was, otherwise the model sits 20 cm too close to the eye.
		double hipZ = 24 - minZ;
		double adsZ = 16 - minZ;
		return new GunView(sightY, sightZ, gripY, gripZ, foreY, foreZ, hipZ, adsZ);
	}

	// ---- first-person arms/hands ----

	private static void addArms(GunMesh m, GunView v)
	{
		Color sleeve = new Color(62, 72, 54), cuff = new Color(30, 32, 34),
			skin = new Color(198, 146, 100), skinDark = new Color(164, 112, 76);

		double gx = 0, gy = v.gripY, gz = v.gripZ;
		double wx = gx + 3.0, wy = gy + 3.6, wz = gz - 0.5;
		double rx = gx + 7.0, ry = gy + 10.0, rz = gz - 4.0;
		double sx = gx + 11.0, sy = gy + 17.0, sz = gz - 10.0;
		m.tubeBetween(sx, sy, sz, rx, ry, rz, 2.2, 1.6, sleeve);
		m.tubeBetween(rx, ry, rz, wx, wy, wz, 1.6, 1.2, sleeve);
		m.tubeBetween(wx, wy, wz, wx + 0.1, wy - 0.3, wz + 0.5, 1.4, 1.35, cuff);
		addRightHand(m, gx, gy, gz, skin, skinDark);

		double fx = 0, fy = v.foreY, fz = v.foreZ;
		double lwx = fx - 2.0, lwy = fy + 4.2, lwz = fz - 0.5;
		double lx = fx - 6.5, ly = fy + 11.0, lz = fz - 4.0;
		double lx2 = fx - 10.5, ly2 = fy + 18.0, lz2 = fz - 10.0;
		m.tubeBetween(lx2, ly2, lz2, lx, ly, lz, 2.2, 1.6, sleeve);
		m.tubeBetween(lx, ly, lz, lwx, lwy, lwz, 1.6, 1.2, sleeve);
		m.tubeBetween(lwx, lwy, lwz, lwx + 0.2, lwy - 0.3, lwz + 0.5, 1.4, 1.35, cuff);
		addLeftHand(m, fx, fy, fz, skin, skinDark);
	}

	private static void addRightHand(GunMesh m, double x, double y, double z, Color skin, Color skinDark)
	{
		m.box(x + 1.9, y + 0.2, z + 0.8, 2.7, 3.6, 2.7, skin);
		for (int i = 0; i < 4; i++)
		{
			double fy = y - 1.3 + i * 0.85;
			m.tubeBetween(x + 2.1, fy, z - 1.0, x - 1.2, fy - 0.12, z - 1.45, 0.48, 0.4, skin);
		}
		m.tubeBetween(x + 1.8, y + 1.9, z + 0.6, x - 0.3, y + 2.2, z - 0.7, 0.56, 0.46, skinDark);
	}

	private static void addLeftHand(GunMesh m, double x, double y, double z, Color skin, Color skinDark)
	{
		m.box(x, y + 1.7, z, 3.5, 2.0, 3.2, skin);
		for (int i = 0; i < 4; i++)
		{
			double fz = z - 1.15 + i * 0.78;
			m.tubeBetween(x - 1.7, y + 1.3, fz, x - 0.35, y - 0.8, fz, 0.46, 0.37, skin);
		}
		m.tubeBetween(x + 1.9, y + 2.1, z + 0.9, x + 0.5, y + 0.4, z + 1.25, 0.54, 0.43, skinDark);
	}

	private static GunMesh fallbackGun(double length)
	{
		Color steel = new Color(105, 110, 120), dark = new Color(62, 65, 72), wood = new Color(120, 72, 36);
		return new GunMesh()
			.box(0, 0, 0, 3.4, 4.2, length * 0.75, steel)
			.box(0, 4.2, -length * 0.12, 2.6, 6.0, 3.5, dark)
			.box(0, 1.0, -length * 0.28, 2.8, 4.8, length * 0.28, wood)
			.muzzle(0, 0, length * 0.5);
	}

	private static void addLmgExtras(GunMesh m, double muzzleZ)
	{
		Color dark = new Color(48, 52, 58), gold = new Color(200, 160, 60);
		m.tubeBetween(-2.6, 4.8, 2.0, 2.6, 4.8, 2.0, 3.2, 3.2, dark);
		m.tubeBetween(-2.8, 4.8, 2.0, -2.2, 4.8, 2.0, 0.95, 0.95, gold);
		m.tubeBetween(2.2, 4.8, 2.0, 2.8, 4.8, 2.0, 0.95, 0.95, gold);
		m.box(0, -3.1, muzzleZ - 12, 1.1, 1.1, 7, dark);
	}

	private static GunMesh buildRayGun()
	{
		// BO1 Ray Gun: dark maroon receiver, black grip, cyan cold-cell bands,
		// brass trim, side gauge and the flared muzzle with a red-tipped rod.
		Color body = new Color(106, 38, 42), bodyHi = new Color(138, 50, 54),
			dark = new Color(28, 30, 34), black = new Color(18, 20, 24),
			cyan = new Color(96, 224, 244), gold = new Color(208, 166, 68),
			red = new Color(190, 44, 44), green = new Color(86, 222, 94), yellow = new Color(244, 220, 78);
		GunMesh m = new GunMesh();

		// Bulbous receiver and rear housing.
		m.ellipsoid(0, 0.2, -5.2, 3.15, 3.0, 3.7, body);
		m.tubeBetween(0, 0.2, -5.0, 0, 0.2, 6.0, 2.65, 2.45, body);
		m.box(0, -2.1, -0.5, 2.2, 1.25, 10, bodyHi);
		m.box(0, 2.85, -0.5, 2.3, 0.8, 9, body);
		m.box(0, 0.1, 5.5, 3.0, 3.2, 3.6, bodyHi);

		// Side gauge: bezel, green/yellow/red arcs, black centre and brass hub.
		m.ringYZ(-3.0, -0.2, -3.7, 2.35, 0.20, gold);
		m.sideDisc(-2.9, -0.2, -3.7, 2.25, dark);
		m.sideSector(-2.98, -0.2, -3.7, 1.15, 2.08, Math.toRadians(38), Math.toRadians(92), red, 5);
		m.sideSector(-2.98, -0.2, -3.7, 1.15, 2.08, Math.toRadians(92), Math.toRadians(132), yellow, 4);
		m.sideSector(-2.98, -0.2, -3.7, 1.15, 2.08, Math.toRadians(132), Math.toRadians(180), green, 5);
		m.sideDisc(-3.06, -0.2, -3.7, 1.13, black);
		m.sideDisc(-3.12, -0.2, -3.7, 0.34, gold);

		// Horizontal receiver ribs, side hatch and brass trim.
		for (double y = -0.8; y <= 2.2; y += 0.75)
		{
			m.box(-2.55, y, 1.2, 0.28, 0.16, 8.0, bodyHi);
		}
		m.box(-2.78, 1.25, 2.3, 0.45, 2.0, 4.6, dark);
		m.box(-3.0, 1.25, 2.3, 0.25, 1.5, 3.2, bodyHi);
		m.tubeBetween(-3.15, 1.25, 3.0, -3.45, 1.25, 3.0, 0.42, 0.42, gold);
		m.box(0, -1.7, 1.8, 0.16, 0.16, 9.0, gold);
		m.box(0, 2.55, 1.8, 0.16, 0.16, 9.0, gold);

		// Cold-cell barrel bands.
		m.tubeBetween(0, 0.2, 6.0, 0, 0.2, 15.5, 1.55, 1.4, dark);
		m.ring(0, 0.2, 8.2, 1.72, 0.34, cyan);
		m.ring(0, 0.2, 10.7, 1.78, 0.36, cyan);
		m.ring(0, 0.2, 13.2, 1.72, 0.34, cyan);
		m.ring(0, 0.2, 15.2, 1.7, 0.22, gold);

		// Flared muzzle, brass rivets and the long thin rod with a red tip.
		m.tubeBetween(0, 0.2, 15.5, 0, 0.2, 23.5, 1.45, 3.0, bodyHi);
		m.ring(0, 0.2, 23.4, 2.95, 0.28, gold);
		for (int i = 0; i < 8; i++)
		{
			double a = 2 * Math.PI * i / 8;
			double y = 0.2 + Math.sin(a) * 2.55;
			double z = 21.4;
			m.tubeBetween(Math.cos(a) * 2.45, y, z, Math.cos(a) * 2.8, y, z, 0.16, 0.16, gold);
		}
		m.tubeBetween(0, 0.2, 23.5, 0, 0.2, 30.0, 0.22, 0.16, gold);
		m.ellipsoid(0, 0.2, 30.5, 0.55, 0.55, 0.55, red);

		// Top rear loop and front ring sight.
		m.ringYZ(0, -3.85, -4.1, 1.15, 0.20, dark);
		m.box(0, -3.0, -4.1, 0.22, 1.1, 0.22, dark);
		m.box(0, -2.8, 16.0, 0.22, 1.5, 0.22, dark);
		m.ringYZ(0, -3.55, 16.0, 0.95, 0.13, gold);

		// Pistol grip with grooved faces, trigger and the big guard loop.
		m.box(0, 5.2, -5.8, 2.7, 6.8, 3.7, dark);
		for (double y = 2.6; y <= 7.6; y += 0.65)
		{
			m.box(0, y, -3.9, 2.35, 0.16, 0.22, bodyHi);
		}
		m.box(0, 4.2, -3.55, 0.35, 1.2, 0.45, gold);
		m.tubeBetween(0, 7.8, -6.0, 0, 7.4, -1.5, 0.30, 0.28, bodyHi);
		m.tubeBetween(0, 7.4, -1.5, 0, 4.8, 0.6, 0.30, 0.26, bodyHi);
		m.tubeBetween(0, 4.8, 0.6, 0, 1.6, 0.3, 0.26, 0.22, bodyHi);

		m.muzzle(0, 0.2, 30.9);
		return m;
	}

	static Gun[] buildGuns()
	{
		GunMesh pistol = loadModel("Pistol_Full_West.obj", 20);
		GunMesh smg = loadModel("SMG_Full_West.obj", 30);
		GunMesh shotgun = loadModel("Shotgun_Pump_West.obj", 36);
		GunMesh rifle = loadModel("Rifle_Assault_West.obj", 40);
		GunMesh lmg = loadModel("Rifle_Battle_West.obj", 46);
		GunMesh sniper = loadModel("Sniper_Rifle_West.obj", 50);
		GunMesh ray = buildRayGun();
		if (pistol == null)
		{
			pistol = fallbackGun(20);
		}
		if (smg == null)
		{
			smg = fallbackGun(30);
		}
		if (shotgun == null)
		{
			shotgun = fallbackGun(36);
		}
		if (rifle == null)
		{
			rifle = fallbackGun(40);
		}
		if (lmg == null)
		{
			lmg = fallbackGun(46);
		}
		if (sniper == null)
		{
			sniper = fallbackGun(50);
		}

		GunView vPistol = viewFor(pistol);
		GunView vSmg = viewFor(smg);
		GunView vShotgun = viewFor(shotgun);
		GunView vRifle = viewFor(rifle);
		GunView vLmg = viewFor(lmg);
		GunView vSniper = viewFor(sniper);
		addLmgExtras(lmg, lmg.muzzle[2]);
		GunView vRay = viewFor(ray);

		if (SHOW_ARMS)
		{
			addArms(pistol, vPistol);
			addArms(smg, vSmg);
			addArms(shotgun, vShotgun);
			addArms(rifle, vRifle);
			addArms(lmg, vLmg);
			addArms(sniper, vSniper);
			addArms(ray, vRay);
		}

		return new Gun[]{
			new Gun("Pistol", 40, 1, 0.26, 0.004, false, 12, 1.1, 0.35, 0, 0,
				new Color(255, 230, 160), pistol, vPistol),
			new Gun("SMG", 60, 1, 0.075, 0.02, true, 30, 1.5, 0.14, 1200, 0,
				new Color(255, 240, 180), smg, vSmg),
			new Gun("Shotgun", 18, 8, 0.85, 0.055, false, 8, 2.1, 0.9, 1800, 0,
				new Color(255, 170, 90), shotgun, vShotgun),
			new Gun("Assault Rifle", 120, 1, 0.11, 0.012, true, 30, 1.6, 0.26, 3000, 0,
				new Color(255, 230, 140), rifle, vRifle),
			new Gun("LMG", 150, 1, 0.085, 0.028, true, 100, 3.2, 0.32, 5000, 0,
				new Color(255, 200, 120), lmg, vLmg),
			new Gun("Sniper", 400, 1, 0.9, 0.0015, false, 5, 2.2, 1.1, 6500, 0,
				new Color(240, 245, 255), sniper, vSniper),
			new Gun("Ray Gun", 1000, 1, 0.20, 0.008, true, 20, 2.0, 0.62, 10000, 90,
				new Color(150, 255, 120), ray, vRay),
		};
	}

}
