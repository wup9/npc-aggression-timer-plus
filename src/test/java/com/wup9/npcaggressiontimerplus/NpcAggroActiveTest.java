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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.slayer.SlayerPluginService;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class NpcAggroActiveTest
{
	private static final WorldPoint LOGIN = new WorldPoint(3226, 3225, 0);

	@SuppressWarnings("unchecked")
	private static class Fixture
	{
		final NpcAggressionTimerPlusPlugin plugin = new NpcAggressionTimerPlusPlugin();
		final Client client = mock(Client.class);
		final Player player = mock(Player.class);
		final WorldView view = mock(WorldView.class);
		final ConfigManager manager = mock(ConfigManager.class);
		final NpcAggroAreaConfig config = mock(NpcAggroAreaConfig.class);
		final SlayerPluginService slayer = mock(SlayerPluginService.class);
		final IndexedObjectSet<NPC> npcSet = mock(IndexedObjectSet.class);
		final List<NPC> npcs = new ArrayList<>();
		WorldPoint location = LOGIN;

		Fixture() throws Exception
		{
			when(client.getTopLevelWorldView()).thenReturn(view);
			when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
			when(client.getWorld()).thenReturn(301);
			when(client.getLocalPlayer()).thenReturn(player);
			when(player.getWorldLocation()).thenAnswer(call -> location);
			when(player.getCombatLevel()).thenReturn(100);
			when(manager.getRSProfileKey()).thenReturn("p");
			doReturn(npcSet).when(view).npcs();
			when(npcSet.iterator()).thenAnswer(call -> npcs.iterator());
			when(slayer.getTargets()).thenReturn(Collections.emptyList());
			when(config.alwaysActive()).thenReturn(false);
			when(config.showOnSlayerTask()).thenReturn(false);

			set(plugin, "client", client);
			set(plugin, "configManager", manager);
			set(plugin, "config", config);
			set(plugin, "slayerPluginService", slayer);
			set(plugin, "npcNamePatterns", Collections.singletonList("goblin"));
		}

		void tick()
		{
			plugin.onGameTick(new GameTick());
		}
	}

	private static void set(Object target, String name, Object value) throws Exception
	{
		Field field = target.getClass().getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static NPC npc(String name, int combatLevel)
	{
		NPC npc = mock(NPC.class);
		NPCComposition composition = mock(NPCComposition.class);
		when(composition.getName()).thenReturn(name);
		when(composition.getCombatLevel()).thenReturn(combatLevel);
		when(npc.getTransformedComposition()).thenReturn(composition);
		return npc;
	}

	@Test
	public void spawnDespawnTogglesActiveForNameFilter() throws Exception
	{
		Fixture f = new Fixture();
		NPC goblin = npc("Goblin", 100);
		NPC rat = npc("Rat", 100);

		f.plugin.onNpcSpawned(new NpcSpawned(goblin));
		assertTrue(f.plugin.isActive());

		f.plugin.onNpcDespawned(new NpcDespawned(goblin));
		assertFalse(f.plugin.isActive());

		f.plugin.onNpcSpawned(new NpcSpawned(rat));
		assertFalse(f.plugin.isActive());
	}

	@Test
	public void alwaysActiveIgnoresDespawn() throws Exception
	{
		Fixture f = new Fixture();
		when(f.config.alwaysActive()).thenReturn(true);
		f.plugin.scanNpcs();
		assertTrue(f.plugin.isActive());

		f.plugin.onNpcDespawned(new NpcDespawned(npc("Goblin", 100)));
		assertTrue(f.plugin.isActive());
	}

	@Test
	public void scanRebuildsFromWorldView() throws Exception
	{
		Fixture f = new Fixture();
		f.npcs.add(npc("Goblin", 100));
		f.plugin.scanNpcs();
		assertTrue(f.plugin.isActive());

		f.npcs.clear();
		f.plugin.scanNpcs();
		assertFalse(f.plugin.isActive());
	}

	@Test
	public void slayerRescanRunsEveryFiftyTicks() throws Exception
	{
		Fixture f = new Fixture();
		when(f.config.showOnSlayerTask()).thenReturn(true);
		NPC goblin = npc("Goblin", 100);

		for (int i = 0; i < 49; i++)
		{
			f.tick();
		}
		assertFalse(f.plugin.isActive());

		f.npcs.add(goblin);
		f.tick();
		assertTrue(f.plugin.isActive());
	}
}
