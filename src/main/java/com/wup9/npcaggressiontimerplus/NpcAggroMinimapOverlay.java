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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

final class NpcAggroMinimapOverlay extends Overlay
{
	private static final int DRAW_RADIUS = 80;
	// Project beyond the visible circle so edges can be clipped rather than dropped.
	private static final int PROJECTION_RADIUS = 16_384;
	private final Client client;
	private final NpcAggroAreaConfig config;
	private final NpcAggressionTimerPlusPlugin plugin;

	@Inject
	NpcAggroMinimapOverlay(Client client, NpcAggroAreaConfig config, NpcAggressionTimerPlusPlugin plugin)
	{
		this.client = client;
		this.config = config;
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setPriority(PRIORITY_LOW);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (client.getGameState() != GameState.LOGGED_IN || !config.showMinimapLines()
			|| plugin.getMinimapBoundary() == null)
		{
			return null;
		}

		Player player = client.getLocalPlayer();
		if (player == null || (config.hideIfOutOfCombat() && player.getHealthScale() == -1))
		{
			return null;
		}

		Widget map = minimap(client);
		Color color = plugin.minimapBoundaryColor();
		if (map == null || map.isHidden() || color == null)
		{
			return null;
		}

		draw(graphics, client, map.getBounds(), plugin.getMinimapBoundary(), color, config.minimapLineWidth());
		return null;
	}

	static Widget minimap(Client client)
	{
		if (!client.isResized())
		{
			return client.getWidget(InterfaceID.Toplevel.MINIMAP);
		}
		return client.getVarbitValue(VarbitID.RESIZABLE_STONE_ARRANGEMENT) == 1
			? client.getWidget(InterfaceID.ToplevelPreEoc.MINIMAP)
			: client.getWidget(InterfaceID.ToplevelOsrsStretch.MINIMAP);
	}

	static void draw(Graphics2D graphics, Client client, Rectangle map, Path2D boundary, Color color, float lineWidth)
	{
		if (map == null || map.isEmpty())
		{
			return;
		}

		double radius = Math.min(DRAW_RADIUS, Math.min(map.width, map.height) / 2.0) - 1;
		if (radius <= 0)
		{
			return;
		}

		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			g.clip(new Ellipse2D.Double(map.getCenterX() - radius, map.getCenterY() - radius, radius * 2, radius * 2));
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setColor(color);
			g.setStroke(new BasicStroke(lineWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			PathIterator iter = boundary.getPathIterator(null);
			float[] coords = new float[6];
			Point previous = null;
			Point start = null;
			while (!iter.isDone())
			{
				int kind = iter.currentSegment(coords);
				Point p = kind == PathIterator.SEG_CLOSE ? start : Perspective.localToMinimap(client,
					new LocalPoint((int) coords[0], (int) coords[1], WorldView.TOPLEVEL), PROJECTION_RADIUS);
				if (kind == PathIterator.SEG_MOVETO)
				{
					start = p;
				}
				else if (previous != null && p != null)
				{
					g.draw(new Line2D.Double(previous.getX(), previous.getY(), p.getX(), p.getY()));
				}
				previous = p;
				iter.next();
			}
		}
		finally
		{
			g.dispose();
		}
	}
}
