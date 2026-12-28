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

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.Notifier;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBox;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.AsyncBufferedImage;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class NpcAggroRelogTest
{
	private static final WorldPoint LOGIN = new WorldPoint(3226, 3225, 0);
	private static final int[] SAVED = {3200, 3200, 0, 3220, 3220, 0, 3226, 3225, 0};

	private static class ClientFixture
	{
		final NpcAggressionTimerPlusPlugin plugin = new NpcAggressionTimerPlusPlugin();
		final Client client = mock(Client.class);
		final Player player = mock(Player.class);
		final ConfigManager manager = mock(ConfigManager.class);
		final NpcAggroAreaConfig config = mock(NpcAggroAreaConfig.class);
		final Notifier notifier = mock(Notifier.class);
		final ItemManager itemManager = mock(ItemManager.class);
		final List<InfoBox> visibleBoxes = new ArrayList<>();

		ClientFixture(Map<String, String> store, String profile) throws Exception
		{
			when(manager.getRSProfileKey()).thenReturn(profile);
			when(manager.getConfiguration(anyString(), anyString(), eq(AggroSnapshot.KEY)))
				.thenAnswer(call -> store.get(call.getArgument(1, String.class)));
			doAnswer(call -> {
				store.put(call.getArgument(1, String.class), call.getArgument(3, String.class));
				return null;
			}).when(manager).setConfiguration(anyString(), anyString(), eq(AggroSnapshot.KEY), anyString());
			doAnswer(call -> {
				store.remove(call.getArgument(1, String.class));
				return null;
			}).when(manager).unsetConfiguration(anyString(), anyString(), eq(AggroSnapshot.KEY));

			WorldView view = mock(WorldView.class);
			when(view.getBaseX()).thenReturn(3150);
			when(view.getBaseY()).thenReturn(3150);
			when(view.getSizeX()).thenReturn(104);
			when(view.getSizeY()).thenReturn(104);
			when(client.getTopLevelWorldView()).thenReturn(view);
			when(client.getBaseX()).thenReturn(3150);
			when(client.getBaseY()).thenReturn(3150);
			when(client.getWorld()).thenReturn(301);
			when(client.getLocalPlayer()).thenReturn(player);
			when(player.getWorldLocation()).thenReturn(LOGIN);

			when(config.alwaysActive()).thenReturn(true);
			when(config.showAreaLines()).thenReturn(true);
			when(config.showTimer()).thenReturn(true);
			when(config.restoreTimer()).thenReturn(false);
			when(itemManager.getImage(anyInt())).thenReturn(mock(AsyncBufferedImage.class));
			InfoBoxManager boxes = mock(InfoBoxManager.class);
			doAnswer(call -> { visibleBoxes.add(call.getArgument(0)); return null; }).when(boxes).addInfoBox(any());
			doAnswer(call -> {
				Predicate<InfoBox> predicate = call.getArgument(0);
				visibleBoxes.removeIf(predicate);
				return null;
			}).when(boxes).removeIf(any());
			set(plugin, "client", client);
			set(plugin, "configManager", manager);
			set(plugin, "config", config);
			set(plugin, "itemManager", itemManager);
			set(plugin, "infoBoxManager", boxes);
			set(plugin, "notifier", notifier);
			set(plugin, "overlayManager", mock(OverlayManager.class));
		}

		void state(GameState newState)
		{
			when(client.getGameState()).thenReturn(newState);
			GameStateChanged event = new GameStateChanged();
			event.setGameState(newState);
			plugin.onGameStateChanged(event);
		}

		void login()
		{
			state(GameState.LOGGING_IN);
			state(GameState.LOGGED_IN);
			tick();
		}

		void tick()
		{
			plugin.onGameTick(new GameTick());
		}

		void assertEmpty()
		{
			assertNull(plugin.getSafeCenters()[0]);
			assertNull(plugin.getSafeCenters()[1]);
			assertNull(plugin.getLinesToDisplay()[0]);
			assertTrue(visibleBoxes.isEmpty());
			assertNull(plugin.getEndTime());
		}
	}

	private static void set(Object target, String name, Object value) throws Exception
	{
		Field field = target.getClass().getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static String snapshot(long secondsAgo, long remainingMillis)
	{
		return "1,301," + Instant.now().minusSeconds(secondsAgo).toEpochMilli() + "," + remainingMillis
			+ ",3200,3200,0,3220,3220,0,3226,3225,0";
	}

	private static void assertLinesOnly(ClientFixture f)
	{
		assertEquals(new WorldPoint(3200, 3200, 0), f.plugin.getSafeCenters()[0]);
		assertEquals(new WorldPoint(3220, 3220, 0), f.plugin.getSafeCenters()[1]);
		assertFalse(f.plugin.getLinesToDisplay()[0].getBounds2D().isEmpty());
		assertTrue(f.visibleBoxes.isEmpty());
		assertNull(f.plugin.getEndTime());
		verifyNoInteractions(f.notifier);
	}

	@Test
	public void expiredCountdownSavesThenRestoresAfterHoursOrDays() throws Exception
	{
		for (long gap : new long[]{3 * 3600, 7 * 86400})
		{
			Map<String, String> storage = new HashMap<>();
			ClientFixture before = new ClientFixture(storage, "spider-a");
			before.login();
			before.plugin.getSafeCenters()[0] = new WorldPoint(3200, 3200, 0);
			before.plugin.getSafeCenters()[1] = new WorldPoint(3220, 3220, 0);
			set(before.plugin, "endTime", Instant.now().minusSeconds(20));
			before.state(GameState.LOGIN_SCREEN);
			before.assertEmpty();
			assertEquals(new AggroSnapshot(301, SAVED, 0).encode(), storage.get("spider-a"));

			// The old format can carry an explicitly aged timestamp; writing it
			// lets us exercise hours/days through the actual login handler.
			storage.put("spider-a", snapshot(gap, 0));
			ClientFixture after = new ClientFixture(storage, "spider-a");
			after.login();
			assertLinesOnly(after);
			assertTrue(storage.containsKey("spider-a"));

			after.state(GameState.LOGIN_SCREEN); // endTime is null, not merely expired.
			assertEquals(new AggroSnapshot(301, SAVED, -1).encode(), storage.get("spider-a"));
			ClientFixture again = new ClientFixture(storage, "spider-a");
			again.login();
			assertLinesOnly(again);
		}
	}

	@Test
	public void expiredAggroAndIdleReturnPathWithOrWithoutConnectionLoss() throws Exception
	{
		// The public event has a destination state, not a logout reason.
		// Exercise both plausible sequences without claiming a live idle kick.
		for (boolean reconnectFirst : new boolean[]{false, true})
		{
			Map<String, String> storage = new HashMap<>();
			ClientFixture before = new ClientFixture(storage, "spider-a");
			before.login();
			WorldPoint previousCentre = new WorldPoint(3220, 3220, 0);
			WorldPoint resetTile = new WorldPoint(3231, 3225, 0);
			before.plugin.getSafeCenters()[0] = new WorldPoint(3200, 3200, 0);
			before.plugin.getSafeCenters()[1] = previousCentre;
			when(before.player.getWorldLocation()).thenReturn(resetTile);
			before.tick();
			assertEquals(1, before.visibleBoxes.size());
			assertNotNull(before.plugin.getEndTime());

			set(before.plugin, "endTime", Instant.now().minusSeconds(1));
			before.tick();
			if (reconnectFirst)
			{
				before.state(GameState.CONNECTION_LOST);
				before.assertEmpty();
			}
			before.state(GameState.LOGIN_SCREEN);
			before.assertEmpty();
			assertTrue(storage.containsKey("spider-a"));

			ClientFixture after = new ClientFixture(storage, "spider-a");
			when(after.player.getWorldLocation()).thenReturn(resetTile);
			after.login();
			assertEquals(previousCentre, after.plugin.getSafeCenters()[0]);
			assertEquals(resetTile, after.plugin.getSafeCenters()[1]);
			assertFalse(after.plugin.getLinesToDisplay()[0].getBounds2D().isEmpty());
			assertTrue(after.visibleBoxes.isEmpty());
			assertNull(after.plugin.getEndTime());
			verifyNoInteractions(after.notifier);
		}
	}

	@Test
	public void reconnectWithoutLoginScreenRestoresOnlyAtLastTrackedTile() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		storage.put("spider-a", snapshot(20, 0));
		ClientFixture f = new ClientFixture(storage, "spider-a");
		f.login();
		f.state(GameState.CONNECTION_LOST);
		f.assertEmpty();
		f.state(GameState.LOGGED_IN);
		f.tick();
		assertLinesOnly(f);
		f.state(GameState.CONNECTION_LOST);
		when(f.player.getWorldLocation()).thenReturn(new WorldPoint(3227, 3225, 0));
		f.state(GameState.LOGGED_IN);
		f.tick();
		f.assertEmpty();
		assertFalse(storage.containsKey("spider-a"));
	}

	@Test
	public void previouslyRunningCountdownIsNotStartedOnLogin() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		storage.put("spider-a", snapshot(30, 240_000));
		ClientFixture f = new ClientFixture(storage, "spider-a");
		f.login();
		assertLinesOnly(f);
	}

	@Test
	public void mismatchedTileInvalidatesBeforeAnyOverlayAppears() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		ClientFixture f = new ClientFixture(storage, "spider-a");
		storage.put("spider-a", snapshot(20, 240_000));
		when(f.player.getWorldLocation()).thenReturn(new WorldPoint(3227, 3225, 0));
		f.login();
		f.assertEmpty();
		assertFalse(storage.containsKey("spider-a"));
	}

	@Test
	public void waitsForPlayerAndProfileWithoutConsumingSave() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		storage.put("spider-a", snapshot(20, 0));
		ClientFixture f = new ClientFixture(storage, "spider-a");
		when(f.client.getLocalPlayer()).thenReturn(null);
		f.login();
		f.assertEmpty();
		when(f.client.getLocalPlayer()).thenReturn(f.player);
		when(f.manager.getRSProfileKey()).thenReturn(null);
		f.tick();
		f.assertEmpty();
		assertTrue(storage.containsKey("spider-a"));
		when(f.manager.getRSProfileKey()).thenReturn("spider-a");
		f.tick();
		assertLinesOnly(f);
	}

	@Test
	public void explicitHopInvalidatesButDisconnectAloneDoesNotDeleteLastSave() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		storage.put("spider-a", snapshot(20, 0));
		ClientFixture f = new ClientFixture(storage, "spider-a");
		f.login();
		f.state(GameState.CONNECTION_LOST);
		f.assertEmpty();
		assertTrue(storage.containsKey("spider-a"));
		f.state(GameState.LOGIN_SCREEN);
		f.login();
		assertLinesOnly(f);
		f.state(GameState.HOPPING);
		f.assertEmpty();
		assertFalse(storage.containsKey("spider-a"));
	}

	@Test
	public void twoClientsDifferentCharactersDoNotReadOtherProfile() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		storage.put("spider-a", snapshot(20, 240_000));
		ClientFixture b = new ClientFixture(storage, "spider-b");
		b.login();
		b.assertEmpty();
		assertTrue(storage.containsKey("spider-a"));
		ClientFixture a = new ClientFixture(storage, "spider-a");
		a.login();
		assertNotNull(a.plugin.getLinesToDisplay()[0]);
		b.tick();
		b.assertEmpty();
	}

	@Test
	public void charactersWithDifferentPairsKeepTheirOwnGeometryAcrossLogouts() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		int[] other = {3230, 3228, 0, 3222, 3221, 0, 3226, 3225, 0};
		storage.put("a", new AggroSnapshot(301, SAVED, -1).encode());
		storage.put("b", new AggroSnapshot(301, other, -1).encode());
		ClientFixture a = new ClientFixture(storage, "a");
		ClientFixture b = new ClientFixture(storage, "b");
		a.login();
		b.login();
		assertLinesOnly(a);
		assertEquals(new WorldPoint(3230, 3228, 0), b.plugin.getSafeCenters()[0]);
		assertEquals(new WorldPoint(3222, 3221, 0), b.plugin.getSafeCenters()[1]);
		b.state(GameState.LOGIN_SCREEN);
		a.state(GameState.LOGIN_SCREEN);
		assertEquals(new AggroSnapshot(301, SAVED, -1).encode(), storage.get("a"));
		assertEquals(new AggroSnapshot(301, other, -1).encode(), storage.get("b"));
	}

	@Test
	public void minimapUsesIdenticalBoundaryAndCanBeEnabledWithoutSceneLines() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		storage.put("spider-a", snapshot(3600, 0));
		ClientFixture f = new ClientFixture(storage, "spider-a");
		when(f.config.showMinimapLines()).thenReturn(true);
		f.login();
		assertLinesOnly(f);
		assertTrue(f.plugin.getMinimapBoundary() == f.plugin.getLinesToDisplay()[0]);

		when(f.config.showAreaLines()).thenReturn(false);
		net.runelite.client.events.ConfigChanged changed = new net.runelite.client.events.ConfigChanged();
		changed.setKey("npcUnaggroShowAreaLines");
		f.plugin.onConfigChanged(changed);
		assertNull(f.plugin.getLinesToDisplay()[0]);
		assertFalse(f.plugin.getMinimapBoundary().getBounds2D().isEmpty());

		f.state(GameState.LOGIN_SCREEN);
		assertNull(f.plugin.getMinimapBoundary());
	}

	@Test
	public void crossingBothBoundariesStartsOrdinaryTimer() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		storage.put("spider-a", snapshot(20, 240_000));
		ClientFixture f = new ClientFixture(storage, "spider-a");
		f.login();
		WorldPoint outside = new WorldPoint(3231, 3225, 0);
		when(f.player.getWorldLocation()).thenReturn(outside);
		f.tick();
		assertEquals(outside, f.plugin.getSafeCenters()[1]);
		assertEquals(1, f.visibleBoxes.size());
		assertTrue(f.visibleBoxes.get(0) instanceof AggressionTimer);
		assertTrue(Duration.between(Instant.now(), f.plugin.getEndTime()).getSeconds() >= 598);
	}

	@Test
	public void restoresSavedCountdownWhenEnabled() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		storage.put("spider-a", "3,301,120000,3200,3200,0,3220,3220,0,3226,3225,0");
		ClientFixture f = new ClientFixture(storage, "spider-a");
		when(f.config.restoreTimer()).thenReturn(true);
		when(f.config.calibrationMessage()).thenReturn(true);
		f.login();

		assertNotNull(f.plugin.getEndTime());
		assertEquals(1, f.visibleBoxes.size());
		assertTrue(f.visibleBoxes.get(0) instanceof AggressionTimer);
		assertEquals(new WorldPoint(3200, 3200, 0), f.plugin.getSafeCenters()[0]);
		assertEquals(new WorldPoint(3220, 3220, 0), f.plugin.getSafeCenters()[1]);
		verify(f.client, never()).addChatMessage(any(), anyString(), anyString(), any());
	}

	@Test
	public void shutdownSavesCurrentBoundary() throws Exception
	{
		Map<String, String> storage = new HashMap<>();
		ClientFixture f = new ClientFixture(storage, "spider-a");
		f.login();
		f.plugin.getSafeCenters()[0] = new WorldPoint(3200, 3200, 0);
		f.plugin.getSafeCenters()[1] = new WorldPoint(3220, 3220, 0);
		set(f.plugin, "endTime", Instant.now().plusSeconds(120));

		f.plugin.shutDown();

		String saved = storage.get("spider-a");
		assertNotNull(saved);
		assertTrue(saved.startsWith("3,301,"));
		AggroSnapshot state = AggroSnapshot.restore(saved, 301, 3226, 3225, 0, false);
		assertNotNull(state);
		assertTrue(state.remainingMillis >= 0 && state.remainingMillis <= 120000);
	}
}
