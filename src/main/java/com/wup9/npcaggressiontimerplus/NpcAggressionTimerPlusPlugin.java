/*
 * Copyright (c) 2018, Woox <https://github.com/wooxsolo>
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
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.wup9.npcaggressiontimerplus;

import com.google.common.base.Splitter;
import com.google.common.base.Strings;
import com.google.inject.Provides;
import java.awt.Color;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.awt.geom.GeneralPath;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import javax.inject.Inject;
import lombok.Getter;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldArea;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.geometry.Geometry;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.slayer.SlayerPlugin;
import net.runelite.client.plugins.slayer.SlayerPluginService;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.WildcardMatcher;

@PluginDescriptor(
	name = "NPC Aggression Timer Plus",
	conflicts = {"NPC Aggression Timer"},
	description = "Extends Woox's NPC Aggression Timer with saved boundaries and optional minimap lines.",
	tags = {"highlight", "lines", "unaggro", "aggro", "aggressive", "npcs", "area", "slayer"}
)
@PluginDependency(SlayerPlugin.class)
public class NpcAggressionTimerPlusPlugin extends Plugin
{
	/*
	How it works: The game remembers 2 tiles. When the player goes >10 steps
	away from both tiles, the oldest one is moved to under the player and the
	NPC aggression timer resets.
	So to first figure out where the 2 tiles are, we wait until the player teleports
	a long enough distance. At that point it's very likely that the player
	moved out of the radius of both tiles, which resets one of them. The other
	should reset shortly after as the player starts moving around.
	*/

	private static final int SAFE_AREA_RADIUS = 10;
	private static final int UNKNOWN_AREA_RADIUS = SAFE_AREA_RADIUS * 2;
	private static final Duration AGGRESSIVE_TIME_DURATION = Duration.ofSeconds(600);
	private static final Splitter NAME_SPLITTER = Splitter.on(',').omitEmptyStrings().trimResults();
	private static final WorldArea WILDERNESS_ABOVE_GROUND = new WorldArea(2944, 3523, 448, 448, 0);
	private static final WorldArea WILDERNESS_UNDERGROUND = new WorldArea(2944, 9918, 320, 442, 0);

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private NpcAggroAreaConfig config;

	@Inject
	private NpcAggroAreaOverlay overlay;

	@Inject
	private NpcAggroMinimapOverlay minimapOverlay;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private Notifier notifier;

	@Inject
	private SlayerPluginService slayerPluginService;

	@Getter
	private final WorldPoint[] safeCenters = new WorldPoint[2];

	@Getter
	private final GeneralPath[] linesToDisplay = new GeneralPath[Constants.MAX_Z];

	@Getter
	private GeneralPath minimapBoundary;

	@Getter
	private GeneralPath areaFill;

	@Getter
	private boolean active;

	@Getter
	private Instant endTime;

	private WorldPoint lastPlayerLocation;
	private WorldPoint previousUnknownCenter;
	private boolean restorePending;
	private boolean scanPending;
	private String lastProfile;
	private int lastWorld;
	private boolean lastInstanced;
	private boolean notifyOnce;
	private boolean preExpireNotified;
	private int slayerRescanTicks;

	private List<String> npcNamePatterns;
	private final Set<NPC> matchingNpcs = new HashSet<>();

	@Provides
	NpcAggroAreaConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(NpcAggroAreaConfig.class);
	}

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(overlay);
		overlayManager.add(minimapOverlay);
		npcNamePatterns = NAME_SPLITTER.splitToList(config.npcNamePatterns());
		infoBoxManager.addInfoBox(new UncalibratedInfobox(itemManager.getImage(ItemID.ARCEUUS_CORPSE_DEMON_INITIAL), this));
		clientThread.invokeLater(this::scanNpcs);
	}

	@Override
	protected void shutDown() throws Exception
	{
		saveSnapshot();
		removeTimer();
		overlayManager.remove(overlay);
		overlayManager.remove(minimapOverlay);
		infoBoxManager.removeIf(UncalibratedInfobox.class::isInstance);
		Arrays.fill(safeCenters, null);
		lastPlayerLocation = null;
		endTime = null;
		restorePending = false;
		scanPending = false;
		lastProfile = null;
		previousUnknownCenter = null;
		npcNamePatterns = null;
		matchingNpcs.clear();
		slayerRescanTicks = 0;
		active = false;

		Arrays.fill(linesToDisplay, null);
		minimapBoundary = null;
		areaFill = null;
	}

	private Area generateSafeArea()
	{
		final Area area = new Area();

		for (WorldPoint wp : safeCenters)
		{
			if (wp == null)
			{
				continue;
			}

			Polygon poly = new Polygon();
			poly.addPoint(wp.getX() - SAFE_AREA_RADIUS, wp.getY() - SAFE_AREA_RADIUS);
			poly.addPoint(wp.getX() - SAFE_AREA_RADIUS, wp.getY() + SAFE_AREA_RADIUS + 1);
			poly.addPoint(wp.getX() + SAFE_AREA_RADIUS + 1, wp.getY() + SAFE_AREA_RADIUS + 1);
			poly.addPoint(wp.getX() + SAFE_AREA_RADIUS + 1, wp.getY() - SAFE_AREA_RADIUS);
			area.add(new Area(poly));
		}

		return area;
	}

	private void transformWorldToLocal(float[] coords)
	{
		final LocalPoint lp = LocalPoint.fromWorld(client, (int) coords[0], (int) coords[1]);
		coords[0] = lp.getX() - Perspective.LOCAL_TILE_SIZE / 2f;
		coords[1] = lp.getY() - Perspective.LOCAL_TILE_SIZE / 2f;
	}

	void calculateLinesToDisplay()
	{
		boolean showWorld = active && config.showAreaLines();
		boolean showMinimap = active && config.showMinimapLines();
		boolean showFill = active && config.showAreaFill();
		minimapBoundary = null;
		areaFill = null;
		if (!showWorld)
		{
			Arrays.fill(linesToDisplay, null);
		}
		if (!showWorld && !showMinimap && !showFill)
		{
			return;
		}

		Rectangle sceneRect = new Rectangle(
			client.getBaseX() + 1, client.getBaseY() + 1,
			Constants.SCENE_SIZE - 2, Constants.SCENE_SIZE - 2);
		GeneralPath outline = new GeneralPath(generateSafeArea());
		outline = Geometry.clipPath(outline, sceneRect);

		if (showFill)
		{
			areaFill = Geometry.transformPath(new GeneralPath(outline), this::transformWorldToLocal);
		}
		if (showWorld || showMinimap)
		{
			GeneralPath split = Geometry.splitIntoSegments(outline, 1);
			GeneralPath localOutline = Geometry.transformPath(split, this::transformWorldToLocal);
			if (showWorld)
			{
				Arrays.fill(linesToDisplay, localOutline);
			}
			if (showMinimap)
			{
				minimapBoundary = localOutline;
			}
		}
	}

	private void removeTimer()
	{
		infoBoxManager.removeIf(t -> t instanceof AggressionTimer);
		endTime = null;
		notifyOnce = false;
		preExpireNotified = false;
	}

	void createTimer(Duration duration)
	{
		removeTimer();
		if (duration.toMillis() <= 0)
		{
			return;
		}

		endTime = Instant.now().plus(duration);
		notifyOnce = true;
		preExpireNotified = false;

		BufferedImage image = itemManager.getImage(ItemID.ARCEUUS_CORPSE_DEMON_INITIAL);
		infoBoxManager.addInfoBox(new AggressionTimer(duration, image, this));
	}

	private void resetTimer()
	{
		createTimer(AGGRESSIVE_TIME_DURATION);
	}

	private static boolean isInWilderness(WorldPoint location)
	{
		return location.isInArea2D(WILDERNESS_ABOVE_GROUND, WILDERNESS_UNDERGROUND);
	}

	private boolean isNpcMatch(NPC npc)
	{
		NPCComposition composition = npc.getTransformedComposition();
		if (composition == null)
		{
			return false;
		}

		if (Strings.isNullOrEmpty(composition.getName()))
		{
			return false;
		}

		// Most NPCs stop aggroing when the player has more than double
		// its combat level.
		int playerLvl = client.getLocalPlayer().getCombatLevel();
		int npcLvl = composition.getCombatLevel();
		String npcName = composition.getName().toLowerCase();
		if (npcLvl > 0 && playerLvl > npcLvl * 2 && !isInWilderness(npc.getWorldLocation()))
		{
			return false;
		}

		if (config.showOnSlayerTask())
		{
			List<NPC> targets = slayerPluginService.getTargets();
			if (targets.contains(npc))
			{
				return true;
			}
		}

		for (String pattern : npcNamePatterns)
		{
			if (WildcardMatcher.matches(pattern, npcName))
			{
				return true;
			}
		}

		return false;
	}

	void scanNpcs()
	{
		slayerRescanTicks = 0;
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null || client.getLocalPlayer() == null)
		{
			return;
		}

		matchingNpcs.clear();
		if (!config.alwaysActive())
		{
			for (NPC npc : wv.npcs())
			{
				if (npc != null && isNpcMatch(npc))
				{
					matchingNpcs.add(npc);
				}
			}
		}
		refreshActive();
		calculateLinesToDisplay();
	}

	private void refreshActive()
	{
		active = config.alwaysActive() || !matchingNpcs.isEmpty();
	}

	@Subscribe(priority = -1) // run after slayer plugin so targets has time to populate
	public void onNpcSpawned(NpcSpawned event)
	{
		if (config.alwaysActive())
		{
			return;
		}

		NPC npc = event.getNpc();
		if (isNpcMatch(npc) && matchingNpcs.add(npc))
		{
			refreshActive();
			calculateLinesToDisplay();
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		if (matchingNpcs.remove(event.getNpc()))
		{
			refreshActive();
			calculateLinesToDisplay();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (client.getGameState() != GameState.LOGGED_IN || client.getLocalPlayer() == null || client.getTopLevelWorldView() == null)
		{
			return;
		}

		WorldPoint newLocation = client.getLocalPlayer().getWorldLocation();
		String profile = configManager.getRSProfileKey();
		int world = client.getWorld();
		if (newLocation == null || world <= 0 || (restorePending && profile == null))
		{
			return;
		}
		boolean instanced = client.getTopLevelWorldView().isInstance();
		if (lastPlayerLocation != null && (lastWorld != world || lastInstanced != instanced
			|| lastPlayerLocation.getPlane() != newLocation.getPlane() || !Objects.equals(lastProfile, profile)))
		{
			if (Objects.equals(lastProfile, profile))
			{
				discardSnapshot();
			}
			clearTracking();
		}

		lastProfile = profile;
		lastWorld = world;
		lastInstanced = instanced;
		if (scanPending)
		{
			scanPending = false;
			scanNpcs();
		}
		if (restorePending)
		{
			restorePending = false;
			restoreSnapshot(newLocation);
		}
		if (config.showOnSlayerTask() && ++slayerRescanTicks >= 50)
		{
			scanNpcs();
		}

		if (notifyOnce && endTime != null && !Instant.now().isBefore(endTime))
		{
			notifier.notify(config.notifyExpire(), "NPC aggression has expired!");
			notifyOnce = false;
		}
		if (notifyOnce && endTime != null && !preExpireNotified && config.preExpireSeconds() > 0
			&& !Instant.now().isBefore(endTime.minusSeconds(config.preExpireSeconds())))
		{
			notifier.notify(config.notifyExpire(), "NPC aggression expires soon!");
			preExpireNotified = true;
		}

		if (lastPlayerLocation != null)
		{
			if (safeCenters[1] == null && newLocation.distanceTo2D(lastPlayerLocation) > SAFE_AREA_RADIUS * 4)
			{
				safeCenters[0] = null;
				safeCenters[1] = newLocation;
				resetTimer();
				if (config.calibrationMessage())
				{
					client.addChatMessage(ChatMessageType.GAMEMESSAGE, "",
						"NPC Aggression Timer Plus: calibrated.", null);
				}
				calculateLinesToDisplay();

				// We don't know where the previous area was, so if the player e.g.
				// entered a dungeon and then goes back out, he/she may enter the previous
				// area which is unknown and would make the plugin inaccurate
				previousUnknownCenter = lastPlayerLocation;
			}
		}

		if (safeCenters[0] == null && previousUnknownCenter != null &&
			previousUnknownCenter.distanceTo2D(newLocation) <= UNKNOWN_AREA_RADIUS)
		{
			// Player went back to their previous unknown area before the 2nd
			// center point was found, which means we don't know where it is again.
			safeCenters[1] = null;
			removeTimer();
			calculateLinesToDisplay();
		}

		if (safeCenters[1] != null)
		{
			if (Arrays.stream(safeCenters).noneMatch(
				x -> x != null && x.distanceTo2D(newLocation) <= SAFE_AREA_RADIUS))
			{
				safeCenters[0] = safeCenters[1];
				safeCenters[1] = newLocation;
				resetTimer();
				calculateLinesToDisplay();
				previousUnknownCenter = null;
			}
		}

		lastPlayerLocation = newLocation;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		String key = event.getKey();
		switch (key)
		{
			case "npcUnaggroAlwaysActive":
			case "showOnSlayerTask":
				clientThread.invokeLater(this::scanNpcs);
				break;
			case "npcUnaggroShowAreaLines":
			case "npcUnaggroShowMinimapLines":
			case "npcUnaggroShowAreaFill":
				calculateLinesToDisplay();
				break;
			case "npcUnaggroNames":
				npcNamePatterns = NAME_SPLITTER.splitToList(config.npcNamePatterns());
				clientThread.invokeLater(this::scanNpcs);
				break;
		}
	}

	Color boundaryColor()
	{
		Color color = config.unaggroAreaColor();
		return color == null || (endTime != null && Instant.now().isBefore(endTime))
			? config.aggroAreaColor() : color;
	}

	Color minimapBoundaryColor()
	{
		Color color = config.minimapUnaggroColor();
		return color == null || (endTime != null && Instant.now().isBefore(endTime))
			? config.minimapAggroColor() : color;
	}

	boolean shouldDisplayCalibrationPrompt()
	{
		return config.showCalibrationPrompt() && safeCenters[1] == null;
	}

	Color timerTextColor(Duration timeLeft)
	{
		if (config.warningSeconds() > 0 && timeLeft.getSeconds() <= config.warningSeconds())
		{
			return config.warningColor();
		}
		return Color.WHITE;
	}

	boolean shouldDisplayTimer()
	{
		return active && config.showTimer();
	}

	private void saveSnapshot()
	{
		if (lastProfile == null)
		{
			return;
		}
		if (lastInstanced || safeCenters[0] == null || safeCenters[1] == null
			|| lastPlayerLocation == null)
		{
			return;
		}

		WorldPoint a = safeCenters[0];
		WorldPoint b = safeCenters[1];
		WorldPoint at = lastPlayerLocation;
		long remainingMillis = endTime == null
			? -1
			: Math.min(AGGRESSIVE_TIME_DURATION.toMillis(),
				Math.max(0, Duration.between(Instant.now(), endTime).toMillis()));
		AggroSnapshot state = new AggroSnapshot(lastWorld,
			new int[]{a.getX(), a.getY(), a.getPlane(), b.getX(), b.getY(), b.getPlane(),
				at.getX(), at.getY(), at.getPlane()}, remainingMillis);
		configManager.setConfiguration(NpcAggroAreaConfig.CONFIG_GROUP, lastProfile, AggroSnapshot.KEY, state.encode());
	}

	private void discardSnapshot()
	{
		if (lastProfile != null)
		{
			configManager.unsetConfiguration(NpcAggroAreaConfig.CONFIG_GROUP, lastProfile, AggroSnapshot.KEY);
		}
	}

	private void restoreSnapshot(WorldPoint location)
	{
		if (lastProfile == null)
		{
			return;
		}

		String saved = configManager.getConfiguration(NpcAggroAreaConfig.CONFIG_GROUP, lastProfile, AggroSnapshot.KEY);
		AggroSnapshot restored = AggroSnapshot.restore(saved, lastWorld, location.getX(), location.getY(),
			location.getPlane(), lastInstanced);
		clearTracking();

		if (restored != null)
		{
			int[] t = restored.tiles;
			safeCenters[0] = new WorldPoint(t[0], t[1], t[2]);
			safeCenters[1] = new WorldPoint(t[3], t[4], t[5]);
			lastPlayerLocation = location;
			if (config.restoreTimer() && restored.remainingMillis > 0)
			{
				createTimer(Duration.ofMillis(restored.remainingMillis));
			}

			calculateLinesToDisplay();
		}
		else if (saved != null)
		{
			discardSnapshot();
		}
	}

	private void clearTracking()
	{
		removeTimer();
		Arrays.fill(safeCenters, null);
		Arrays.fill(linesToDisplay, null);
		minimapBoundary = null;
		areaFill = null;
		lastPlayerLocation = null;
		previousUnknownCenter = null;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGGED_IN:
				scanPending = true;
				break;

			case LOGGING_IN:
				restorePending = true;
				break;

			case HOPPING:
			case CONNECTION_LOST:
				if (event.getGameState() == GameState.HOPPING)
				{
					discardSnapshot();
				}
				else
				{
					// No reliable reason code here: retain the last complete pair.
					// A reconnect still has to match the saved character/world/tile.
					saveSnapshot();
				}
				clearTracking();
				lastProfile = null;
				restorePending = event.getGameState() == GameState.CONNECTION_LOST;
				scanPending = false;
				break;

			case LOGIN_SCREEN:
				saveSnapshot();
				clearTracking();
				lastProfile = null;
				restorePending = true;
				break;
		}
	}
}
