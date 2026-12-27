package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database;
import harvey.chain.SignumTokens.Spec;

class SignumTokensTest {

	private static final String TRT = "12402415494995249540";
	private static final String ZTH = "13581159595635176234";

	@TempDir
	Path dir;

	private Database db;
	private final List<String> lookups = new ArrayList<>();
	private final List<String> notices = new ArrayList<>();

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
	}

	private List<Spec> parse(String setting) throws Exception {
		return SignumTokens.parse(setting, false, id -> {
			lookups.add(id);
			return 3;
		});
	}

	private void check(String setting) throws Exception {
		SignumTokens.check(db, parse(setting), false, notices::add);
	}

	@Test
	void keepsTheTokensHarveyAlwaysHadIfNothingIsSet() throws Exception {
		assertEquals(Arrays.asList(
				new Spec("TRT", TRT, 4),
				new Spec("TMG", "11955007191311588286", 2),
				new Spec("SPACE", "10361645263074805285", 2),
				new Spec("CLMSI", "10564927423159412675", 4),
				new Spec("CSLICE", "13848459226087369532", 4),
				new Spec("PIZZA", "2742339563614125644", 5)), parse(null));
		assertEquals(Arrays.asList(new Spec("TRT", "13868324881938171674", 4)), SignumTokens.parse(null, true, null));
		assertTrue(lookups.isEmpty());
	}

	@Test
	void readsTheDecimalsOfNewTokensFromTheNode() throws Exception {
		assertEquals(Arrays.asList(new Spec("TRT", TRT, 4), new Spec("ZTH", ZTH, 3)), parse(" TRT:" + TRT + "; zth:" + ZTH + ";"));
		assertEquals(Arrays.asList(ZTH), lookups);
	}

	@Test
	void refusesWrongSettings() {
		for (String setting : new String[] { "ZTH", "ZTH:abc", "ELEVENCHARS:" + ZTH, "Z-H:" + ZTH, "123:" + ZTH, "SIGNA:" + ZTH,
				"BURST:" + ZTH, "TSIGNA:" + ZTH, "ZTH:" + ZTH + ";ZTH:" + TRT, "ZTH:" + ZTH + ";ZZZ:" + ZTH })
			assertThrows(IllegalArgumentException.class, () -> parse(setting), setting);
		assertThrows(IllegalArgumentException.class, () -> SignumTokens.parse("ZTH:" + ZTH, false, id -> 9));
	}

	@Test
	void acceptsNamesAsLongAsOnTheBlockchain() throws Exception {
		assertEquals("SOVRNSTACK", parse("SovrnStack:" + ZTH).get(0).ticker());
	}

	@Test
	void acceptsExistingBalancesOfTheKnownTokens() throws Exception {
		db.changeBalance("bob", "TRT", 5);
		check(null);
		check("TRT:" + TRT + ";ZTH:" + ZTH);
		assertTrue(notices.isEmpty());
	}

	@Test
	void doesNotTurnBalancesOfAnotherCoinIntoAToken() throws Exception {
		db.changeBalance("bob", "DOGE", 5);
		assertThrows(IllegalArgumentException.class, () -> check("DOGE:" + ZTH));
		db.changeBalance("bob", "DOGE", -5);
		check("DOGE:" + ZTH);
	}

	@Test
	void doesNotExchangeATokenThatUsersHold() throws Exception {
		db.changeBalance("bob", "TRT", 5);
		assertThrows(IllegalArgumentException.class, () -> check("TRT:" + ZTH));

		check("NEW:" + ZTH);
		db.changeBalance("bob", "NEW", 5);
		check("NEW:" + ZTH);
		assertThrows(IllegalArgumentException.class, () -> check("NEW:" + TRT));
	}

	@Test
	void warnsIfATokenThatUsersHoldIsMissing() throws Exception {
		check("TRT:" + TRT + ";NEW:" + ZTH);
		db.changeBalance("bob", "NEW", 5);
		db.changeBalance("bob", "TMG", 5);
		notices.clear();
		check("TRT:" + TRT);
		assertEquals(2, notices.size());
		assertTrue(notices.toString().contains("NEW") && notices.toString().contains("TMG"), notices.toString());
	}
}
