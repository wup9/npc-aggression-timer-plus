package com.wup9.npcaggressiontimerplus;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.npcunaggroarea.NpcAggroAreaPlugin;
import org.junit.Test;
import static org.junit.Assert.*;

public class PluginPackagingTest
{
    @Test
    public void usesSeparateConfigAndIsEnabledByDefault()
    {
        assertEquals("npcAggressionTimerPlus", NpcAggroAreaConfig.class.getAnnotation(ConfigGroup.class).value());
        PluginDescriptor descriptor = NpcAggressionTimerPlusPlugin.class.getAnnotation(PluginDescriptor.class);
        assertEquals("NPC Aggression Timer Plus", descriptor.name());
        assertTrue(descriptor.enabledByDefault());
    }

    @Test
    public void runeLiteConflictMatchingIsBidirectionalWithTheStockPlugin() throws ReflectiveOperationException
    {
        final Constructor<?> constructor = Arrays.stream(PluginManager.class.getDeclaredConstructors())
            .filter(c -> c.isAnnotationPresent(javax.inject.Inject.class))
            .findFirst().orElseThrow(AssertionError::new);
        constructor.setAccessible(true);
        Object[] args = Arrays.stream(constructor.getParameterTypes())
            .map(type -> type == boolean.class ? Boolean.FALSE : null).toArray();
        PluginManager manager = (PluginManager) constructor.newInstance(args);
        Plugin stock = new NpcAggroAreaPlugin();
        Plugin plus = new NpcAggressionTimerPlusPlugin();
        assertEquals("NPC Aggression Timer", stock.getClass().getAnnotation(PluginDescriptor.class).name());
        manager.getPlugins().add(stock);
        manager.getPlugins().add(plus);
        assertEquals(java.util.List.of(stock), manager.conflictsForPlugin(plus));
        assertEquals(java.util.List.of(plus), manager.conflictsForPlugin(stock));
    }
}
