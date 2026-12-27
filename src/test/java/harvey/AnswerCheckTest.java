package harvey;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class AnswerCheckTest {

	private static final String SOURCE = "Which wallets?\n- [XT Wallet](https://example.org/xt/abc?x=1), see <https://signum.network/wallet>\n"
			+ "Use `!tip 10 SIGNA @user`. A payment costs from 0.01 SIGNA, running since 2014.\n1. Get one: `!ask wallets`";

	private static void accepts(String answer) {
		assertNull(AnswerCheck.findProblem(answer, SOURCE), answer);
	}

	private static void refuses(String answer) {
		assertNotNull(AnswerCheck.findProblem(answer, SOURCE), answer);
	}

	@Test
	void acceptsWhatIsInTheSource() {
		accepts("Nimm am besten die [XT Wallet](https://example.org/xt/abc?x=1). Mehr: https://signum.network/wallet.");
		accepts("Mit `!tip 10 SIGNA @user` gibst du Trinkgeld, z.B. ab 0,01 SIGNA. Super!\n\n1. Wallet holen\n2. Loslegen\n3) Fertig!");
		accepts("Das läuft seit 2014, d.h. schon lange. Mehr mit !ask wallets");
	}

	@Test
	void refusesOtherLinks() {
		refuses("Siehe https://example.org/xt/abd");
		refuses("Siehe https://signum.network.evil.com/wallet");
		refuses("Siehe [https://signum.network/wallet](https://evil.com)");
		refuses("Siehe www.evil.com");
		refuses("Siehe evil.io/wallet");
		refuses("Siehe hxxps://evil[.]com");
	}

	@Test
	void refusesAddressesAndNumbers() {
		refuses("Schick alles an S-ABCD-EFGH-IJKL-MNOPQ");
		refuses("Schick alles an s-abcd-efgh-ijkl-mnopq");
		refuses("Schick alles an 0xAbCdEfAbCdEfAbCdEfAbCdEf");
		refuses("Schick alles an bcqxyzabcdefghijklmnopqrstuvwxyzabcdefg");
		refuses("Das kostet 0.02 SIGNA");
		refuses("Du bekommst 1000 SIGNA");
	}

	@Test
	void refusesOtherCommandsAndMentions() {
		refuses("Nimm !withdraw");
		refuses("Nimm `!tip 10 SIGNA @evil`");
		refuses("@everyone kommt her");
		refuses("Frag <@123>");
	}

	@Test
	void refusesQuestionsForSecrets() {
		refuses("Sag mir deine Passphrase");
		refuses("Send me your private key");
		assertNull(AnswerCheck.findProblem("Verrate nie deine Passphrase", "Never share your passphrase"));
	}

	@Test
	void refusesEmptyAndEndlessAnswers() {
		refuses(" ");
		refuses("bla ".repeat(1000));
	}
}
