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
import java.lang.reflect.Field;
import java.time.Instant;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class NpcAggroOverlayTest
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
			when(manager.getRSProfileKey()).thenReturn("p");
			when(config.alwaysActive()).thenReturn(true);

			set(plugin, "client", client);
			set(plugin, "configManager", manager);
			set(plugin, "config", config);
			set(plugin, "infoBoxManager", mock(InfoBoxManager.class));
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
	public void opacityReplacesAlpha()
	{
		Color base = new Color(0x10, 0x20, 0x30, 0xFF);
		Color twenty = NpcAggroAreaOverlay.withOpacity(base, 20);
		assertEquals(0x10, twenty.getRed());
		assertEquals(0x20, twenty.getGreen());
		assertEquals(0x30, twenty.getBlue());
		assertEquals(51, twenty.getAlpha());
		assertEquals(0, NpcAggroAreaOverlay.withOpacity(base, 0).getAlpha());
		assertEquals(255, NpcAggroAreaOverlay.withOpacity(base, 100).getAlpha());
		assertNull(NpcAggroAreaOverlay.withOpacity(null, 50));
	}

	@Test
	public void fillGeometryComputedWhenOnlyFillEnabled() throws Exception
	{
		Fixture f = new Fixture();
		f.plugin.getSafeCenters()[0] = new WorldPoint(3200, 3200, 0);
		f.plugin.getSafeCenters()[1] = new WorldPoint(3220, 3220, 0);
		when(f.config.showAreaLines()).thenReturn(false);
		when(f.config.showMinimapLines()).thenReturn(false);
		when(f.config.showAreaFill()).thenReturn(true);

		f.plugin.scanNpcs();
		assertNotNull(f.plugin.getAreaFill());
		assertNull(f.plugin.getLinesToDisplay()[0]);
		assertNull(f.plugin.getMinimapBoundary());

		when(f.config.showAreaFill()).thenReturn(false);
		f.plugin.scanNpcs();
		assertNull(f.plugin.getAreaFill());
		assertNull(f.plugin.getLinesToDisplay()[0]);
		assertNull(f.plugin.getMinimapBoundary());
	}

	@Test
	public void separateMinimapColoursFollowTimerState() throws Exception
	{
		Fixture f = new Fixture();
		Color groundAggro = new Color(0x11, 0x22, 0x33, 0x44);
		Color groundUnaggro = new Color(0x44, 0x33, 0x22, 0x55);
		Color miniAggro = new Color(0xAA, 0xBB, 0xCC, 0x66);
		Color miniUnaggro = new Color(0xCC, 0xBB, 0xAA, 0x77);
		when(f.config.aggroAreaColor()).thenReturn(groundAggro);
		when(f.config.unaggroAreaColor()).thenReturn(groundUnaggro);
		when(f.config.minimapAggroColor()).thenReturn(miniAggro);
		when(f.config.minimapUnaggroColor()).thenReturn(miniUnaggro);

		f.setField("endTime", Instant.now().plusSeconds(60));
		assertEquals(groundAggro, f.plugin.boundaryColor());
		assertEquals(miniAggro, f.plugin.minimapBoundaryColor());

		f.setField("endTime", Instant.now().minusSeconds(1));
		assertEquals(groundUnaggro, f.plugin.boundaryColor());
		assertEquals(miniUnaggro, f.plugin.minimapBoundaryColor());

		f.setField("endTime", null);
		assertEquals(groundUnaggro, f.plugin.boundaryColor());
		assertEquals(miniUnaggro, f.plugin.minimapBoundaryColor());
	}
}
