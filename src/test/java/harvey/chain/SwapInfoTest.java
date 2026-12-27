package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import harvey.chain.SwapInfo.Pool;

class SwapInfoTest {

	private static final double FEE = 0.0065;
	private static final String LINK = "https://www.signumswap.com/liquidity-pools/";

	private int loads;
	private Pool pool = new Pool(1000, 2000, FEE, 1.8);
	private final SwapInfo info = new SwapInfo(() -> {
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
	void estimatesLikeRealSwaps() {
		// mainnet transactions 3898471949836108017 and 16557814118922166517
		assertEquals(400.0713, SwapInfo.estimate(194.5167, 1300.13, 3094.519, FEE), 400.0713 * 0.0005);
		// here the user got slightly more, because the contract pays at least what was asked for
		assertEquals(2688, SwapInfo.estimate(2096.6654, 1000.998, 3997.5, FEE), 1);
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
		pool = new Pool(1000, 2000, FEE, 1.8);
		assertContains(ask("!swap"), "1 TRT = 0.5 SIGNA");
	}

	@Test
	void doesNotShowAPriceForAnEmptyPool() {
		pool = new Pool(0, 0, FEE, 1.8);
		assertContains(ask("!swap"), "try again later");
	}
}
