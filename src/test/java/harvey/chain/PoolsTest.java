package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class PoolsTest {

	private volatile String offline = "";
	private final AtomicInteger loads = new AtomicInteger();
	private final Pools<String> pools = new Pools<>(Arrays.asList("1", "2"), 60_000, id -> {
		loads.incrementAndGet();
		if(offline.contains(id))
			throw new Exception("offline");
		return "pool " + id;
	});

	@Test
	void readsTheIds() {
		assertEquals(Arrays.asList("12", "34"), Pools.parseIds(" 12; 34;"));
		assertEquals(Collections.emptyList(), Pools.parseIds(""));
		assertThrows(IllegalArgumentException.class, () -> Pools.parseIds("12;S-YBT6"));
	}

	@Test
	void loadsEachPoolOnlyOnceInAWhile() throws Exception {
		assertEquals(Arrays.asList("pool 1", "pool 2"), pools.get().pools());
		assertTrue(pools.get().isComplete());
		assertEquals(2, loads.get());
	}

	@Test
	void leavesOutAPoolThatCannotBeRead() throws Exception {
		offline = "1";
		assertEquals(Arrays.asList("pool 2"), pools.get().pools());
		assertFalse(pools.get().isComplete());
		offline = "";
		assertEquals(Arrays.asList("pool 1", "pool 2"), pools.get().pools());
	}

	@Test
	void failsIfNoPoolCanBeRead() {
		offline = "12";
		assertThrows(Exception.class, pools::get);
	}
}
