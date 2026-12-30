package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

class JokesTest {

	private final Jokes jokes = new Jokes(new Random(1));

	@Test
	void everyLanguageHasAllJokes() {
		for (String language : Jokes.LANGUAGES) {
			List<String> list = jokes.getAll(language);
			assertEquals(200, list.size(), language);
			assertEquals(200, new HashSet<>(list).size(), language + " has the same joke twice");
			// the limit of a message on Discord is 2000
			for (String joke : list)
				assertTrue(joke.length() < 500, joke);
		}
	}

	@Test
	void languagesAreTranslated() {
		Set<String> english = new HashSet<>(jokes.getAll("en"));
		for (String language : Jokes.LANGUAGES) {
			if(!language.equals("en"))
				assertTrue(jokes.getAll(language).stream().noneMatch(english::contains), language);
		}
	}

	@Test
	void tellsAJokeInTheLanguage() {
		assertTrue(jokes.getAll("de").contains(jokes.answer("!joke de")));
		assertTrue(jokes.getAll("yue").contains(jokes.answer("!joke  Kantonese")));
	}

	@Test
	void isEnglishWithoutOrWithAnUnknownLanguage() {
		assertTrue(jokes.getAll("en").contains(jokes.answer("!joke")));
		assertTrue(jokes.getAll("en").contains(jokes.answer("!joke tlh")));
		assertTrue(jokes.getAll("en").contains(jokes.answer("!joke ../faq")));
	}

	@Test
	void drawsDifferentJokes() {
		Set<String> drawn = new HashSet<>();
		for (int i = 0; i < 50; i++)
			drawn.add(jokes.answer("!joke"));
		assertTrue(drawn.size() > 30, "only " + drawn.size());
	}

	@Test
	void understandsTags() {
		assertEquals("de", Jokes.getLanguage("DE"));
		assertEquals("pt", Jokes.getLanguage("pt-BR"));
		assertEquals("pt", Jokes.getLanguage("pt_br"));
		assertEquals("uk", Jokes.getLanguage("ua"));
		assertEquals("yue", Jokes.getLanguage("cantonese"));
		assertEquals("yue", Jokes.getLanguage("zh-HK"));
		assertEquals("zh", Jokes.getLanguage("zh-CN"));
		assertEquals("en", Jokes.getLanguage("-"));
		assertEquals("en", Jokes.getLanguage("xx"));
	}
}
