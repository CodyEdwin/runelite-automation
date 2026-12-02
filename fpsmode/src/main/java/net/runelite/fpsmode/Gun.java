package net.runelite.fpsmode;

import java.awt.Color;

/** Immutable weapon definition: stats, effects, model and first-person alignment. */
	final class Gun
	{
		final String name;
		final int damage, pellets, mag, cost;
		final double delay, spread, reload, kick, splash;
		final boolean auto;
		final Color tracer;
		final GunMesh mesh;
		final GunView view;

		Gun(String name, int damage, int pellets, double delay, double spread, boolean auto,
			int mag, double reload, double kick, int cost, double splash, Color tracer, GunMesh mesh, GunView view)
		{
			this.name = name;
			this.damage = damage;
			this.pellets = pellets;
			this.delay = delay;
			this.spread = spread;
			this.auto = auto;
			this.mag = mag;
			this.reload = reload;
			this.kick = kick;
			this.cost = cost;
			this.splash = splash;
			this.tracer = tracer;
			this.mesh = mesh;
			this.view = view;
		}
	}
