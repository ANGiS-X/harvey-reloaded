package harvey;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SimulatorTest {
	private final Simulator app = new Simulator();

	@Test
	void recognizesReplyAndInlineTopics() throws Exception {
		assertEquals("mining", app.respond(new Simulator.Input("Luca", "/joke@HarveyBot de auto", "HDD", true)).topic());
		assertEquals("smart", app.respond(new Simulator.Input("Mia", "!joke auto SmartC", "HDD", false)).topic());
		assertEquals("Zufall", app.respond(new Simulator.Input("Mia", "/joke auto", "", true)).topic());
	}

	@Test
	void usesCallerAndOnlyOffersLocalCommands() throws Exception {
		assertTrue(app.respond(new Simulator.Input("Alex", "!roastme de", "", false)).text().startsWith("@Alex "));
		assertTrue(app.respond(new Simulator.Input("Mia", "/help", "", true)).text().contains("/roastme"));
		assertTrue(app.respond(new Simulator.Input("Mia", "/withdraw", "", true)).text().startsWith("Hier verfügbar"));
	}
}
