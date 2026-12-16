package com.orangec.npcaggressiontimerplus;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public final class PluginDevLauncher
{
    private PluginDevLauncher() {}

    public static void main(String[] args) throws Exception
    {
        ExternalPluginManager.loadBuiltin(NpcAggressionTimerPlusPlugin.class);
        RuneLite.main(args);
    }
}
