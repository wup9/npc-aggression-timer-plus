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
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import net.runelite.api.CameraFocusableEntity;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetInfo;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Verifies the official projection before integrating a minimap overlay. */
public class AggroMinimapProjectionTest
{
	@Test
	public void selectsMinimapForEachLayout()
	{
		Client client = mock(Client.class);
		Widget fixed = mock(Widget.class);
		Widget classic = mock(Widget.class);
		Widget modern = mock(Widget.class);
		when(client.getWidget(InterfaceID.Toplevel.MINIMAP)).thenReturn(fixed);
		when(client.getWidget(InterfaceID.ToplevelOsrsStretch.MINIMAP)).thenReturn(classic);
		when(client.getWidget(InterfaceID.ToplevelPreEoc.MINIMAP)).thenReturn(modern);

		assertEquals(fixed, NpcAggroMinimapOverlay.minimap(client));
		when(client.isResized()).thenReturn(true);
		assertEquals(classic, NpcAggroMinimapOverlay.minimap(client));
		when(client.getVarbitValue(VarbitID.RESIZABLE_STONE_ARRANGEMENT)).thenReturn(1);
		assertEquals(modern, NpcAggroMinimapOverlay.minimap(client));
	}

	// RuneLite's own Perspective.localToMinimap still calls the WidgetInfo overload.
	@Test
	public void sameBoundaryVertexTracksCameraRotationAndZoom()
	{
		Client client = mock(Client.class);
		CameraFocusableEntity focus = mock(CameraFocusableEntity.class);
		Widget minimap = mock(Widget.class);
		when(client.getCameraFocusEntity()).thenReturn(focus);
		when(focus.getCameraFocus()).thenReturn(new LocalPoint(704, 704, WorldView.TOPLEVEL));
		when(client.getWidget(WidgetInfo.FIXED_VIEWPORT_MINIMAP_DRAW_AREA)).thenReturn(minimap);
		when(minimap.getCanvasLocation()).thenReturn(new Point(600, 20));
		when(minimap.getWidth()).thenReturn(160);
		when(minimap.getHeight()).thenReturn(160);

		LocalPoint edge = new LocalPoint(896, 640, WorldView.TOPLEVEL);
		when(client.getMinimapZoom()).thenReturn(4.0);
		assertEquals(new Point(686, 102), Perspective.localToMinimap(client, edge));
		when(client.getCameraYawTarget()).thenReturn(4096);
		assertEquals(new Point(678, 106), Perspective.localToMinimap(client, edge));
		when(client.getMinimapZoom()).thenReturn(8.0);
		assertEquals(new Point(676, 112), Perspective.localToMinimap(client, edge));
		assertNull(Perspective.localToMinimap(client, new LocalPoint(704 + 2048, 704, WorldView.TOPLEVEL)));
		when(minimap.isHidden()).thenReturn(true);
		assertNull(Perspective.localToMinimap(client, edge));
	}

	@Test
	public void drawClipsAtMapEdgeAndRotatesWithoutPaintingOrbs()
	{
		Client client = mock(Client.class);
		CameraFocusableEntity focus = mock(CameraFocusableEntity.class);
		Widget minimap = mock(Widget.class);
		when(client.getCameraFocusEntity()).thenReturn(focus);
		when(focus.getCameraFocus()).thenReturn(new LocalPoint(4096, 4096, WorldView.TOPLEVEL));
		when(client.getWidget(WidgetInfo.FIXED_VIEWPORT_MINIMAP_DRAW_AREA)).thenReturn(minimap);
		when(minimap.getCanvasLocation()).thenReturn(new Point(20, 20));
		when(minimap.getWidth()).thenReturn(160);
		when(minimap.getHeight()).thenReturn(160);
		when(client.getMinimapZoom()).thenReturn(4.0);
		Rectangle bounds = new Rectangle(20, 20, 160, 160);
		Path2D edge = new Path2D.Double();
		edge.moveTo(512, 4096);
		edge.lineTo(7680, 4096);
		BufferedImage canvas = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = canvas.createGraphics();
		NpcAggroMinimapOverlay.draw(g, client, bounds, edge, Color.YELLOW, 2f);
		assertEquals(Color.YELLOW.getRGB(), canvas.getRGB(50, 100));
		assertEquals(0, canvas.getRGB(15, 100));
		assertEquals(0, canvas.getRGB(100, 45));
		g.dispose();

		canvas = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
		g = canvas.createGraphics();
		NpcAggroMinimapOverlay.draw(g, client, bounds, edge, Color.YELLOW, 3f);
		assertEquals(Color.YELLOW.getRGB(), canvas.getRGB(50, 100));
		g.dispose();

		when(client.getCameraYawTarget()).thenReturn(4096);
		canvas = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
		g = canvas.createGraphics();
		NpcAggroMinimapOverlay.draw(g, client, bounds, edge, Color.YELLOW, 2f);
		assertEquals(Color.YELLOW.getRGB(), canvas.getRGB(100, 45));
		assertEquals(0, canvas.getRGB(50, 100));
		assertEquals(0, canvas.getRGB(100, 15));
		g.dispose();
	}
}
