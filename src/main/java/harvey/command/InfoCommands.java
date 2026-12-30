package harvey.command;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.AskLimit;
import harvey.Chain;
import harvey.Faq;
import harvey.Jokes;
import harvey.Message;
import harvey.chain.StakingInfo;
import harvey.chain.SwapInfo;
import harvey.command.Command.Help;
import harvey.service.WalletService;

/** Commands that only show something, and nothing about the user. */
public class InfoCommands {

	private static final Logger log = LoggerFactory.getLogger(InfoCommands.class);

	/**
	 * @param rater understands free questions, null if it is not configured
	 * @param writer writes the answers, null if it is not configured
	 */
	public static List<Command> create(PlatformInfo platform, WalletService wallet, SwapInfo swap, StakingInfo staking,
			Faq faq, Faq.Rater rater, Faq.Writer writer, AskLimit askLimit, Jokes jokes) {
		List<Command> commands = new ArrayList<>(List.of(
				Command.of(new Help("!ask [QUESTION]", "ask me anything about Signum and Harvey, in your own words", false),
						(request, reply) -> ask(request, reply, faq, rater, writer, askLimit), "ask"),
				Command.of(new Help("!joke [LANGUAGE]", "tells a joke about Signum, also in other languages: "
						+ String.join(", ", Jokes.LANGUAGES), false),
						(request, reply) -> reply.here(Message.text(jokes.tell(request.args().isEmpty() ? "" : request.args().get(0)))),
						"joke"),
				Command.of(new Help("!swap", "token prices, and where to swap", true),
						(request, reply) -> show(request, reply, "Token prices", swap::answer), "swap"),
				Command.of(new Help("!staking [AMOUNT] [TICKER]", "what staking tokens brings", true),
						(request, reply) -> show(request, reply, "Staking", staking::answer), "staking"),
				Command.of(new Help("!fees", "displays the withdraw fees", true),
						(request, reply) -> showFees(request, reply, wallet), "fees"),
				Command.of(new Help("!terms", "my terms and conditions", true),
						(request, reply) -> reply.here(getTerms(platform, rater != null)), "terms")));
		if(platform.inviteLink() != null)
			commands.add(Command.of(new Help("!invite", "check how to invite me to your server", true),
					(request, reply) -> reply.here(Message.of("Invite me to your server",
							"[Click or tap here](" + platform.inviteLink() + "). If that doesn't work, please try this instead: "
							+ platform.inviteLink()).withFooter("You need to be a server administrator to add me.")), "invite"));
		return commands;
	}

	/** @param answer gets the command split at spaces, like !swap 10 TRT */
	private static void show(Request request, Reply reply, String title, Function<String[], String> answer) {
		List<String> words = new ArrayList<>(List.of("!" + request.command()));
		words.addAll(request.args());
		reply.here(Message.of(title, answer.apply(words.toArray(new String[0]))));
	}

	private static void showFees(Request request, Reply reply, WalletService wallet) {
		Message message = Message.of("Fees", request.mention() + " there is a " + wallet.getWithdrawFeePercent()
				+ "% withdrawal fee plus network (gas) fees as follows");
		for (Chain chain : wallet.getChains())
			message = message.withField(chain.getTickerDisplay(), chain.getFeeText(), false);
		reply.here(message.withFooter("Above fees apply on withdraws, all other operations are feeless."));
	}

	private static Message getTerms(PlatformInfo platform, boolean usesAi) {
		return Message.of("My terms and conditions",
				"All operations I provide are **for fun only**."
				+ " Your balance is meant to be actively used for sending and"
				+ " receiving tips and not for long term storage of coins."
				+ " Consider adding Two-Factor authentication for your " + platform.name() + " account"
				+ " to be extra safe."
				+ " All operations are final and cannot be reverted."
				+ " Be **extra careful with impersonators asking for a deposit**."
				+ (usesAi ? " Your questions to `!ask` are sent to Cloudflare to find and write the answer, without your name." : "")
				+ " I never send you a deposit message if you don't ask."
				+ " Always check my nick "
				+ "(" + platform.botName() + ")"
				+ " and my BOT badge.")
				.withFooter("Only keep here a balance that will not hurt you in case"
						+ " there is a hack or any other catastrophic event."
						+ " I might not be able to refund you in case something goes terribly wrong.");
	}

	private static void ask(Request request, Reply reply, Faq faq, Faq.Rater rater, Faq.Writer writer, AskLimit askLimit) {
		String question = Faq.withoutMentions(request.rawText()).trim();
		AskLimit.Result limit = rater != null && faq.isFreeQuestion(question)
				? askLimit.use(request.user()) : new AskLimit.Result(false, null);
		if(limit.allowed())
			reply.typing();
		faq.reply(question, limit.allowed() ? rater : null, writer).thenAccept(answer -> {
			if(!question.isEmpty() && answer.topic() == null)
				log.info("no clear FAQ answer for: {}", question.replaceAll("\\s+", " "));
			Message message = Message.of("Questions and answers", answer.text());
			if(limit.note() != null)
				message = message.withField("Daily limit", limit.note(), false);
			if(answer.generated())
				message = message.withFooter("Written by AI, the original is in !ask " + answer.topic());
			reply.here(message);
		}).exceptionally(e -> {
			log.error("!ask failed", e);
			return null;
		});
	}
}
