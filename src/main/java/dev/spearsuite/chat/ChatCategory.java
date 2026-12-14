package dev.spearsuite.chat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public enum ChatCategory {
	PRIVATE_MESSAGES("Private messages", "(To / From Name) ...", Action.SHOW),

	PARTY_CHAT("Party chat", "Party » Name: ...", Action.SHOW),

	STREAM_ADS("Stream & link ads", "Player chat with a link (twitch, youtube, discord...)", Action.SHOW),

	GG_SPAM("gg / gl / ez", "Player chat that is only gg, gl, ez, wp...", Action.SHOW),

	PLAYER_CHAT("Lobby chat", "Everything else players say in public chat", Action.SHOW),

	SERVER_TIPS("[MMC] tips & store ads", "The [MMC] broadcast lines", Action.SHOW),

	JOIN_BANNER("Join banner", "Links, sale and cosmetics lines sent when you join", Action.SHOW),

	BANS("Ban announcements", "✘ Name was banned by ...", Action.SHOW),

	INVITES("Event invites", "... wants you to play! / is hosting ... (Join)", Action.SHOW),

	TOURNAMENTS("Tournament broadcasts", "Tournament lobby updates and joins", Action.SHOW),

	OTHER_DEATHS("Other players' deaths", "Deaths and kills you weren't part of", Action.SHOW),

	SPECTATORS("Spectator notices", "👁 Name started spectating.", Action.SHOW),

	FRIENDS("Friend joins / leaves", "Friend » Name joined / left.", Action.SHOW),

	COUNTDOWNS("Countdowns", "5... 4... and Respawning in 3...", Action.SHOW),

	WARNINGS("⚠ Warnings", "⚠ You cannot ... (build limits, dropping weapons...)", Action.SHOW);

	public enum Action {
		SHOW("Show"), HIDE_IN_MATCH("Hide in matches"), HIDE("Hide");

		public final String label;

		Action(String label) {
			this.label = label;
		}
	}

	public final String label;
	public final String description;
	public final Action defaultAction;

	ChatCategory(String label, String description, Action defaultAction) {
		this.label = label;
		this.description = description;
		this.defaultAction = defaultAction;
	}

	private static final String NAME = "[A-Za-z0-9_]{1,16}";
	private static final Pattern PRIVATE = Pattern.compile("^\\((?:To|From) " + NAME + "\\) ");
	private static final Pattern PARTY = Pattern.compile("^Party » " + NAME + ": ");

	private static final Pattern PLAYER_LINE = Pattern.compile("^(?:\\[[^\\]\\n]{1,24}\\]\\s*)?(" + NAME + ")(?: [^\\s:]{1,20}){0,2}: (.*)$");
	private static final Pattern LINK = Pattern.compile("(?i)https?://|www\\.|\\b(?:twitch\\.tv|youtube\\.com|youtu\\.be|kick\\.com|tiktok\\.com|discord\\.gg)\\b");
	private static final Pattern GG = Pattern.compile("(?i)^(?:g+|g+s|gg+s*|ggwp|gl+|glhf|gf|wp|e+z+|ez+|gg ?ez|gg ?wp|gg ?gl|gl ?hf)[\\s!.?\\\\]*$");
	private static final Pattern TIPS = Pattern.compile("^\\[MMC\\] ");
	private static final Pattern BANNER = Pattern.compile(
			"^\\{\\{.*\\}\\}$|\\(CLICK HERE\\)$|LIMITED TIME$|^\\d+% OFF$|^NEW Cosmetics!$|^Projectile Trails,$|^Kill Effects & More!$"
					+ "|^/cosmetics$|^Minemen Club$|^● (?:Website|Store|Discord|Twitter|Rules): ");
	private static final Pattern BAN = Pattern.compile("^✘ \\S+ was banned by ");
	private static final Pattern INVITE = Pattern.compile("» " + NAME + " wants you to play! \\(Join\\)$|^" + NAME + " is hosting .+\\(Join\\)$");
	private static final Pattern TOURNAMENT = Pattern.compile("^Tournament\\n|joined the tournament\\. \\(\\d+/\\d+\\)$");
	private static final Pattern DIED = Pattern.compile("^(" + NAME + ") died!$");
	private static final Pattern KILLED = Pattern.compile("^(" + NAME + ") was killed by (" + NAME + ")!$");
	private static final Pattern SPECTATOR = Pattern.compile("^👁 " + NAME + " (?:started|stopped) spectating\\.$");
	private static final Pattern FRIEND = Pattern.compile("^Friend » ");
	private static final Pattern COUNTDOWN = Pattern.compile("^\\d{1,2}\\.\\.\\.$|^Respawning in \\d+\\.\\.\\.$");
	private static final Pattern WARNING = Pattern.compile("^⚠ ");

	public static ChatCategory classify(String text, String self) {
		if (PRIVATE.matcher(text).find()) {
			return PRIVATE_MESSAGES;
		}
		if (PARTY.matcher(text).find()) {
			return PARTY_CHAT;
		}
		if (TIPS.matcher(text).find()) {
			return SERVER_TIPS;
		}
		if (text.indexOf('\n') < 0) {
			Matcher m = PLAYER_LINE.matcher(text);
			if (m.matches()) {
				String said = m.group(2).strip();
				if (LINK.matcher(said).find()) {
					return STREAM_ADS;
				}
				return GG.matcher(said).matches() ? GG_SPAM : PLAYER_CHAT;
			}
		}
		if (BANNER.matcher(text).find()) {
			return JOIN_BANNER;
		}
		if (BAN.matcher(text).find()) {
			return BANS;
		}
		if (INVITE.matcher(text).find()) {
			return INVITES;
		}
		if (TOURNAMENT.matcher(text).find()) {
			return TOURNAMENTS;
		}
		Matcher m = DIED.matcher(text);
		if (m.matches()) {
			return m.group(1).equalsIgnoreCase(self) ? null : OTHER_DEATHS;
		}
		m = KILLED.matcher(text);
		if (m.matches()) {
			return m.group(1).equalsIgnoreCase(self) || m.group(2).equalsIgnoreCase(self) ? null : OTHER_DEATHS;
		}
		if (SPECTATOR.matcher(text).find()) {
			return SPECTATORS;
		}
		if (FRIEND.matcher(text).find()) {
			return FRIENDS;
		}
		if (COUNTDOWN.matcher(text).find()) {
			return COUNTDOWNS;
		}
		if (WARNING.matcher(text).find()) {
			return WARNINGS;
		}
		return null;
	}
}
