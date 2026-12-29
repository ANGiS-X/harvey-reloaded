package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Chain;
import harvey.Database;
import harvey.TelegramBotInterface;

/** Users may have stored their memo, so it must never change. */
class DepositMemoTest {

	@TempDir
	Path dir;

	private Database db;
	private SignumChain signum;
	private SignumTestnetChain testnet;

	@BeforeEach
	void open() throws Exception {
		Properties conf = new Properties();
		conf.setProperty("SIGNUM.passphrase", "one");
		conf.setProperty("SIGNUM_TESTNET.passphrase", "two");
		db = new Database(dir.toString());
		TelegramBotInterface bot = new TelegramBotInterface() {
			public boolean validUser(String user) {
				return true;
			}

			public void sendMessage(String user, String title, String msg, String footer) {
			}

			public void setChains(LinkedHashMap<String, Chain> chains) {
			}
		};
		signum = new SignumChain(conf, db, null, bot);
		testnet = new SignumTestnetChain(signum, conf, db, null, bot);
	}

	private void assertMemo(String memo, Chain chain, String user) throws Exception {
		chain.showDepositMessage(user, new String[0]);
		assertEquals(memo, db.getAddress(user, chain.getTicker()));
	}

	@Test
	void neverChanges() throws Exception {
		assertMemo("6a6a00b9fa73b805bc6339aa76d479ad", signum, "111");
		assertMemo("2b4c6f820c069301f597bc08262e52e5", signum, "t.111");
		assertMemo("6b86b877fe066c568ed4fc0fb86afe15", testnet, "111");
	}
}
