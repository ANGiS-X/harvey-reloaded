package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Properties;

import org.junit.jupiter.api.Test;

class SignumTestnetChainTest {

	private static void create(String passphrase, String testnetPassphrase) throws Exception {
		Properties conf = new Properties();
		conf.setProperty("SIGNUM.passphrase", passphrase);
		conf.setProperty("SIGNUM_TESTNET.passphrase", testnetPassphrase);
		new SignumTestnetChain(new SignumChain(conf, null, null, null, text -> {}), conf, null, null, null);
	}

	@Test
	void refusesToShareTheWalletWithSigna() {
		assertThrows(IllegalArgumentException.class, () -> create("same", "same"));
		assertDoesNotThrow(() -> create("one", "two"));
	}
}
