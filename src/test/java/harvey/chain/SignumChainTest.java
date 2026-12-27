package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Properties;

import org.junit.jupiter.api.Test;

class SignumChainTest {

	@Test
	void acceptsEveryNameOfTheNativeCoin() {
		assertEquals("SIGNUM", SignumChain.toTicker("signa"));
		assertEquals("SIGNUM", SignumChain.toTicker("SIGNUM"));
		assertEquals("SIGNUM", SignumChain.toTicker("Burst"));
		assertEquals("TRT", SignumChain.toTicker("trt"));
		assertEquals("TSIGNA", SignumChain.toTicker("TSIGNA"));
	}

	@Test
	void readsOldAndNewConfigurations() {
		Properties conf = new Properties();
		assertEquals("true", SignumChain.getSetting(conf, "testnet", "true"));
		conf.setProperty("BURST.testnet", "false");
		assertEquals("false", SignumChain.getSetting(conf, "testnet", "true"));
		conf.setProperty("SIGNUM.testnet", "new");
		assertEquals("new", SignumChain.getSetting(conf, "testnet", "true"));
	}

	@Test
	void readsTheTopUpAddresses() {
		assertEquals(0, SignumChain.parseAccounts("").size());
		assertEquals(2, SignumChain.parseAccounts("S-JJQS-MMA4-GHB4-4ZNZU; S-Y3RT-LCYX-ZZ4F-BMSKR").size());
		assertThrows(IllegalArgumentException.class, () -> SignumChain.parseAccounts("S-JJQS-MMA4-GHB4-4ZNZX"));
	}

	@Test
	void recognizesANodeThatDoesNotAnswer() {
		assertTrue(SignumChain.isConnectionProblem(new RuntimeException(new SocketTimeoutException("timeout"))));
		assertTrue(SignumChain.isConnectionProblem(new UnknownHostException("node")));
		assertFalse(SignumChain.isConnectionProblem(new RuntimeException("Unknown account")));
		assertFalse(SignumChain.isConnectionProblem(new NullPointerException()));
	}
}
