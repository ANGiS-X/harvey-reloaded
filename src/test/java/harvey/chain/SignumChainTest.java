package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
