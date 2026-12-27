package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import harvey.chain.SwapInfo.Pool;
import harvey.chain.SwapInfo.Reserve;

class SwapInfoTest {

	private static final double FEE = 0.0065;
	private static final String LINK = "https://www.signumswap.com/liquidity-pools/";

	private int loads;
	private Pool pool = pool("1", "SIGNA", 1000, "TRT", 2000);
	private final SwapInfo info = new SwapInfo(Arrays.asList("1"), id -> {
		loads++;
		if(pool == null)
			throw new Exception("offline");
		return pool;
	});

	private static Pool pool(String id, String x, double amountX, String y, double amountY) {
		return new Pool(id, new Reserve(x, amountX), new Reserve(y, amountY), FEE, 1.8);
	}

	private final Pool usd = pool("2", "SIGNA", 480_000, "1USDS", 550);
	private final Pool doge = pool("3", "sigDOGE", 67_000, "1USDS", 6_300);
	private final Pool smallUsd = pool("4", "SIGNA", 4_800, "1USDS", 5.5);

	private String askAll(String command) {
		SwapInfo all = new SwapInfo(Arrays.asList("4", "1", "2", "3", "9"), id -> switch (id) {
			case "1" -> pool;
			case "2" -> usd;
			case "3" -> doge;
			case "4" -> smallUsd;
			default -> throw new Exception("offline");
		});
		return all.answer(command.split("\\s+"));
	}

	@Test
	void showsAllPoolsOrThoseOfOneToken() {
		String text = askAll("!swap");
		for (String part : new String[] { "1 TRT = 0.5 SIGNA", "1 1USDS = 872.7273 SIGNA", "1 1USDS = 10.6349 sigDOGE", LINK + "3" })
			assertContains(text, part);
		assertFalse(askAll("!swap 1usds").contains("TRT"));
		assertContains(askAll("!swap sigdoge"), "1 sigDOGE = 0.09403 1USDS");
	}

	@Test
	void givesAnExampleForTheTokenThatWasAskedFor() {
		assertContains(askAll("!swap sigDOGE"), "`!swap 10 sigDOGE for 1USDS`");
	}

	@Test
	void takesTheBestPoolOfAPair() {
		assertContains(askAll("!swap 1000 SIGNA for 1USDS"), LINK + "2");
		assertContains(askAll("!swap 10 sigDOGE for 1usds"), LINK + "3");
	}

	@Test
	void doesNotClaimThatAPairIsUnknownIfAPoolIsMissing() {
		assertContains(askAll("!swap 10 ZTH for SIGNA"), "try again later");
		assertContains(askAll("!swap ZTH"), "try again later");
	}

	private String ask(String command) {
		return info.answer(command.split("\\s+"));
	}

	private static void assertContains(String text, String part) {
		assertTrue(text.contains(part), text);
	}

	@Test
	void estimatesLikeRealSwaps() {
		// mainnet transactions 3898471949836108017 and 16557814118922166517
		assertEquals(400.0713, SwapInfo.estimate(194.5167, 1300.13, 3094.519, FEE), 400.0713 * 0.0005);
		// here the user got slightly more, because the contract pays at least what was asked for
		assertEquals(2688, SwapInfo.estimate(2096.6654, 1000.998, 3997.5, FEE), 1);
	}

	@Test
	void estimatesLikeRealSwapsInTheOldVersionOfTheContract() {
		// mainnet transactions 57727847498469799 and 12778180679623753085 in the SIGNA/HOPE pool
		assertEquals(44528.1812, SwapInfo.estimate(500, 8143.6145, 771675.0802, 0.0025), 44528.1812 * 0.0005);
		assertEquals(7.37164, SwapInfo.estimate(622.2916, 727146.899, 8642.8645, 0.0025), 7.37164 * 0.0005);
	}

	@Test
	void showsBothPricesAndTheLink() {
		for (String command : new String[] { "!swap", "!swap SIGNA", "!swap trt", "!swap BURST" }) {
			String text = ask(command);
			assertContains(text, "1 TRT = 0.5 SIGNA");
			assertContains(text, "1 SIGNA = 2 TRT");
			assertContains(text, LINK);
		}
	}

	@Test
	void estimatesInBothDirections() {
		// 10 * 0.9935 = 9.935; 2000 * 9.935 / 1010 and 1000 * 9.935 / 2010
		assertContains(ask("!swap 10 SIGNA for TRT"), "19.6733 TRT");
		assertContains(ask("!swap 10 trt for signa"), "4.9428 SIGNA");
		assertContains(ask("!swap 10 SIGNA for TRT"), LINK);
	}

	@Test
	void saysThatNothingWasSwapped() {
		assertContains(ask("!swap 10 SIGNA for TRT"), "Nothing was swapped");
	}

	@Test
	void warnsOnlyIfTheSwapMovesThePriceALot() {
		assertFalse(ask("!swap 10 SIGNA for TRT").contains("⚠"));
		assertContains(ask("!swap 500 SIGNA for TRT"), "⚠");
	}

	@Test
	void explainsWrongCommands() {
		for (String command : new String[] { "!swap 10 SIGNA for SIGNA", "!swap x SIGNA for TRT", "!swap -5 SIGNA for TRT",
				"!swap NaN SIGNA for TRT", "!swap 10 SIGNA to TRT", "!swap 10 SIGNA for DOGE", "!swap DOGE", "!swap 10 SIGNA" }) {
			String text = ask(command);
			assertContains(text, "`!swap 10 SIGNA for TRT`");
			assertFalse(text.contains(LINK), text);
		}
	}

	@Test
	void asksTheNodeOnlyOnceInAWhile() {
		ask("!swap");
		ask("!swap 10 SIGNA for TRT");
		assertEquals(1, loads);
	}

	@Test
	void survivesANodeThatDoesNotAnswer() {
		pool = null;
		assertContains(ask("!swap"), "try again later");
		pool = pool("1", "SIGNA", 1000, "TRT", 2000);
		assertContains(ask("!swap"), "1 TRT = 0.5 SIGNA");
	}

	@Test
	void doesNotShowAPriceForAnEmptyPool() {
		pool = pool("1", "SIGNA", 0, "TRT", 0);
		assertContains(ask("!swap"), "try again later");
	}
}
