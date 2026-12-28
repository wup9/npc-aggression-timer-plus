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

import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AggroSnapshotTest
{
	private static final int[] TILES = {3200, 3200, 0, 3220, 3220, 0, 3226, 3225, 0};

	private static AggroSnapshot restore(String candidate)
	{
		return AggroSnapshot.restore(candidate, 301, 3226, 3225, 0, false);
	}

	@Test
	public void encodesV3WithRemainingAndRoundTrips()
	{
		AggroSnapshot snapshot = new AggroSnapshot(301, TILES, 123456);
		String encoded = snapshot.encode();
		assertTrue(encoded.startsWith("3,301,123456,"));
		AggroSnapshot state = restore(encoded);
		assertNotNull(state);
		assertArrayEquals(TILES, state.tiles);
		assertEquals(123456, state.remainingMillis);

		AggroSnapshot noTimer = restore(new AggroSnapshot(301, TILES, -1).encode());
		assertNotNull(noTimer);
		assertEquals(-1, noTimer.remainingMillis);
	}

	@Test
	public void legacyV1AndV2RestoreGeometryWithoutTimer()
	{
		AggroSnapshot v1 = restore("1,301,0,0,3200,3200,0,3220,3220,0,3226,3225,0");
		assertNotNull(v1);
		assertArrayEquals(TILES, v1.tiles);
		assertEquals(-1, v1.remainingMillis);

		AggroSnapshot aged = restore("1,301,0,240000,3200,3200,0,3220,3220,0,3226,3225,0");
		assertNotNull(aged);
		assertArrayEquals(TILES, aged.tiles);
		assertEquals(-1, aged.remainingMillis);

		AggroSnapshot v2 = restore("2,301,3200,3200,0,3220,3220,0,3226,3225,0");
		assertNotNull(v2);
		assertArrayEquals(TILES, v2.tiles);
		assertEquals(-1, v2.remainingMillis);
	}

	@Test
	public void refusesWrongWorldTilePlaneOrInstance()
	{
		String value = new AggroSnapshot(301, TILES, -1).encode();
		assertNull(AggroSnapshot.restore(value, 302, 3226, 3225, 0, false));
		assertNull(AggroSnapshot.restore(value, 301, 3227, 3225, 0, false));
		assertNull(AggroSnapshot.restore(value, 301, 3226, 3225, 1, false));
		assertNull(AggroSnapshot.restore(value, 301, 3226, 3225, 0, true));
	}

	@Test
	public void refusesCorruptGeometryAndUnknownFormat()
	{
		String value = new AggroSnapshot(301, TILES, 123456).encode();
		assertNull(restore(null));
		assertNull(restore("2,301,123"));
		assertNull(restore(value.replaceFirst("^3", "4")));
		assertNull(restore(value.replace("3226", "bogus")));
		assertNull(restore(value + ",trailing"));
		assertNull(restore(value.replace("3200,3200,0", "3200,3200,1")));
		assertNull(restore(value.replace("3220,3220,0", "4000,4000,0")));
		assertNull(restore(value.replace("123456", "-2")));
		assertNull(restore(value.replace("123456", "600001")));
		assertNull(restore(value.replace("123456", "abc")));
		assertNull(restore("x".repeat(300)));
	}
}
