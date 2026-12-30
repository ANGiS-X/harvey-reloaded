package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Chain;
import harvey.Database;
import harvey.Messenger;

/** Users may have stored their memo, so it must never change. */
class DepositMemoTest {

	private static final Messenger NOBODY = (user, message) -> CompletableFuture.completedFuture(false);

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
		signum = new SignumChain(conf, db, NOBODY, "9", text -> {});
		testnet = new SignumTestnetChain(signum, conf, db, NOBODY, "9");
	}

	private void assertMemo(String memo, Chain chain, String user) throws Exception {
		assertTrue(chain.getDepositMessage(user).text().contains(memo));
		assertEquals(memo, db.getAddress(user, chain.getTicker()));
	}

	@Test
	void neverChanges() throws Exception {
		assertMemo("6a6a00b9fa73b805bc6339aa76d479ad", signum, "111");
		assertMemo("2b4c6f820c069301f597bc08262e52e5", signum, "t.111");
		assertMemo("6b86b877fe066c568ed4fc0fb86afe15", testnet, "111");
	}
}
