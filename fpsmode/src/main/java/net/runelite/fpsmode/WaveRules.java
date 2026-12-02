package net.runelite.fpsmode;

/**
 * Black Ops 1 solo round rules.
 *
 * <p>The total number of zombies is fixed per round, while the map is capped at
 * 24 concurrently alive. Spawns are one every two seconds on round one and 5%
 * faster each round, down to a 0.08 s floor. Health is 150 + 100 per round up
 * to round nine, then grows by 10% per round.</p>
 */
final class WaveRules
{
	static final int MAX_ALIVE = 24;

	private static final int[] EARLY_COUNTS = {6, 8, 13, 18, 24, 27, 28, 28, 29};

	private WaveRules()
	{
	}

	/** Total zombies that must be killed to clear the round. */
	static int zombieCount(int round)
	{
		if (round <= 9)
		{
			return EARLY_COUNTS[Math.max(0, round - 1)];
		}
		return MAX_ALIVE + (int) Math.floor(0.09 * round * round);
	}

	/** Zombie health in BO1 terms, before our difficulty-mode multiplier. */
	static double zombieHealth(int round)
	{
		if (round <= 9)
		{
			return 150 + (round - 1) * 100.0;
		}
		return 950 * Math.pow(1.1, round - 9);
	}

	/** Time between reserve spawns (seconds). */
	static double spawnDelay(int round)
	{
		return Math.max(0.08, 2.0 * Math.pow(0.95, Math.max(0, round - 1)));
	}

	/** User settings may lower the concurrent cap for performance, never raise it above BO1. */
	static int aliveCap(int configured)
	{
		return Math.max(1, Math.min(MAX_ALIVE, configured));
	}
}
