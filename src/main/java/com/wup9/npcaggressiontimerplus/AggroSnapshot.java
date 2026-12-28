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

/** The last known boundary, not a reading of server aggression state. */
final class AggroSnapshot
{
	static final String KEY = "boundarySnapshotV1"; // Stable key: read V1/V2/V3 and write V3.

	final int world;
	final int[] tiles;
	final long remainingMillis;
	private static final long MAX_REMAINING_MILLIS = 600_000L;

	AggroSnapshot(int world, int[] tiles, long remainingMillis)
	{
		this.world = world;
		this.tiles = tiles.clone();
		this.remainingMillis = remainingMillis;
	}

	String encode()
	{
		StringBuilder value = new StringBuilder("3,").append(world).append(',').append(remainingMillis);
		for (int tile : tiles)
		{
			value.append(',').append(tile);
		}
		return value.toString();
	}

	static AggroSnapshot restore(String value, int world, int x, int y, int plane, boolean instanced)
	{
		if (instanced || value == null || value.length() > 160 || world <= 0)
		{
			return null;
		}

		String[] fields = value.split(",", -1);
		boolean legacyV1 = fields.length == 13 && "1".equals(fields[0]);
		boolean v2 = fields.length == 11 && "2".equals(fields[0]);
		boolean v3 = fields.length == 12 && "3".equals(fields[0]);
		if (!legacyV1 && !v2 && !v3)
		{
			return null;
		}

		try
		{
			if (Integer.parseInt(fields[1]) != world)
			{
				return null;
			}

			long remainingMillis = -1;
			if (v3)
			{
				remainingMillis = Long.parseLong(fields[2]);
				if (remainingMillis < -1 || remainingMillis > MAX_REMAINING_MILLIS)
				{
					return null;
				}
			}

			int tileOffset = legacyV1 ? 4 : v3 ? 3 : 2;
			int[] tiles = new int[9];
			for (int i = 0; i < tiles.length; i++)
			{
				tiles[i] = Integer.parseInt(fields[i + tileOffset]);
				int limit = i % 3 == 2 ? 3 : 16383;
				if (tiles[i] < 0 || tiles[i] > limit)
				{
					return null;
				}
			}

			if (tiles[2] != plane || tiles[5] != plane || tiles[8] != plane
				|| tiles[6] != x || tiles[7] != y || (!contains(tiles, 0, x, y) && !contains(tiles, 3, x, y)))
			{
				return null;
			}
			return new AggroSnapshot(world, tiles, remainingMillis);
		}
		catch (NumberFormatException ex)
		{
			return null;
		}
	}

	private static boolean contains(int[] tiles, int offset, int x, int y)
	{
		return Math.max(Math.abs(tiles[offset] - x), Math.abs(tiles[offset + 1] - y)) <= 10;
	}
}
