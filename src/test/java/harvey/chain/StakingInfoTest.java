package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.Test;

import harvey.chain.StakingInfo.Pool;

class StakingInfoTest {

	private static final long DAY = 24 * 60 * 60 * 1000L;
	private static final long NOW = 1_000 * DAY;
	private static final String LINK = "https://www.signumswap.com/staking-pools/";

	private static final Pool TRT_POOL = new Pool("1", "TRT", 995_000, 1600, 1000, 30.4, 0.9, null, 0);

	private int loads;
	private Pool pool = TRT_POOL;
	private final StakingInfo info = new StakingInfo(Arrays.asList("1"), id -> {
		loads++;
		if(pool == null)
			throw new Exception("offline");
		return pool;
	});

	private String askAll(String command) {
		Pool zth = new Pool("2", "ZTH", 900, 50, 10, 0, 0.9, "SIJU", 2_125_733);
		return new StakingInfo(Arrays.asList("1", "2"), id -> id.equals("1") ? TRT_POOL : zth).answer(command.split("\\s+"));
	}

	@Test
	void showsSeveralPools() {
		String text = askAll("!staking");
		for (String part : new String[] { "TRT", "1,600 SIGNA", "ZTH", "50 SIGNA", "not locked", LINK + "2" })
			assertContains(text, part);
		assertContains(askAll("!staking 100 zth"), "5 SIGNA** per day");
		assertFalse(askAll("!staking ZTH").contains("staking-pools/1"));
		assertContains(askAll("!staking ZTH"), "`!staking 5000 ZTH`");
	}

	@Test
	void asksForTheTokenIfThereAreSeveral() {
		assertContains(askAll("!staking 5000"), "`!staking 5000 TRT`");
	}

	@Test
	void tellsAboutOtherPayoutsAndTheEnd() {
		String text = askAll("!staking ZTH");
		assertContains(text, "SIJU, which is not counted");
		assertContains(text, "ends at block 2125733");
	}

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
	}

	@Test
	void asksTheNodeOnlyOnceInAWhileAndSurvivesFailures() {
		pool = null;
		assertContains(ask("!staking"), "try again later");
		pool = TRT_POOL;
		ask("!staking");
		ask("!staking 5000");
		assertEquals(2, loads);
	}
}
