package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import harvey.chain.StakingInfo.Pool;

class StakingInfoTest {

	private static final long DAY = 24 * 60 * 60 * 1000L;
	private static final long NOW = 1_000 * DAY;
	private static final String LINK = "https://www.signumswap.com/staking-pools/";

	private int loads;
	private Pool pool = new Pool(995_000, 1600, 1000, 30.4, 0.9);
	private final StakingInfo info = new StakingInfo(() -> {
		loads++;
		if(pool == null)
			throw new Exception("offline");
		return pool;
	});

	private String ask(String command) {
		return info.answer(command.split("\\s+"));
	}

	private static void assertContains(String text, String part) {
		assertTrue(text.contains(part), text);
	}

	@Test
	void averagesThePayoutsOfTheLastWeek() {
		assertEquals(300, StakingInfo.averagePerDay(Map.of(NOW - DAY, 700d, NOW - 6 * DAY, 1400d, NOW - 8 * DAY, 9999d),
				NOW - 20 * DAY, NOW));
	}

	@Test
	void averagesOverAShorterTimeIfNotMoreIsKnown() {
		assertEquals(1050, StakingInfo.averagePerDay(Map.of(NOW - DAY, 700d, NOW - 2 * DAY, 1400d), NOW - 2 * DAY, NOW));
	}

	@Test
	void showsTheConditionsAndTheLink() {
		String text = ask("!staking");
		assertContains(text, "1,600 SIGNA");
		assertContains(text, "995,000 TRT");
		assertContains(text, "1,000 TRT");
		assertContains(text, "30 days");
		assertContains(text, LINK);
	}

	@Test
	void estimatesTheShareIncludingOnesOwnStake() {
		// 5000 of then 1,000,000 staked TRT
		for (String command : new String[] { "!staking 5000", "!staking 5000 TRT", "!staking 5000 trt" })
			assertContains(ask(command), "8 SIGNA** per day");
	}

	@Test
	void refusesLessThanTheMinimum() {
		String text = ask("!staking 999 TRT");
		assertContains(text, "at least 1,000 TRT");
		assertFalse(text.contains("per day"), text);
	}

	@Test
	void explainsWrongCommands() {
		for (String command : new String[] { "!staking x", "!staking -5 TRT", "!staking NaN", "!staking 5000 SIGNA", "!staking 1 2 3" })
			assertContains(ask(command), "`!staking 5000 TRT`");
		assertEquals(0, loads);
	}

	@Test
	void asksTheNodeOnlyOnceInAWhileAndSurvivesFailures() {
		pool = null;
		assertContains(ask("!staking"), "try again later");
		pool = new Pool(995_000, 1600, 1000, 30.4, 0.9);
		ask("!staking");
		ask("!staking 5000");
		assertEquals(2, loads);
	}
}
