package harvey;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;

import org.junit.jupiter.api.Test;

class HealthChecksTest {

	private static final long MINUTE = 60_000;
	private static final long NOW = 1_000_000_000_000L;

	private static Chain chainWith(long walletBalance) {
		return (Chain) Proxy.newProxyInstance(Chain.class.getClassLoader(), new Class<?>[] { Chain.class },
				(proxy, method, args) -> {
					switch (method.getName()) {
						case "getWalletBalance": return walletBalance;
						case "format": return args[0].toString();
						case "getTickerDisplay": return "SIGNA";
						default: throw new UnsupportedOperationException(method.getName());
					}
				});
	}

	@Test
	void noticesMissingUpdates() {
		assertNull(HealthChecks.updateProblem(NOW - 14 * MINUTE, NOW));
		assertNotNull(HealthChecks.updateProblem(NOW - 15 * MINUTE, NOW));
	}

	@Test
	void noticesANodeThatIsOutOfSync() {
		assertNull(HealthChecks.blockProblem(0, NOW));
		assertNull(HealthChecks.blockProblem(NOW - 59 * MINUTE, NOW));
		assertNotNull(HealthChecks.blockProblem(NOW - 60 * MINUTE, NOW));
	}

	@Test
	void noticesAWalletThatCannotCoverTheBalances() {
		assertNull(HealthChecks.coverageProblem(chainWith(100), 100, 0));
		assertNull(HealthChecks.coverageProblem(chainWith(80), 100, 20));
		assertTrue(HealthChecks.coverageProblem(chainWith(80), 100, 19).contains("20 missing"));
	}
}
