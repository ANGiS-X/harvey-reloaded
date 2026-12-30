package harvey.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import harvey.Message;
import harvey.command.Command.Help;

class CommandsTest {

	private final List<String> calls = new ArrayList<>();
	private final FakeReply reply = new FakeReply();
	private final Commands commands = new Commands(List.of(
			Command.of(new Help("!tip AMOUNT", "tips"), (request, reply) -> calls.add("tip"), "tip"),
			Command.of(new Help("!bal", "balances"), (request, reply) -> calls.add("bal"), "bal", "balance"),
			Command.of(null, (request, reply) -> calls.add("hidden"), "hidden"),
			Command.forAdmin(new Help("!give", "gives"), (request, reply) -> calls.add("give"), "give")));

	private boolean handle(String text) throws Exception {
		return commands.handle(FakeReply.request(text), reply);
	}

	private static String fields(Message message) {
		return message.fields().stream().map(field -> field.name() + "\n" + field.text()).collect(Collectors.joining("\n"));
	}

	@Test
	void findsACommandByEachName() throws Exception {
		assertTrue(handle("bal") && handle("balance") && handle("BAL") && handle("tip 1"));
		assertEquals(List.of("bal", "bal", "bal", "tip"), calls);
		assertFalse(handle("tipsy"));
		assertEquals(Set.of("tip", "bal", "balance", "hidden", "give", "help"), commands.getNames());
	}

	@Test
	void showsHelpPrivately() throws Exception {
		handle("help");
		assertEquals("💰 Your coins\n**!bal**: balances\n🎁 Share\n**!tip** `AMOUNT`: tips\n🤖 About me\n**!help** `[here]`: this list, with `here` in the channel",
				fields(reply.privately.get(0)));
		assertEquals("<@1> check the DM I just sent you.", reply.text());
	}

	@Test
	void showsHelpInTheRoomIfAsked() throws Exception {
		handle("help here");
		assertEquals("🤖 How can I help you?", reply.here.get(0).title());
		assertEquals(List.of(), reply.privately);
	}

	@Test
	void showsAdminCommandsOnlyToTheAdminInPrivate() throws Exception {
		commands.handle(FakeReply.request("help", true, true, List.of(), List.of()), reply);
		assertTrue(fields(reply.here.get(0)).contains("🔧 Admin\n**!give**: gives"));
		commands.handle(FakeReply.request("help here", false, true, List.of(), List.of()), reply);
		assertFalse(fields(reply.here.get(1)).contains("🔧 Admin\n**!give**: gives"));
	}

	@Test
	void refusesAdminCommandsFromOthersAndInRooms() throws Exception {
		assertTrue(handle("give"));
		commands.handle(FakeReply.privateRequest("give"), reply);
		commands.handle(FakeReply.request("give", false, true, List.of(), List.of()), reply);
		assertEquals(3, reply.here.size());
		assertEquals("<@1> yeah, right", reply.here.get(0).text());
		assertEquals(List.of(), calls);
		commands.handle(FakeReply.request("give", true, true, List.of(), List.of()), reply);
		assertEquals(List.of("give"), calls);
	}

	@Test
	void refusesTwoCommandsWithTheSameName() {
		Command tip = Command.of(null, (request, reply) -> {}, "tip");
		assertThrows(IllegalArgumentException.class, () -> new Commands(List.of(tip, tip)));
	}

	@Test
	void namesEachOperation() {
		assertEquals("discord:9:77:tip", FakeReply.request("tip").operationId("tip"));
	}
}
