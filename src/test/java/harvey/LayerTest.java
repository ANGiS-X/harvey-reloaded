package harvey;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** Rules, commands and active chains must work for every platform. */
class LayerTest {

	private static final Path SOURCES = Path.of("src/main/java/harvey");
	private static final String[] CORE = { "Database", "Message", "Messenger", "MessageRouter", "chain/SignumChain",
			"chain/SignumTestnetChain", "chain/SignumTokenChain", "chain/SignumWithdrawals" };

	@Test
	void coreKnowsNoPlatform() throws Exception {
		List<Path> files = new ArrayList<>();
		for (String name : CORE)
			files.add(SOURCES.resolve(name + ".java"));
		for (String folder : new String[] { "service", "command" }) {
			if(!Files.exists(SOURCES.resolve(folder)))
				continue;
			try (Stream<Path> found = Files.walk(SOURCES.resolve(folder))) {
				found.filter(file -> file.toString().endsWith(".java")).forEach(files::add);
			}
		}
		for (Path file : files) {
			String source = Files.readString(file);
			for (String platform : new String[] { "net.dv8tion", "org.telegram", "harvey.discord", "harvey.telegram" })
				assertFalse(source.contains(platform), file + " uses " + platform);
		}
	}
}
