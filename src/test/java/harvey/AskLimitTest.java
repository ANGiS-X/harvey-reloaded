package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class AskLimitTest {

	private Instant now = Instant.parse("2026-12-27T23:00:00Z");
	private final AskLimit limit = new AskLimit(10, () -> now);
	private static final String RESET = "<t:" + Instant.parse("2026-12-28T00:00:00Z").getEpochSecond() + ":R>";

	private AskLimit.Result use(String user, int times) {
		AskLimit.Result result = null;
		for (int i = 0; i < times; i++)
			result = limit.use(user);
		return result;
	}

	@Test
	void saysNothingBelow80Percent() {
		assertEquals(new AskLimit.Result(true, null), use("a", 7));
	}

	@Test
	void warnsFrom80Percent() {
		AskLimit.Result result = use("a", 8);
		assertTrue(result.allowed());
		assertTrue(result.note().contains("8 of 10") && result.note().contains(RESET), result.note());
		assertTrue(use("a", 1).note().contains("9 of 10"));
	}

	@Test
	void announcesTheLastOne() {
		AskLimit.Result result = use("a", 10);
		assertTrue(result.allowed());
		assertTrue(result.note().contains("last") && result.note().contains("simpler search") && result.note().contains(RESET), result.note());
	}

	@Test
	void explainsWhyItIsSimplerAfterwards() {
		AskLimit.Result result = use("a", 11);
		assertFalse(result.allowed());
		assertTrue(result.note().contains("all 10") && result.note().contains("simpler search") && result.note().contains(RESET), result.note());
	}

	@Test
	void countsEachUserAlone() {
		use("a", 11);
		assertEquals(new AskLimit.Result(true, null), use("b", 1));
	}

	@Test
	void startsAgainAtMidnightUtc() {
		use("a", 11);
		now = Instant.parse("2026-12-28T00:00:01Z");
		assertNull(use("a", 1).note());
	}
}
