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

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.Notifier;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Notification;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.infobox.InfoBox;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.AsyncBufferedImage;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class NpcAggroTimerTest
{
	private static final WorldPoint LOGIN = new WorldPoint(3226, 3225, 0);

	private static class Fixture
	{
		final NpcAggressionTimerPlusPlugin plugin = new NpcAggressionTimerPlusPlugin();
		final Client client = mock(Client.class);
		final Player player = mock(Player.class);
		final WorldView view = mock(WorldView.class);
		final ConfigManager manager = mock(ConfigManager.class);
		final NpcAggroAreaConfig config = mock(NpcAggroAreaConfig.class);
		final Notifier notifier = mock(Notifier.class);
		final ItemManager itemManager = mock(ItemManager.class);
		final InfoBoxManager boxes = mock(InfoBoxManager.class);
		final List<InfoBox> visibleBoxes = new ArrayList<>();

		Fixture() throws Exception
		{
			when(view.getBaseX()).thenReturn(3150);
			when(view.getBaseY()).thenReturn(3150);
			when(view.getSizeX()).thenReturn(104);
			when(view.getSizeY()).thenReturn(104);
			when(client.getTopLevelWorldView()).thenReturn(view);
			when(client.getBaseX()).thenReturn(3150);
			when(client.getBaseY()).thenReturn(3150);
			when(client.getWorld()).thenReturn(301);
			when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
			when(client.getLocalPlayer()).thenReturn(player);
			when(player.getWorldLocation()).thenReturn(LOGIN);
			when(player.getCombatLevel()).thenReturn(100);
			when(manager.getRSProfileKey()).thenReturn("p");
			when(config.alwaysActive()).thenReturn(false);
			when(config.notifyExpire()).thenReturn(Notification.OFF);
			when(itemManager.getImage(anyInt())).thenReturn(mock(AsyncBufferedImage.class));
			doAnswer(call -> {
				visibleBoxes.add(call.getArgument(0));
				return null;
			}).when(boxes).addInfoBox(any());
			doAnswer(call -> {
				Predicate<InfoBox> predicate = call.getArgument(0);
				visibleBoxes.removeIf(predicate);
				return null;
			}).when(boxes).removeIf(any());

			set(plugin, "client", client);
			set(plugin, "configManager", manager);
			set(plugin, "config", config);
			set(plugin, "notifier", notifier);
			set(plugin, "itemManager", itemManager);
			set(plugin, "infoBoxManager", boxes);
		}

		void tick()
		{
			plugin.onGameTick(new GameTick());
		}

		void setField(String name, Object value) throws Exception
		{
			set(plugin, name, value);
		}
	}

	private static void set(Object target, String name, Object value) throws Exception
	{
		Field field = target.getClass().getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	@Test
	public void expiryFiresWhileInactiveAndOnce() throws Exception
	{
		Fixture f = new Fixture();
		f.setField("endTime", Instant.now().minusSeconds(1));
		f.setField("notifyOnce", true);

		f.tick();
		verify(f.notifier, times(1)).notify(eq(f.config.notifyExpire()), eq("NPC aggression has expired!"));

		f.tick();
		verify(f.notifier, times(1)).notify(eq(f.config.notifyExpire()), eq("NPC aggression has expired!"));
	}

	@Test
	public void preExpiryFiresOnceWhenInsideThresholdAndExpiryLaterFiresToo() throws Exception
	{
		Fixture f = new Fixture();
		when(f.config.preExpireSeconds()).thenReturn(60);
		f.setField("endTime", Instant.now().plusSeconds(30));
		f.setField("notifyOnce", true);

		f.tick();
		verify(f.notifier, times(1)).notify(eq(f.config.notifyExpire()), eq("NPC aggression expires soon!"));

		f.tick();
		verify(f.notifier, times(1)).notify(eq(f.config.notifyExpire()), eq("NPC aggression expires soon!"));

		f.setField("endTime", Instant.now().minusSeconds(1));
		f.tick();
		verify(f.notifier, times(1)).notify(eq(f.config.notifyExpire()), eq("NPC aggression has expired!"));
	}

	@Test
	public void warningColourUsesThresholdAndDisablesAtZero() throws Exception
	{
		Fixture f = new Fixture();
		Color warning = new Color(0xFFFF5555);
		when(f.config.warningSeconds()).thenReturn(60);
		when(f.config.warningColor()).thenReturn(warning);

		assertEquals(warning, f.plugin.timerTextColor(Duration.ofSeconds(30)));
		assertEquals(Color.WHITE, f.plugin.timerTextColor(Duration.ofSeconds(61)));

		when(f.config.warningSeconds()).thenReturn(0);
		assertEquals(Color.WHITE, f.plugin.timerTextColor(Duration.ofSeconds(1)));
	}

	@Test
	public void nonPositiveTimerCreatesNoInfoboxOrNotification() throws Exception
	{
		Fixture f = new Fixture();
		f.plugin.createTimer(Duration.ZERO);

		assertNull(f.plugin.getEndTime());
		assertTrue(f.visibleBoxes.isEmpty());

		f.tick();
		verifyNoInteractions(f.notifier);
	}
}
