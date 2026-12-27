package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Drop.Claim;

class DropTest {

	private static final String ID = "175928847299117063";
	private static final String ALICE = "111";
	private static final String BOB = "222";
	private static final String CAROL = "333";
	private static final long END = 1_000_000;

	@TempDir
	Path dir;

	private Database db;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.changeBalance(ALICE, "TRT", 100);
	}

	private boolean start(long amountEach, int shares) throws Exception {
		return db.startDrop(ID, "9", ALICE, "TRT", amountEach, shares, END);
	}

	private void assertBalances(long alice, long bob, long carol) throws Exception {
		assertEquals(alice, db.getBalance(ALICE, "TRT"));
		assertEquals(bob, db.getBalance(BOB, "TRT"));
		assertEquals(carol, db.getBalance(CAROL, "TRT"));
		assertEquals(100, db.getBalanceTotal("TRT"));
	}

	@Test
	void takesTheCoinsFromTheSenderAtOnce() throws Exception {
		assertTrue(start(20, 3));
		assertBalances(40, 0, 0);
		assertTrue(db.getDrop(ID).isOpen());
	}

	@Test
	void needsEnoughBalance() throws Exception {
		assertFalse(start(34, 3));
		assertNull(db.getDrop(ID));
		assertBalances(100, 0, 0);
	}

	@Test
	void refusesWrongAmounts() {
		assertThrows(IllegalArgumentException.class, () -> start(0, 3));
		assertThrows(IllegalArgumentException.class, () -> start(5, 0));
		assertThrows(ArithmeticException.class, () -> start(Long.MAX_VALUE, 2));
	}

	@Test
	void givesEachUserOneShare() throws Exception {
		start(20, 3);
		assertEquals(Claim.RECEIVED, db.claimDrop(ID, BOB, 0));
		assertEquals(Claim.ALREADY_RECEIVED, db.claimDrop(ID, BOB, 0));
		assertEquals(Claim.OWN_DROP, db.claimDrop(ID, ALICE, 0));
		assertBalances(40, 20, 0);
		assertEquals(Arrays.asList(BOB), db.getDrop(ID).receivers());
	}

	@Test
	void endsWithTheLastShare() throws Exception {
		start(20, 1);
		db.claimDrop(ID, BOB, 0);
		assertFalse(db.getDrop(ID).isOpen());
		assertEquals(Claim.OVER, db.claimDrop(ID, CAROL, 0));
		assertFalse(db.closeDrop(ID));
		assertBalances(80, 20, 0);
	}

	@Test
	void returnsTheRestOnlyOnce() throws Exception {
		start(20, 3);
		db.claimDrop(ID, BOB, 0);
		assertTrue(db.closeDrop(ID));
		assertFalse(db.closeDrop(ID));
		assertEquals(Claim.OVER, db.claimDrop(ID, CAROL, 0));
		assertBalances(80, 20, 0);
	}

	@Test
	void findsExpiredDropsAfterARestart() throws Exception {
		start(20, 3);
		assertEquals(Collections.emptyList(), db.getExpiredDrops(END - 1));
		assertEquals(Claim.OVER, db.claimDrop(ID, BOB, END));

		db = new Database(dir.toString());
		assertEquals(Arrays.asList(ID), db.getExpiredDrops(END));
		db.closeDrop(ID);
		assertEquals(Collections.emptyList(), db.getExpiredDrops(END));
		assertBalances(100, 0, 0);
	}

	@Test
	void survivesUnknownDrops() throws Exception {
		assertEquals(Claim.OVER, db.claimDrop("1", BOB, 0));
		assertFalse(db.closeDrop("1"));
	}

	@Test
	void neverGivesAwayMoreThanTheShares() throws Exception {
		start(10, 5);
		ExecutorService threads = Executors.newFixedThreadPool(8);
		// 20 users, everyone clicks twice
		List<Callable<Claim>> clicks = IntStream.range(0, 40)
				.mapToObj(i -> (Callable<Claim>) () -> db.claimDrop(ID, "user" + i % 20, 0)).collect(Collectors.toList());
		int received = 0;
		for (var click : threads.invokeAll(clicks))
			received += click.get() == Claim.RECEIVED ? 1 : 0;
		threads.shutdown();
		assertEquals(5, received);
		assertEquals(5, db.getDrop(ID).receivers().stream().distinct().count());
		assertEquals(50, db.getBalance(ALICE, "TRT"));
		assertEquals(100, db.getBalanceTotal("TRT"));
	}

	@Test
	void showsInTheHistory() throws Exception {
		start(20, 3);
		db.claimDrop(ID, BOB, 0);
		db.closeDrop(ID);
		History history = new History(db, (ticker, amount) -> amount + " " + ticker);
		assertEquals(Arrays.asList("**+20 TRT** drop from <@111>, <t:1462015105:d>"), history.describe(BOB, 10));
		assertEquals(Arrays.asList("**+40 TRT** rest of your drop, <t:1462015105:d>", "**-60 TRT** drop, <t:1462015105:d>"),
				history.describe(ALICE, 10));
	}

	@Test
	void describesWhatIsLeft() throws Exception {
		start(20, 3);
		db.setDropMessage(ID, "77");
		assertEquals("77", db.getDrop(ID).message());
		assertDescription("<@111> drops **60 TRT**", "first 3", "**20 TRT**", "3 of 3 left", "<t:1000:R>");
		db.claimDrop(ID, BOB, 0);
		assertDescription("2 of 3 left", "<@222>");
		db.closeDrop(ID);
		assertDescription("over", "<@222>", "40 TRT went back");
	}

	private void assertDescription(String... parts) throws Exception {
		String text = db.getDrop(ID).describe((ticker, amount) -> amount + " " + ticker);
		for (String part : parts)
			assertTrue(text.contains(part), text);
	}
}
