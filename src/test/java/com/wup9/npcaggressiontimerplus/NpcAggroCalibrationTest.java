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

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.Notifier;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.slayer.SlayerPluginService;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.AsyncBufferedImage;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NpcAggroCalibrationTest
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
		final InfoBoxManager boxes = mock(InfoBoxManager.class);
		final ItemManager itemManager = mock(ItemManager.class);
		final Notifier notifier = mock(Notifier.class);
		final SlayerPluginService slayer = mock(SlayerPluginService.class);
		WorldPoint location = LOGIN;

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
			when(player.getWorldLocation()).thenAnswer(call -> location);
			when(manager.getRSProfileKey()).thenReturn("p");
			when(itemManager.getImage(anyInt())).thenReturn(mock(AsyncBufferedImage.class));

			when(config.alwaysActive()).thenReturn(true);
			when(config.showTimer()).thenReturn(true);

			set(plugin, "client", client);
			set(plugin, "configManager", manager);
			set(plugin, "config", config);
			set(plugin, "itemManager", itemManager);
			set(plugin, "infoBoxManager", boxes);
			set(plugin, "notifier", notifier);
			set(plugin, "slayerPluginService", slayer);
		}

		void tick()
		{
			plugin.onGameTick(new GameTick());
		}

		void moveTo(WorldPoint point)
		{
			location = point;
		}
	}

	private static void set(Object target, String name, Object value) throws Exception
	{
		Field field = target.getClass().getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	@Test
	public void hidesCalibrationPromptWhenDisabledOrCalibrated() throws Exception
	{
		Fixture f = new Fixture();
		when(f.config.showCalibrationPrompt()).thenReturn(true);

		UncalibratedInfobox infobox = new UncalibratedInfobox(mock(BufferedImage.class), f.plugin);
		assertTrue(f.plugin.shouldDisplayCalibrationPrompt());
		assertTrue(infobox.render());

		f.plugin.getSafeCenters()[1] = new WorldPoint(3220, 3220, 0);
		assertFalse(f.plugin.shouldDisplayCalibrationPrompt());
		assertFalse(infobox.render());

		f.plugin.getSafeCenters()[1] = null;
		when(f.config.showCalibrationPrompt()).thenReturn(false);
		assertFalse(f.plugin.shouldDisplayCalibrationPrompt());
		assertFalse(infobox.render());
	}

	@Test
	public void calibrationMessageFiresOnlyOnLiveCalibration() throws Exception
	{
		Fixture enabled = new Fixture();
		when(enabled.config.calibrationMessage()).thenReturn(true);
		enabled.tick();
		enabled.moveTo(new WorldPoint(3180, 3225, 0));
		enabled.tick();
		verify(enabled.client).addChatMessage(ChatMessageType.GAMEMESSAGE, "",
			"NPC Aggression Timer Plus: calibrated.", null);

		Fixture disabled = new Fixture();
		when(disabled.config.calibrationMessage()).thenReturn(false);
		disabled.tick();
		disabled.moveTo(new WorldPoint(3180, 3225, 0));
		disabled.tick();
		verify(disabled.client, never()).addChatMessage(any(), anyString(), anyString(), any());
	}
}
