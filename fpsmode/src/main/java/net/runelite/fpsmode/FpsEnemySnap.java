package net.runelite.fpsmode;

/** One zombie in a host snapshot. Public fields are serialized by Gson. */
public class FpsEnemySnap
{
	public int id;
	public int kind;
	public double x, y;
	public int hp, maxHp, height, radius;
	public int anim; // 0 walk, 1 ready, 2 attack, 3 dying
	public boolean dying;

	public FpsEnemySnap()
	{
	}
}
