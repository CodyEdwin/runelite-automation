package net.runelite.fpsmode;

/**
 * Alignment points for a first-person weapon in view space
 * (x right, y down, z forward; roughly centimetres).
 */
	final class GunView
	{
		final double sightY, sightZ, gripY, gripZ, foreY, foreZ, hipZ, adsZ;

		GunView(double sightY, double sightZ, double gripY, double gripZ, double foreY, double foreZ,
			double hipZ, double adsZ)
		{
			this.sightY = sightY;
			this.sightZ = sightZ;
			this.gripY = gripY;
			this.gripZ = gripZ;
			this.foreY = foreY;
			this.foreZ = foreZ;
			this.hipZ = hipZ;
			this.adsZ = adsZ;
		}
	}
