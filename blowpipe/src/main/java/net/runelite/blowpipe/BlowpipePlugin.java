/*
 * Copyright (c) 2026, reich
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.blowpipe;

import com.google.inject.Provides;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import net.runelite.api.Hitsplat;
import net.runelite.api.HitsplatID;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.Skill;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.StatChanged;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import static net.runelite.client.ui.overlay.OverlayManager.OPTION_CONFIGURE;

@PluginDescriptor(
	name = "Blowpipe Tracker",
	description = "Tracks blowpipe damage, DPS and XP with animated hit numbers and a live session graph",
	tags = {"blowpipe", "ranged", "damage", "dps", "xp", "session", "toxic", "rosewood"}
)
public class BlowpipePlugin extends Plugin
{
	private static final int WEAPON_SLOT = 3;
	private static final long COMBO_TIMEOUT_MS = 3000;
	private static final long ATTACK_MEMORY_MS = 5000;

	private static final Set<Integer> BLOWPIPE_IDS = Set.of(
		ItemID.TOXIC_BLOWPIPE,
		ItemID.TOXIC_BLOWPIPE_LOADED,
		ItemID.TOXIC_BLOWPIPE_ORNAMENT,
		ItemID.TOXIC_BLOWPIPE_LOADED_ORNAMENT,
		ItemID.DRYGORE_BLOWPIPE,
		ItemID.DRYGORE_BLOWPIPE_LOADED,
		ItemID.CAMPHOR_BLOWPIPE,
		ItemID.CAMPHOR_BLOWPIPE_EMPTY,
		ItemID.IRONWOOD_BLOWPIPE,
		ItemID.IRONWOOD_BLOWPIPE_EMPTY,
		ItemID.ROSEWOOD_BLOWPIPE,
		ItemID.ROSEWOOD_BLOWPIPE_EMPTY);

	private static final Set<Integer> BLOWPIPE_ANIMATIONS = Set.of(
		AnimationID.SNAKEBOSS_BLOWPIPE_ATTACK,
		AnimationID.SNAKEBOSS_BLOWPIPE_ATTACK_ORNAMENT,
		AnimationID.TOXIC_BLOWPIPE_SPECIAL_UPDATED,
		AnimationID.DRYGORE_BLOWPIPE_ATTACK,
		AnimationID.CAMPHOR_BLOWPIPE_ATTACK,
		AnimationID.IRONWOOD_BLOWPIPE_ATTACK,
		AnimationID.ROSEWOOD_BLOWPIPE_ATTACK,
		AnimationID.ROSEWOOD_BLOWPIPE_SPECIAL_ATTACK);

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private BlowpipeConfig config;

	@Inject
	private BlowpipeOverlay overlay;

	@Inject
	private OverlayManager overlayManager;

	private long sessionStart;
	private long lastHitAt;
	private long activeMillis;
	private int hits;
	private int zeroHits;
	private int damage;
	private int maxHit;
	private int combo;
	private int bestCombo;
	private int lastHitDamage;
	private boolean lastHitMax;
	private int rangedXp;
	private int hpXp;
	private int lastRangedXpGain;
	private long lastRangedXpGainAt;
	private int lastRangedXp = -1;
	private int lastHpXp = -1;
	private int equippedBlowpipeId = -1;
	private long lastBlowpipeAttackAt;
	private final Deque<HitRecord> recentHits = new ArrayDeque<>();

	@Provides
	BlowpipeConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(BlowpipeConfig.class);
	}

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
		overlay.getMenuEntries().clear();
		overlay.addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Reset", "Blowpipe", e -> resetSession());
		overlay.addMenuEntry(MenuAction.RUNELITE_OVERLAY_CONFIG, OPTION_CONFIGURE, "Blowpipe");
		sessionStart = System.currentTimeMillis();
		// startUp runs on the AWT event thread; client state access must be scheduled
		// onto the client thread.
		clientThread.invokeLater(() ->
		{
			lastRangedXp = client.getSkillExperience(Skill.RANGED);
			lastHpXp = client.getSkillExperience(Skill.HITPOINTS);
			updateEquipped();
		});
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		overlay.clearHits();
		overlay.getMenuEntries().clear();
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		updateEquipped();
		if (client.getLocalPlayer() != null && BLOWPIPE_ANIMATIONS.contains(client.getLocalPlayer().getAnimation()))
		{
			lastBlowpipeAttackAt = System.currentTimeMillis();
		}
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event)
	{
		if (event.getActor() == client.getLocalPlayer() && event.getActor() != null
			&& BLOWPIPE_ANIMATIONS.contains(event.getActor().getAnimation()))
		{
			lastBlowpipeAttackAt = System.currentTimeMillis();
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.WORN)
		{
			updateEquipped();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == net.runelite.api.GameState.LOGGED_IN)
		{
			lastRangedXp = client.getSkillExperience(Skill.RANGED);
			lastHpXp = client.getSkillExperience(Skill.HITPOINTS);
			updateEquipped();
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		if (event.getSkill() == Skill.RANGED)
		{
			if (lastRangedXp < 0)
			{
				lastRangedXp = event.getXp();
				return;
			}
			int delta = event.getXp() - lastRangedXp;
			lastRangedXp = event.getXp();
			if (delta > 0 && isBlowpipeActive())
			{
				rangedXp += delta;
				lastRangedXpGain = delta;
				lastRangedXpGainAt = System.currentTimeMillis();
			}
		}
		else if (event.getSkill() == Skill.HITPOINTS)
		{
			if (lastHpXp < 0)
			{
				lastHpXp = event.getXp();
				return;
			}
			int delta = event.getXp() - lastHpXp;
			lastHpXp = event.getXp();
			if (delta > 0 && isBlowpipeActive())
			{
				hpXp += delta;
			}
		}
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		Actor actor = event.getActor();
		Hitsplat hitsplat = event.getHitsplat();
		if (!(actor instanceof NPC) || !hitsplat.isMine() || !isBlowpipeActive())
		{
			return;
		}

		int amount = hitsplat.getAmount();
		boolean max = isMaxHitsplat(hitsplat.getHitsplatType());
		long now = System.currentTimeMillis();
		if (sessionStart == 0)
		{
			sessionStart = now;
		}
		if (lastHitAt > 0)
		{
			activeMillis += Math.min(now - lastHitAt, 5000);
		}
		combo = lastHitAt > 0 && now - lastHitAt <= COMBO_TIMEOUT_MS ? combo + 1 : 1;
		bestCombo = Math.max(bestCombo, combo);
		lastHitAt = now;
		++hits;
		if (amount == 0)
		{
			++zeroHits;
		}
		damage += amount;
		maxHit = Math.max(maxHit, amount);
		lastHitDamage = amount;
		lastHitMax = max;
		recentHits.addLast(new HitRecord(amount, max, now));
		while (recentHits.size() > 24)
		{
			recentHits.removeFirst();
		}
		overlay.addHit(actor, amount, max, combo);
	}

	private void updateEquipped()
	{
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		if (worn == null)
		{
			equippedBlowpipeId = -1;
			return;
		}
		Item weapon = worn.getItem(WEAPON_SLOT);
		equippedBlowpipeId = weapon != null && BLOWPIPE_IDS.contains(weapon.getId()) ? weapon.getId() : -1;
	}

	private boolean isBlowpipeActive()
	{
		return equippedBlowpipeId != -1
			|| System.currentTimeMillis() - lastBlowpipeAttackAt <= ATTACK_MEMORY_MS;
	}

	public void resetSession()
	{
		sessionStart = System.currentTimeMillis();
		lastHitAt = 0;
		activeMillis = 0;
		hits = 0;
		zeroHits = 0;
		damage = 0;
		maxHit = 0;
		combo = 0;
		bestCombo = 0;
		lastHitDamage = 0;
		lastHitMax = false;
		rangedXp = 0;
		hpXp = 0;
		lastRangedXpGain = 0;
		lastRangedXpGainAt = 0;
		clientThread.invokeLater(() ->
		{
			lastRangedXp = client.getSkillExperience(Skill.RANGED);
			lastHpXp = client.getSkillExperience(Skill.HITPOINTS);
			updateEquipped();
		});
		recentHits.clear();
		overlay.clearHits();
	}

	private static boolean isMaxHitsplat(int type)
	{
		switch (type)
		{
			case HitsplatID.DAMAGE_MAX_ME:
			case HitsplatID.DAMAGE_MAX_ME_CYAN:
			case HitsplatID.DAMAGE_MAX_ME_ORANGE:
			case HitsplatID.DAMAGE_MAX_ME_YELLOW:
			case HitsplatID.DAMAGE_MAX_ME_WHITE:
			case HitsplatID.DAMAGE_MAX_ME_POISE:
				return true;
			default:
				return false;
		}
	}

	public int getHits()
	{
		return hits;
	}

	public int getZeroHits()
	{
		return zeroHits;
	}

	public int getDamage()
	{
		return damage;
	}

	public int getMaxHit()
	{
		return maxHit;
	}

	public int getCombo()
	{
		return combo > 0 && System.currentTimeMillis() - lastHitAt <= COMBO_TIMEOUT_MS ? combo : 0;
	}

	public int getBestCombo()
	{
		return bestCombo;
	}

	public int getLastHitDamage()
	{
		return lastHitDamage;
	}

	public boolean isLastHitMax()
	{
		return lastHitMax;
	}

	public long getLastHitAt()
	{
		return lastHitAt;
	}

	public int getRangedXp()
	{
		return rangedXp;
	}

	/** Current total Ranged XP from the client, for the level progress bar. */
	public int getCurrentRangedXp()
	{
		return client.getSkillExperience(Skill.RANGED);
	}

	/** Progress from the current level's start XP to the next level, 0..1. */
	public double getRangedLevelProgress()
	{
		int level = getRangedLevel();
		if (level >= 99)
		{
			return 1.0;
		}
		int start = Experience.getXpForLevel(level);
		int next = Experience.getXpForLevel(level + 1);
		if (next <= start)
		{
			return 1.0;
		}
		return Math.max(0.0, Math.min(1.0, (getCurrentRangedXp() - start) / (double) (next - start)));
	}

	/** Most recent Ranged XP drop, i.e. the XP credited for the last hit(s). */
	public int getLastRangedXpGain()
	{
		return lastRangedXpGain;
	}

	public long getLastRangedXpGainAt()
	{
		return lastRangedXpGainAt;
	}

	/** Average Ranged XP per registered hit this session. */
	public double getRangedXpPerHit()
	{
		return hits == 0 ? 0 : rangedXp / (double) hits;
	}

	public int getHpXp()
	{
		return hpXp;
	}

	public long getActiveMillis()
	{
		return activeMillis;
	}

	public long getSessionMillis()
	{
		return sessionStart == 0 ? 0 : System.currentTimeMillis() - sessionStart;
	}

	public double getDps()
	{
		double seconds = Math.max(0.6, activeMillis / 1000.0);
		return damage / seconds;
	}

	public double getRangedXpPerHour()
	{
		return rangedXp * 3_600_000.0 / Math.max(1000, activeMillis);
	}

	public double getAccuracy()
	{
		return hits == 0 ? 0 : 100.0 * (hits - zeroHits) / hits;
	}

	public double getAverageHit()
	{
		return hits == 0 ? 0 : (double) damage / hits;
	}

	public double getDamagePerHour()
	{
		return damage * 3_600_000.0 / Math.max(1000, activeMillis);
	}

	public double getHitsPerHour()
	{
		return hits * 3_600_000.0 / Math.max(1000, activeMillis);
	}

	public double getTotalXpPerHour()
	{
		return (rangedXp + hpXp) * 3_600_000.0 / Math.max(1000, activeMillis);
	}

	public int getXpToNextLevel()
	{
		int level = getRangedLevel();
		if (level >= 99)
		{
			return 0;
		}
		return Math.max(0, Experience.getXpForLevel(level + 1) - client.getSkillExperience(Skill.RANGED));
	}

	public double getHoursToNextLevel()
	{
		double xpPerHour = getRangedXpPerHour();
		return xpPerHour <= 0 ? -1 : getXpToNextLevel() / xpPerHour;
	}

	public long getSessionSeconds()
	{
		return sessionStart == 0 ? 0 : (System.currentTimeMillis() - sessionStart) / 1000;
	}

	public int getRangedLevel()
	{
		return client.getRealSkillLevel(Skill.RANGED);
	}

	public boolean isToxicUnlocked()
	{
		return getRangedLevel() >= 75;
	}

	public int getEquippedBlowpipeId()
	{
		return equippedBlowpipeId;
	}

	public String getEquippedName()
	{
		switch (equippedBlowpipeId)
		{
			case ItemID.TOXIC_BLOWPIPE:
			case ItemID.TOXIC_BLOWPIPE_LOADED:
			case ItemID.TOXIC_BLOWPIPE_ORNAMENT:
			case ItemID.TOXIC_BLOWPIPE_LOADED_ORNAMENT:
				return "Toxic";
			case ItemID.DRYGORE_BLOWPIPE:
			case ItemID.DRYGORE_BLOWPIPE_LOADED:
				return "Drygore";
			case ItemID.CAMPHOR_BLOWPIPE:
			case ItemID.CAMPHOR_BLOWPIPE_EMPTY:
				return "Camphor";
			case ItemID.IRONWOOD_BLOWPIPE:
			case ItemID.IRONWOOD_BLOWPIPE_EMPTY:
				return "Ironwood";
			case ItemID.ROSEWOOD_BLOWPIPE:
			case ItemID.ROSEWOOD_BLOWPIPE_EMPTY:
				return "Rosewood";
			default:
				return "No blowpipe";
		}
	}

	public List<HitRecord> getRecentHits()
	{
		return new ArrayList<>(recentHits);
	}

	public static final class HitRecord
	{
		private final int damage;
		private final boolean max;
		private final long time;

		HitRecord(int damage, boolean max, long time)
		{
			this.damage = damage;
			this.max = max;
			this.time = time;
		}

		public int getDamage()
		{
			return damage;
		}

		public boolean isMax()
		{
			return max;
		}

		public long getTime()
		{
			return time;
		}
	}
}
