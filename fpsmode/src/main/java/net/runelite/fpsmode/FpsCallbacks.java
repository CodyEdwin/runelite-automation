package net.runelite.fpsmode;

import java.util.Set;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.Projection;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.SceneTileModel;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Texture;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.hooks.DrawCallbacks;

/** Forwards every draw call unchanged, except that the top-level scene is drawn from the FPS eye. */
public final class FpsCallbacks implements DrawCallbacks
{
	/** Replaces the camera of the top-level scene: {x, y, z, pitch, yaw}, changed in place. */
	interface Eye
	{
		void apply(float[] camera);
	}

	final DrawCallbacks gpu;
	private final Eye eye;
	private final float[] camera = new float[5];
	private final float[] real = new float[5];
	private final boolean[] radians = {true};
	private final EyeProjection view = new EyeProjection();
	private volatile int calibrated; // 0 not yet, 1 ok, -1 failed (pass the game's projection through)

	FpsCallbacks(DrawCallbacks gpu, Eye eye)
	{
		this.gpu = gpu;
		this.eye = eye;
	}

	/** The wrapped callbacks; other plugins that wrap the GPU plugin look through this. */
	public DrawCallbacks inner()
	{
		return gpu;
	}

	@Override
	public void draw(int overlayColor)
	{
		gpu.draw(overlayColor);
	}

	@Override
	public void postSceneDraw(Scene scene)
	{
		gpu.postSceneDraw(scene);
	}

	@Override
	public void draw(Projection projection, Scene scene, Renderable renderable, int orientation, int x, int y, int z, long hash)
	{
		gpu.draw(projection, scene, renderable, orientation, x, y, z, hash);
	}

	@Override
	public void drawScenePaint(Scene scene, SceneTilePaint paint, int plane, int tileX, int tileZ)
	{
		gpu.drawScenePaint(scene, paint, plane, tileX, tileZ);
	}

	@Override
	public void drawSceneTileModel(Scene scene, SceneTileModel model, int tileX, int tileZ)
	{
		gpu.drawSceneTileModel(scene, model, tileX, tileZ);
	}

	@Override
	public void drawScene(double cameraX, double cameraY, double cameraZ, double cameraPitch, double cameraYaw, int plane)
	{
		gpu.drawScene(cameraX, cameraY, cameraZ, cameraPitch, cameraYaw, plane);
	}

	@Override
	public void postDrawScene()
	{
		gpu.postDrawScene();
	}

	@Override
	public void animate(Texture texture, int diff)
	{
		gpu.animate(texture, diff);
	}

	@Override
	public void loadScene(Scene scene)
	{
		gpu.loadScene(scene);
	}

	@Override
	public void swapScene(Scene scene)
	{
		gpu.swapScene(scene);
	}

	@Override
	public boolean tileInFrustum(Scene scene, float pitchSin, float pitchCos, float yawSin, float yawCos, int cameraX, int cameraY, int cameraZ, int plane, int msx, int msy)
	{
		return gpu.tileInFrustum(scene, pitchSin, pitchCos, yawSin, yawCos, cameraX, cameraY, cameraZ, plane, msx, msy);
	}

	@Override
	public boolean zoneInFrustum(int zoneX, int zoneZ, int maxY, int minY)
	{
		// Only asked while FPS mode sets ZBUF_ZONE_FRUSTUM_CHECK: draw every loaded zone.
		return true;
	}

	@Override
	public void loadScene(WorldView worldView, Scene scene)
	{
		gpu.loadScene(worldView, scene);
	}

	@Override
	public void despawnWorldView(WorldView worldView)
	{
		gpu.despawnWorldView(worldView);
	}

	@Override
	public void preSceneDraw(Scene scene, Projection entityProjection, float cameraX, float cameraY, float cameraZ, float cameraPitch, float cameraYaw,
		int minLevel, int level, int maxLevel, Set<Integer> hideRoofIds)
	{
		if (scene.getWorldViewId() == WorldView.TOPLEVEL)
		{
			look(cameraX, cameraY, cameraZ, cameraPitch, cameraYaw);
			gpu.preSceneDraw(scene, entityProjection, camera[0], camera[1], camera[2], camera[3], camera[4], minLevel, level, maxLevel, hideRoofIds);
			return;
		}
		gpu.preSceneDraw(scene, entityProjection, cameraX, cameraY, cameraZ, cameraPitch, cameraYaw, minLevel, level, maxLevel, hideRoofIds);
	}

	@Override
	@SuppressWarnings("deprecation")
	public void preSceneDraw(Scene scene, float cameraX, float cameraY, float cameraZ, float cameraPitch, float cameraYaw,
		int minLevel, int level, int maxLevel, Set<Integer> hideRoofIds)
	{
		if (scene.getWorldViewId() == WorldView.TOPLEVEL)
		{
			look(cameraX, cameraY, cameraZ, cameraPitch, cameraYaw);
			gpu.preSceneDraw(scene, camera[0], camera[1], camera[2], camera[3], camera[4], minLevel, level, maxLevel, hideRoofIds);
			return;
		}
		gpu.preSceneDraw(scene, cameraX, cameraY, cameraZ, cameraPitch, cameraYaw, minLevel, level, maxLevel, hideRoofIds);
	}

	private void look(float x, float y, float z, float pitch, float yaw)
	{
		camera[0] = real[0] = x;
		camera[1] = real[1] = y;
		camera[2] = real[2] = z;
		camera[3] = real[3] = pitch;
		camera[4] = real[4] = yaw;
		eye.apply(camera);
		boolean rad = Math.abs(real[3]) < 7;
		radians[0] = rad;
		view.set(camera[0], camera[1], camera[2], rad ? camera[3] : camera[3] * RAD, rad ? camera[4] : camera[4] * RAD);
	}

	private static final float RAD = (float) (2 * Math.PI / 2048);

	/*
	 * Models drawn with face sorting are back-face culled with the projection the game hands us,
	 * which is the real camera's. From the FPS eye that drops faces that do face us, so those models
	 * get our own projection instead, calibrated once against the game's for its sign conventions.
	 */
	private Projection eyeProjection(Projection game, Scene scene)
	{
		if (scene.getWorldViewId() != WorldView.TOPLEVEL || calibrated < 0)
		{
			return game;
		}
		if (calibrated == 0)
		{
			calibrate(game);
			if (calibrated < 0)
			{
				return game;
			}
		}
		return view;
	}

	private synchronized void calibrate(Projection game)
	{
		if (calibrated != 0)
		{
			return;
		}
		boolean rad = radians[0];
		EyeProjection r = new EyeProjection();
		r.set(real[0], real[1], real[2], rad ? real[3] : real[3] * RAD, rad ? real[4] : real[4] * RAD);
		float[] w = r.unproject(300, 200, 1000);
		float[] g = game.project(w[0], w[1], w[2], new float[3]);
		float[] o = r.project(w[0], w[1], w[2], new float[3]);
		if (!(g[2] > 0) || o[2] <= 0 || g[0] == 0 || g[1] == 0)
		{
			calibrated = -1;
			return;
		}
		view.sx = Math.signum(g[0] / g[2]);
		view.sy = Math.signum(g[1] / g[2]);
		calibrated = 1;
	}

	/** World (GPU axes: x, height, z) to view space, same rotation order as the GPU plugin's matrix. */
	static final class EyeProjection implements Projection
	{
		private volatile float[] p = new float[7];
		float sx = 1, sy = 1;

		void set(float x, float y, float z, float pitch, float yaw)
		{
			p = new float[]{x, y, z, (float) Math.sin(pitch), (float) Math.cos(pitch), (float) Math.sin(yaw), (float) Math.cos(yaw)};
		}

		@Override
		public float[] project(float x, float y, float z)
		{
			return project(x, y, z, new float[3]);
		}

		@Override
		public float[] project(float x, float y, float z, float[] out)
		{
			float[] q = p;
			float dx = x - q[0], dy = y - q[1], dz = z - q[2];
			float ps = q[3], pc = q[4], ys = q[5], yc = q[6];
			float vx = yc * dx + ys * dz;
			float vz = -ys * dx + yc * dz;
			float vy = pc * dy - ps * vz;
			float depth = ps * dy + pc * vz;
			// The GPU plugin bins faces by depth relative to the model's centre and asserts the bin is
			// inside the model's bounds, which only holds for the game's downward-looking camera. So
			// report the level (yaw-only) depth, which stays inside those bounds at any pitch, and scale
			// x/y so x/depth and y/depth are still the true perspective used for back-face culling.
			float level = vz * 0.95f;
			float k = depth > 1 ? level / depth : 0;
			out[0] = vx * sx * k;
			out[1] = vy * sy * k;
			out[2] = level;
			return out;
		}

		float[] unproject(float vx, float vy, float depth)
		{
			float[] q = p;
			float ps = q[3], pc = q[4], ys = q[5], yc = q[6];
			float dy = pc * vy + ps * depth;
			float vz = -ps * vy + pc * depth;
			float dx = yc * vx - ys * vz;
			float dz = ys * vx + yc * vz;
			return new float[]{dx + q[0], dy + q[1], dz + q[2]};
		}
	}

	@Override
	public void drawPass(Projection entityProjection, Scene scene, int pass)
	{
		gpu.drawPass(entityProjection, scene, pass);
	}

	@Override
	public void drawZoneOpaque(Projection entityProjection, Scene scene, int zx, int zz)
	{
		gpu.drawZoneOpaque(entityProjection, scene, zx, zz);
	}

	@Override
	public void drawZoneAlpha(Projection entityProjection, Scene scene, int level, int zx, int zz)
	{
		gpu.drawZoneAlpha(entityProjection, scene, level, zx, zz);
	}

	@Override
	public void drawDynamic(Projection worldProjection, Scene scene, TileObject tileObject, Renderable r, Model m, int orient, int x, int y, int z)
	{
		try
		{
			gpu.drawDynamic(eyeProjection(worldProjection, scene), scene, tileObject, r, m, orient, x, y, z);
		}
		catch (AssertionError | RuntimeException e)
		{
			// skip one model rather than take down the frame
		}
	}

	@Override
	public void drawDynamic(int renderThreadId, Projection worldProjection, Scene scene, TileObject tileObject, Renderable r, Model m, int orient, int x, int y, int z)
	{
		try
		{
			gpu.drawDynamic(renderThreadId, eyeProjection(worldProjection, scene), scene, tileObject, r, m, orient, x, y, z);
		}
		catch (AssertionError | RuntimeException e)
		{
			// skip one model rather than take down the frame
		}
	}

	@Override
	public void drawTemp(Projection worldProjection, Scene scene, GameObject gameObject, Model m, int orient, int x, int y, int z)
	{
		try
		{
			gpu.drawTemp(eyeProjection(worldProjection, scene), scene, gameObject, m, orient, x, y, z);
		}
		catch (AssertionError | RuntimeException e)
		{
			// skip one model rather than take down the frame
		}
	}

	@Override
	public void invalidateZone(Scene scene, int zx, int zz)
	{
		gpu.invalidateZone(scene, zx, zz);
	}
}
