package harvey.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database;
import harvey.Drop;
import harvey.FakeChain;
import harvey.Message;
import harvey.service.TippingService;
import harvey.service.WalletService;

class DropsTest {

	private static final String DISCORD_ID = "175928847299117063";

	private static class Board implements DropBoard {
		CompletableFuture<String> shown = CompletableFuture.completedFuture("m1");
		final List<Drop> updates = new ArrayList<>();

		@Override
		public CompletableFuture<String> show(Drop drop, Message message) {
			return shown;
		}

		@Override
		public void update(Drop drop, Message message) {
			updates.add(drop);
		}
	}

	@TempDir
	Path dir;

	private final Board discord = new Board();
	private final Board telegram = new Board();
	private long now = 1000;
	private Database db;
	private FakeChain trt;
	private Drops drops;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.changeBalance("1", "TRT", 100);
		trt = new FakeChain(db, "TRT");
		drops = new Drops(new TippingService(db, trt, "9", 0), new WalletService(db, Map.of("TRT", trt), 5), () -> now);
		drops.addBoard("", discord);
		drops.addBoard("t:", telegram);
	}

	private void start(String id) throws Exception {
		assertEquals(TippingService.Status.BOOKED, drops.start(id, "op:" + id, "9", "1", trt, 40, 2).status());
	}

	@Test
	void returnsTheCoinsIfItCannotBeShown() throws Exception {
		discord.shown = CompletableFuture.failedFuture(new IllegalStateException("not allowed"));
		start(DISCORD_ID);
		assertEquals(100, db.getBalance("1", "TRT"));
	}

	@Test
	void answersEachClick() throws Exception {
		start(DISCORD_ID);
		assertEquals("This is your own drop, leave it for the others.", drops.click(DISCORD_ID, "1", "m1"));
		assertEquals("You got **20 TRT**! Check it with !bal, or tip someone.", drops.click(DISCORD_ID, "2", "m1"));
		assertEquals("You already got your share of this drop.", drops.click(DISCORD_ID, "2", "m1"));
		assertEquals(1, discord.updates.size());
		drops.click(DISCORD_ID, "3", "m1");
		assertEquals("Too late, this drop is over.", drops.click(DISCORD_ID, "4", "m1"));
		assertEquals("Too late, this drop is over.", drops.click("unknown", "4", "m1"));
	}

	@Test
	void learnsTheMessageFromAnEarlyClick() throws Exception {
		discord.shown = new CompletableFuture<>();
		start(DISCORD_ID);
		drops.click(DISCORD_ID, "2", "m7");
		assertEquals("m7", db.getDrop(DISCORD_ID).message());
	}

	@Test
	void updatesTheBoardOfThePlatform() throws Exception {
		start(DISCORD_ID);
		start("t:1:2");
		now += TippingService.DROP_MILLIS;
		drops.closeExpired();
		assertEquals(List.of(DISCORD_ID), discord.updates.stream().map(Drop::id).toList());
		assertEquals(List.of("t:1:2"), telegram.updates.stream().map(Drop::id).toList());
		assertEquals(100, db.getBalance("1", "TRT"));
	}
}
