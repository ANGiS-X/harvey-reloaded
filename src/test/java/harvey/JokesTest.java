package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class JokesTest {

	private final Jokes jokes = new Jokes(new Random(1));

	@Test
	void supportsTopicsInEveryLanguage() {
		for(String language : Jokes.LANGUAGES) {
			for(String topic : List.of("mining", "trading", "smart", "blockchain", "harvey", "insider"))
				assertTrue(jokes.getAll(language).contains(jokes.choose(List.of(language, topic), "")), topic);
			String community = jokes.choose(List.of(language, "roast"), "");
			String personal = jokes.roastMe(List.of(language));
			assertTrue(!community.isBlank() && !personal.isBlank() && !community.equals(personal));
			assertTrue(!jokes.getAll(language).contains(personal));
		}
		assertTrue(jokes.roastMe(List.of("@Peter")).contains("without a target"));
		assertTrue(jokes.roastMe(List.of("de", "<@123>")).contains("without a target"));
		assertTrue(jokes.choose(List.of("roast", "@Peter"), "").equals(Jokes.HELP));
		assertEquals(Jokes.HELP, jokes.choose(List.of("roastme"), ""));
		assertEquals(Jokes.HELP, jokes.choose(List.of("de", "roastme"), ""));
		assertEquals(jokes.roastMe(List.of("@Peter")), jokes.roastMe("room", List.of("@Peter"), "@Mia"));
	}

	@Test
	void recognizesEveryLanguageRegardlessOfOutputLanguage() {
		List<String> examples = List.of("New hard drives", "Neue Festplatten", "Necesito más discos duros.",
				"Je viens d’acheter un disque dur.", "मुझे हार्ड डिस्क चाहिए", "Saya menambang",
				"Due dischi rigidi", "ハードディスクを買った", "채굴을 시작했어요", "Nieuwe harde schijven",
				"Dwa dyski twarde", "Mais discos rígidos", "Două discuri dure", "Купил жёсткие диски",
				"Yeni sabit disk", "Нові жорсткі диски", "Cần thêm ổ cứng", "又買咗隻硬碟", "刚买了新硬盘");
		assertEquals(Jokes.LANGUAGES.size(), examples.size());
		for(String text : examples)
			assertEquals("mining", jokes.classify(text), text);
		assertEquals(new Jokes(new Random(1)).choose(List.of("de", "mining"), ""),
				jokes.choose(List.of("de", "auto"), examples.get(2)));
	}

	@Test
	void matchesPhrasesAndKeepsExistingBoundaries() {
		assertEquals("smart", jokes.classify("智能合约怎么调试？"));
		assertEquals("smart", jokes.classify("ＳＣを作る"));
		assertEquals("trading", jokes.classify("FİYAT"));
		assertEquals("blockchain", jokes.classify("chuỗi   khối"));
		assertEquals("harvey", jokes.classify("¿Cómo retirar una propina?"));
		assertEquals("insider", jokes.classify("communauté Signum"));
		assertEquals("roast", jokes.classify("窒吓我哋"));
		assertEquals("mining", jokes.classify("PoC+"));
		assertEquals("", jokes.classify("discography discord sc123"));
		assertEquals("mining", jokes.classify("HDD preço preço"));
	}

	@Test
	void autoUsesWholeWordsAndPrefersExplicitContext() {
		assertEquals("smart", jokes.classify("SIGNA Smart Contract"));
		assertEquals("smart", jokes.classify("price smart contract"));
		assertEquals("blockchain", jokes.classify("SIGNA Blockchain"));
		assertEquals("blockchain", jokes.classify("SIGNA Transaktion"));
		assertEquals("harvey", jokes.classify("Harvey verteilt SIGNA"));
		assertEquals("trading", jokes.classify("SIGNA"));
		assertEquals("mining", jokes.classify("10TB"));
		assertEquals("mining", jokes.classify("Just bought two 18TB drives"));
		for(String text : List.of("2x18TB", "2X18tb+", "18TB+", "2×18TB", "4x1PB+ drives", "18 TB+"))
			assertEquals("mining", jokes.classify(text), text);
		assertEquals("", jokes.classify("abc2x18TB 18TB+code 2x18TBx"));
		assertEquals("mining", jokes.classify("1.5PB"));
		assertEquals("", jokes.classify("abc10TB 20TBx"));
		assertEquals("mining", jokes.classify("Harvey, HDD pool PoC+"));
		assertEquals("smart", jokes.classify("Wie läuft der SC?"));
		assertEquals("smart", jokes.classify("sc"));
		assertEquals("", jokes.classify("Discord"));
		assertEquals("", jokes.classify("tiptop downtime"));
		assertEquals(new Jokes(new Random(1)).choose(List.of("de", "smart"), ""),
				jokes.choose(List.of("de", "auto"), "SmartC compiler"));
		assertEquals("insider", jokes.classify("Burstcoin"));
		assertEquals(new Jokes(new Random(2)).choose(List.of("roast"), ""),
				new Jokes(new Random(2)).choose(List.of("auto", "roast"), "HDD"));
	}

	@Test
	void everyLanguageHasAllJokes() throws IOException {
		Pattern cyrillic = Pattern.compile("\\p{IsCyrillic}");
		Pattern devanagari = Pattern.compile("\\p{IsDevanagari}");
		Pattern mixedHindiWord = Pattern.compile("\\p{IsDevanagari}[a-zA-Z]|[a-zA-Z]\\p{IsDevanagari}");
		List<String> sections = List.of("[mining]", "[trading]", "[smart]", "[blockchain]", "[harvey]",
				"[insider]", "[roast]", "[roastme]");
		List<Integer> counts = List.of(55, 28, 24, 120, 24, 20, 39, 57);
		for (String language : Jokes.LANGUAGES) {
			try(var input = Jokes.class.getResourceAsStream("/jokes/" + language + ".txt")) {
				List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines()
						.filter(line -> !line.isBlank()).toList();
				int index = 0;
				Set<String> seen = new HashSet<>();
				for(int i = 0; i < sections.size(); i++) {
					assertEquals(sections.get(i), lines.get(index++), language);
					for(int n = 0; n < counts.get(i); n++) {
						String joke = lines.get(index++);
						if(!language.equals("ru") && !language.equals("uk"))
							assertTrue(!cyrillic.matcher(joke).find(), language + " unexpected Cyrillic: " + joke);
						if(language.equals("hi")) {
							assertTrue(devanagari.matcher(joke).find(), "Missing Devanagari: " + joke);
							assertTrue(!mixedHindiWord.matcher(joke).find(), "Mixed scripts within a word: " + joke);
						}
						assertTrue(seen.add(joke.strip()), language + " duplicate: " + joke);
						assertTrue(joke.length() < 500 && !joke.startsWith("["), joke);
					}
					if(sections.get(i).equals("[insider]"))
						assertEquals(seen, new HashSet<>(jokes.getAll(language)), language);
				}
				assertEquals(lines.size(), index, language);
				assertEquals(367, seen.size(), language);
			}
		}
	}

	@Test
	void explorerJokeKeepsTheRecipientInEveryLanguage() {
		List<String> english = jokes.getAll("en");
		String original = english.stream().filter(line -> line.contains("S-XXXX")).findFirst().orElseThrow();
		int index = english.indexOf(original);
		for(String language : Jokes.LANGUAGES)
			assertTrue(jokes.getAll(language).get(index).contains("S-XXXX"), language);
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
		assertTrue(jokes.getAll("de").contains(jokes.tell("de")));
		assertTrue(jokes.getAll("yue").contains(jokes.tell("Kantonese")));
	}

	@Test
	void isEnglishIfTheLanguageIsUnknown() {
		assertTrue(jokes.getAll("en").contains(jokes.tell("")));
		assertTrue(jokes.getAll("en").contains(jokes.tell("tlh")));
		assertTrue(jokes.getAll("en").contains(jokes.tell("../faq")));
	}

	@Test
	void drawsDifferentJokes() {
		Set<String> drawn = new HashSet<>();
		for (int i = 0; i < 31; i++)
			drawn.add(jokes.tell(""));
		assertEquals(31, drawn.size());
	}

	@Test
	void sharesHistoryAcrossCommandsAndLanguagesButNotRooms() {
		Jokes fixed = new Jokes(new Random() {
			@Override public int nextInt(int bound) { return 0; }
		});
		assertEquals(fixed.getAll("en").get(0), fixed.choose("a", List.of(), ""));
		assertEquals(fixed.getAll("de").get(1), fixed.choose("a", List.of("de", "auto"), "HDD"));
		assertEquals(fixed.getAll("en").get(2), fixed.choose("a", List.of("mining"), ""));
		assertEquals(fixed.getAll("en").get(0), fixed.choose("b", List.of("mining"), ""));
	}

	@Test
	void rotatesSmallTopicsAndProtectsPersonalRoasts() {
		List<String> topic = List.of("de", "insider");
		String first = jokes.choose(topic, "");
		Set<String> seen = new HashSet<>(Set.of(first));
		for(int i = 1; i < 20; i++)
			assertTrue(seen.add(jokes.choose(topic, "")));
		assertEquals(first, jokes.choose(topic, ""));
		for(int i = 0; i < 31; i++)
			assertTrue(seen.add(jokes.roastMe(List.of("de"))));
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
