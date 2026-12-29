package harvey.chain;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.codec.binary.Hex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.Database;
import harvey.Database.Booking;
import harvey.Database.Withdrawal;
import harvey.Message;
import harvey.Messenger;
import signumj.entity.SignumID;
import signumj.entity.response.http.BRSError;
import signumj.service.NodeService;

/**
 * Pays out withdrawals so that a failure can neither lose nor double a payment.
 *
 * The signed transaction is stored together with the balance changes before it is
 * sent. If sending fails, the very same transaction is sent again, which cannot
 * pay twice. It is refunded only after it expired, when no block can include it
 * anymore, and only if the nodes do not know it.
 */
class SignumWithdrawals {

	/** Minutes a transaction stays valid; also how long a refund takes at least */
	static final int DEADLINE_MINUTES = 240;
	/** Extra time on the chain after the expiration, in case blocks are reorganized */
	static final long REFUND_MARGIN_SECONDS = 60 * 60;
	/** Confirmations after which we stop watching a transaction */
	static final int FINAL_CONFIRMATIONS = 10;
	/** Minutes after which a withdrawal should normally be final */
	static final int DELAYED_MINUTES = 90;

	private static final int UNKNOWN = -1;
	private static final int SIGNATURE_OFFSET = 96;
	private static final int SIGNATURE_LENGTH = 64;

	private static final Logger log = LoggerFactory.getLogger(SignumWithdrawals.class);

	interface Node {
		void broadcast(byte[] signedTx) throws Exception;

		/** @return -1 only if the node positively does not know the transaction */
		int getConfirmations(String txid) throws Exception;

		/** @return Signum time of the latest block */
		long getChainTime() throws Exception;
	}

	private final Database db;
	private final String chain;
	private final List<Node> nodes;
	private final Messenger messenger;

	SignumWithdrawals(Database db, String chain, List<Node> nodes, Messenger messenger) {
		this.db = db;
		this.chain = chain;
		this.nodes = nodes;
		this.messenger = messenger;
	}

	/** Every node is asked on its own, so that its answers belong to the same view of the chain. */
	static List<Node> connect(String[] urls) {
		List<Node> nodes = new ArrayList<>();
		for (String url : urls) {
			nodes.add(new RemoteNode(NodeService.getInstance(url)));
		}
		return nodes;
	}

	/**
	 * Books and sends a withdrawal.
	 *
	 * @throws Exception if nothing was booked and nothing was sent
	 */
	void start(String user, byte[] signedTx, List<Booking> bookings) throws Exception {
		String txid = getTransactionId(signedTx);
		db.startWithdrawal(chain, user, txid, Hex.encodeHexString(signedTx), getExpiration(signedTx), bookings);

		// from here on the withdrawal is stored and must not be reported as failed
		if(broadcast(txid, signedTx)) {
			messenger.send(user, Message.of("Withdraw has been broadcast!",
					"Transaction ID of your withdrawal:\n`" + txid + "`")
					.withFooter("Check your balance with the !bal command."));
		}
		else {
			messenger.send(user, Message.of("Withdraw is being processed",
					"The network did not accept your withdrawal yet, I will keep trying."
					+ " Transaction ID:\n`" + txid + "`")
					.withFooter("If it does not go through within a few hours you get an automatic refund."));
		}
	}

	/**
	 * Sends a deposit back, at most once.
	 *
	 * @throws Exception if nothing was sent
	 */
	void startRefund(String name, String ticker, String depositId, byte[] signedTx) throws Exception {
		String txid = getTransactionId(signedTx);
		db.startRefund(chain, name, txid, Hex.encodeHexString(signedTx), getExpiration(signedTx), ticker, depositId);
		broadcast(txid, signedTx);
	}

	/** Follows up on all withdrawals that are not final yet. To be called regularly. */
	void process() {
		List<Withdrawal> open;
		try {
			open = db.getOpenWithdrawals(chain);
		}
		catch (Exception e) {
			log.error("could not read the open withdrawals", e);
			return;
		}
		for (Withdrawal withdrawal : open) {
			try {
				process(withdrawal);
			}
			catch (Exception e) {
				log.error("could not process withdrawal " + withdrawal.txid, e);
			}
		}
	}

	/** @param now current Signum time */
	int countDelayed(long now) throws Exception {
		int delayed = 0;
		for (Withdrawal withdrawal : db.getOpenWithdrawals(chain)) {
			long started = withdrawal.expires - DEADLINE_MINUTES * 60;
			if(now - started > DELAYED_MINUTES * 60)
				delayed++;
		}
		return delayed;
	}

	private void process(Withdrawal withdrawal) throws Exception {
		boolean known = false;
		int gone = 0;
		int answers = 0;

		for (Node node : nodes) {
			try {
				// the time first: the transaction cannot show up later if this was past its expiration
				long chainTime = node.getChainTime();
				int confirmations = node.getConfirmations(withdrawal.txid);
				answers++;
				if(confirmations >= FINAL_CONFIRMATIONS) {
					db.confirmWithdrawal(withdrawal.txid);
					log.info("withdrawal {} is final", withdrawal.txid);
					return;
				}
				if(confirmations != UNKNOWN)
					known = true;
				else if(chainTime > withdrawal.expires + REFUND_MARGIN_SECONDS)
					gone++;
			}
			catch (Exception e) {
				log.warn("node could not be asked about withdrawal {}: {}", withdrawal.txid, e.getMessage());
			}
		}

		if(known)
			return;

		// all nodes that answered have to agree
		if(answers > 0 && gone == answers) {
			if(db.refundWithdrawal(withdrawal.txid)) {
				log.warn("withdrawal {} of user {} expired and was refunded", withdrawal.txid, withdrawal.user);
				messenger.send(withdrawal.user, Message.of("Withdraw refunded",
						"The network did not accept your withdrawal, so I put the amount back into your balance."
						+ " Transaction ID:\n`" + withdrawal.txid + "`")
						.withFooter("Check your balance with the !bal command."));
			}
			return;
		}
		broadcast(withdrawal.txid, Hex.decodeHex(withdrawal.signedTx.toCharArray()));
	}

	private boolean broadcast(String txid, byte[] signedTx) {
		for (Node node : nodes) {
			try {
				node.broadcast(signedTx);
				log.info("withdrawal {} broadcast", txid);
				return true;
			}
			catch (Exception e) {
				log.warn("withdrawal {} not accepted by a node: {}", txid, e.getMessage());
			}
		}
		return false;
	}

	/** Same calculation as in the Signum node, works before the transaction is sent. */
	static String getTransactionId(byte[] signedTx) throws Exception {
		MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
		sha256.update(signedTx, SIGNATURE_OFFSET, SIGNATURE_LENGTH);
		byte[] signatureHash = sha256.digest();

		sha256.update(signedTx, 0, SIGNATURE_OFFSET);
		sha256.update(new byte[SIGNATURE_LENGTH]);
		int rest = SIGNATURE_OFFSET + SIGNATURE_LENGTH;
		sha256.update(signedTx, rest, signedTx.length - rest);
		byte[] fullHash = sha256.digest(signatureHash);

		return Long.toUnsignedString(ByteBuffer.wrap(fullHash).order(ByteOrder.LITTLE_ENDIAN).getLong());
	}

	/** @return Signum time after which no block can include the transaction */
	static long getExpiration(byte[] signedTx) {
		ByteBuffer buffer = ByteBuffer.wrap(signedTx).order(ByteOrder.LITTLE_ENDIAN);
		long timestamp = Integer.toUnsignedLong(buffer.getInt(2));
		return timestamp + Short.toUnsignedLong(buffer.getShort(6)) * 60;
	}

	private static class RemoteNode implements Node {

		private static final int ERROR_UNKNOWN_OBJECT = 5;

		private final NodeService service;

		RemoteNode(NodeService service) {
			this.service = service;
		}

		@Override
		public void broadcast(byte[] signedTx) {
			service.broadcastTransaction(signedTx).blockingGet();
		}

		@Override
		public int getConfirmations(String txid) throws Exception {
			try {
				return service.getTransaction(SignumID.fromLong(txid)).blockingGet().getConfirmations();
			}
			catch (RuntimeException e) {
				if(e.getCause() instanceof BRSError && ((BRSError) e.getCause()).getCode() == ERROR_UNKNOWN_OBJECT)
					return UNKNOWN;
				throw e;
			}
		}

		@Override
		public long getChainTime() {
			return service.getBlocks(0, 0).blockingGet()[0].getTimestamp().getTimestamp();
		}
	}
}
