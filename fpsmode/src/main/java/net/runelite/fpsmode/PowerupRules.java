package net.runelite.fpsmode;

/**
 * Power-up behaviour copied from Black Ops 1 where possible.
 *
 * <p>Only one power-up may exist on the map at a time. Normal zombies have a 4%
 * drop chance; our custom bosses always drop one. Power-ups live for 30 seconds.
 * Insta-Kill and Double Points last 30 seconds. Nuke awards 400 points and does
 * not pay normal kill points; Carpenter awards 200 (we use the heal adaptation
 * because this map has no barriers).</p>
 */
final class PowerupRules
{
	static final double DROP_CHANCE = 0.04;
	static final double LIFETIME = 30;
	static final double INSTA_KILL_TIME = 30;
	static final double DOUBLE_POINTS_TIME = 30;
	static final int NUKE_POINTS = 400;
	static final int CARPENTER_POINTS = 200;

	private PowerupRules()
	{
	}
}
