package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database.Booking;

class HistoryTest {

	private static final String ALICE = "111";
	private static final String BOB = "222";
	// the id of a Discord message contains its time, this one is from the Discord documentation
	private static final String MESSAGE = "discord:9:175928847299117063:";
	private static final String TIME = "<t:1462015105:d>";

	@TempDir
	Path dir;

	private Database db;
	private History history;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		history = new History(db, (ticker, amount) -> ticker.equals("DOGE") ? null : amount + " " + ticker);
	}

	private void assertHistory(String user, String... lines) throws Exception {
		assertEquals(Arrays.asList(lines), history.describe(user, 10));
	}

	@Test
	void showsATipToBothSides() throws Exception {
		db.changeBalance(ALICE, "TRT", 100);
		db.transfer(ALICE, "TRT", MESSAGE + "tip", 30, Arrays.asList(BOB));
		assertHistory(ALICE, "**-30 TRT** tip, " + TIME);
		assertHistory(BOB, "**+30 TRT** tip from <@111>, " + TIME);
	}

	@Test
	void showsATipOnTelegram() throws Exception {
		db.changeBalance("t.111", "TRT", 100);
		db.transfer("t.111", "TRT", "t:-1:1462015105:7:tip", 30, Arrays.asList("t.222"));
		assertHistory("t.222", "**+30 TRT** tip from <@t.111>, " + TIME);
	}

	@Test
	void explainsEveryKindOfTransaction() throws Exception {
		db.book("12345", new Booking(ALICE, "SIGNUM", 50));
		db.book("67890", new Booking(ALICE, "SIGNUM", -20));
		db.book("refund:67890", new Booking(ALICE, "SIGNUM", 20));
		db.book("swap", new Booking(ALICE, "TRT", 7));
		db.book(MESSAGE + "give", new Booking(ALICE, "TRT", 8));
		db.book("discord:9:0:welc", new Booking(ALICE, "TRT", 1));
		db.book(MESSAGE + "rain", new Booking(ALICE, "TRT", -5));
		assertHistory(ALICE,
				"**-5 TRT** rain, " + TIME,
				"**+1 TRT** welcome tip",
				"**+8 TRT** booked by the admin, " + TIME,
				"**+7 TRT** swap",
				"**+20 SIGNUM** withdrawal refunded, `67890`",
				"**-20 SIGNUM** withdrawal, `67890`",
				"**+50 SIGNUM** deposit, `12345`");
	}

	@Test
	void showsOnlyTheLatestOnes() throws Exception {
		for (int i = 1; i <= 12; i++)
			db.book("swap", new Booking(ALICE, "TRT", i));
		assertEquals(Arrays.asList("**+12 TRT** swap", "**+11 TRT** swap"), history.describe(ALICE, 2));
	}

	@Test
	void leavesOutOtherUsersRetiredCoinsAndEmptyEntries() throws Exception {
		db.book("1", new Booking(BOB, "TRT", 5));
		db.book("2", new Booking(ALICE, "DOGE", 5));
		db.book("3", new Booking(ALICE, "TRT", 0));
		assertEquals(Collections.emptyList(), history.describe(ALICE, 10));
	}
}
