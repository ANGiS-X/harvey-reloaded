package harvey;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Jokes about Signum. There is a file for each language in the folder jokes of the resources,
 * with a joke in each line. The same line of every file is the same joke.
 */
class Jokes {

	static final String DEFAULT_LANGUAGE = "en";
	static final List<String> LANGUAGES = List.of("en", "de", "es", "fr", "hi", "id", "it", "ja", "ko", "nl", "pl", "pt", "ro",
			"ru", "tr", "uk", "vi", "yue", "zh");

	/** What people may write instead of the language tag */
	private static final Map<String, String> ALIASES = Map.of("cantonese", "yue", "kantonese", "yue", "kantonesisch", "yue",
			"zh-hk", "yue", "zh-yue", "yue", "ua", "uk", "jp", "ja", "kr", "ko", "cn", "zh", "br", "pt");

	private final Map<String, List<String>> jokes = new HashMap<>();
	private final RandomGenerator random;

	Jokes(RandomGenerator random) {
		this.random = random;
		for (String language : LANGUAGES)
			jokes.put(language, load(language));
	}

	private static List<String> load(String language) {
		String file = "/jokes/" + language + ".txt";
		try (InputStream input = Jokes.class.getResourceAsStream(file)) {
			if(input == null)
				throw new IllegalStateException(file + " is missing");
			return new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.isBlank()).toList();
		}
		catch (IOException e) {
			throw new IllegalStateException("could not read " + file, e);
		}
	}

	/** @return the language of a tag like "de", "pt-BR" or "Cantonese", English if it is unknown */
	static String getLanguage(String tag) {
		String language = tag.toLowerCase(Locale.ROOT).replace('_', '-');
		language = ALIASES.getOrDefault(language, language);
		if(!LANGUAGES.contains(language)) {
			language = language.split("-", 2)[0];
			language = ALIASES.getOrDefault(language, language);
		}
		return LANGUAGES.contains(language) ? language : DEFAULT_LANGUAGE;
	}

	List<String> getAll(String language) {
		return jokes.get(language);
	}

	/** @param command like "!joke" or "!joke de" */
	String answer(String command) {
		String[] args = command.trim().split("\\s+");
		List<String> list = getAll(args.length > 1 ? getLanguage(args[1]) : DEFAULT_LANGUAGE);
		return list.get(random.nextInt(list.size()));
	}
}
