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
			setSortAngles();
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
			setSortAngles();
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

	/** Client camera angles (JAU) of the FPS eye; the GPU plugin depth-sorts see-through models with them. */
	volatile int sortYaw = -1, sortPitch;
	private java.lang.reflect.Field yawField, pitchField;
	private boolean fieldsTried;

	private void setSortAngles()
	{
		if (sortYaw < 0)
		{
			return;
		}
		if (!fieldsTried)
		{
			fieldsTried = true;
			Object g = findGpu(gpu);
			if (g != null)
			{
				try
				{
					yawField = g.getClass().getDeclaredField("cameraYaw");
					pitchField = g.getClass().getDeclaredField("cameraPitch");
					yawField.setAccessible(true);
					pitchField.setAccessible(true);
					gpuPlugin = g;
				}
				catch (ReflectiveOperationException | RuntimeException e)
				{
					yawField = pitchField = null;
				}
			}
		}
		if (yawField != null)
		{
			try
			{
				yawField.setInt(gpuPlugin, sortYaw & 2047);
				pitchField.setInt(gpuPlugin, sortPitch & 2047);
			}
			catch (ReflectiveOperationException | RuntimeException e)
			{
				yawField = null;
			}
		}
	}

	private Object gpuPlugin;

	/** Finds the GPU plugin under any number of wrappers (Mobile HD, ...). */
	static Object findGpu(Object cb)
	{
		for (int i = 0; i < 8 && cb != null; i++)
		{
			if (cb instanceof net.runelite.client.plugins.gpu.GpuPlugin)
			{
				return cb;
			}
			Object next = null;
			try
			{
				next = cb.getClass().getMethod("inner").invoke(cb);
			}
			catch (ReflectiveOperationException | RuntimeException e)
			{
				try
				{
					java.lang.reflect.Field f = cb.getClass().getDeclaredField("gpu");
					f.setAccessible(true);
					next = f.get(cb);
				}
				catch (ReflectiveOperationException | RuntimeException e2)
				{
					// not a wrapper
				}
			}
			cb = next;
		}
		return null;
	}

	/*
	 * Models with see-through faces are sorted and back-face culled on the CPU with the projection the
	 * game hands us, which is the real camera's; from the FPS eye that drops faces that face us. Our
	 * projection keeps every face (OpenGL's own culling, which uses the eye, removes the back ones)
	 * and sorts by distance from the eye.
	 */
	private Projection eyeProjection(Projection game, Scene scene)
	{
		return scene.getWorldViewId() == WorldView.TOPLEVEL ? view : game;
	}

	/** World (GPU axes: x, height, z) to view space, same rotation order as the GPU plugin's matrix. */
	static final class EyeProjection implements Projection
	{
		private volatile float[] p = new float[7];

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
			float dx = x - q[0], dz = z - q[2];
			float ys = q[5], yc = q[6];
			float vz = -ys * dx + yc * dz;
			// The uploader only culls when depth >= 50; a large negative depth skips its culling for every
			// face. Depth differences (what it sorts and bins by) are unchanged and stay inside the model's
			// bounds at any pitch because they are level distances.
			out[0] = 0;
			out[1] = 0;
			out[2] = vz * 0.95f - 100000f;
			return out;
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
