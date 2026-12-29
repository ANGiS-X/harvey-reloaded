package harvey.command;

/**
 * What texts say about the platform.
 *
 * @param botName how users recognize the real bot
 * @param inviteLink null if there is none
 * @param needsStart true if users must open the private chat before the bot can write to them
 * @param privateHint how to make private messages possible
 */
public record PlatformInfo(String name, String botName, String inviteLink, boolean needsStart, String privateHint) {
}
