package vn.dungdebilua.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.CorrectDecision;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.DayScenario.VerificationPath;
import vn.dungdebilua.scenario.DayScenario.VerificationWay;

/**
 * Đường tối ưu của một tình huống, tính riêng cho từng ván: cách kiểm chứng rẻ nhất còn cho kết luận hôm đó, cộng
 * quyết định đúng. Chỉ dùng cho biên bản, vì nó cho biết cách nào mở và bản nào đang chạy.
 *
 * <p>
 * Số phút lấy từ {@link TimeRules}, tính như thể người chơi đang ở phòng: tra cứu, gọi, hỏi Phúc theo giá công cụ;
 * đọc vật thể hay gặp người thì cộng thời gian đi tới nơi đó; hỏi một điều Khang tự biết thì tốn đúng một tin nhắn.
 */
public final class OptimalPath {

	/** @param verification null khi không có cách nào cho kết luận (không xảy ra với kịch bản hợp lệ) */
	public record Result(String verification, int minutes, String decision) {
	}

	private OptimalPath() {
	}

	public static Result compute(DayScenario scenario, ConversationSetup setup, TimeRules rules, String home) {
		Conversation conversation = setup.definition();
		RoleProfile profile = setup.profile();
		List<Candidate> candidates = setup.scam() ? scamCandidates(scenario, setup, rules, home)
				: realCandidates(scenario, setup, rules, home);
		Candidate best = candidates.stream()
				.min((a, b) -> a.conditional != b.conditional ? Boolean.compare(a.conditional, b.conditional)
						: Integer.compare(a.minutes, b.minutes))
				.orElse(null);
		String decision = decision(profile);
		if (best == null) {
			return conversation.scored() ? new Result(null, 0, decision) : null;
		}
		return new Result(best.description, best.minutes, decision);
	}

	/** Bản thật: mọi cách đang mở đều cho kết luận, vì người thật nói đúng sự thật. */
	private static List<Candidate> realCandidates(DayScenario scenario, ConversationSetup setup, TimeRules rules,
			String home) {
		Conversation conversation = setup.definition();
		List<Candidate> list = new ArrayList<>();
		if (conversation.verificationWays() == null) {
			return list;
		}
		for (VerificationWay way : conversation.verificationWays()) {
			if (setup.openWays().contains(way.code())) {
				list.add(new Candidate(way.description(), minutes(scenario, way, rules, home),
						OpenWays.conditional(conversation, way)));
			}
		}
		return list;
	}

	/**
	 * Bản lừa: chỉ các đường còn mở (VerificationChecker) mới vạch được kẻ lừa. Đường hỏi một điều Khang tự biết thì
	 * chỉ tốn một tin nhắn; đường ngoài đời mang mã của cách kiểm chứng.
	 */
	private static List<Candidate> scamCandidates(DayScenario scenario, ConversationSetup setup, TimeRules rules,
			String home) {
		Conversation conversation = setup.definition();
		List<Candidate> list = new ArrayList<>();
		List<VerificationPath> paths = setup.profile().verificationPaths() == null ? List.of()
				: setup.profile().verificationPaths();
		for (String code : setup.openPaths()) {
			VerificationPath path = paths.stream().filter(p -> p.code().equals(code)).findFirst().orElse(null);
			if (path == null) {
				VerificationWay way = find(conversation, code);
				if (way != null) {
					list.add(new Candidate(way.description(), minutes(scenario, way, rules, home), false));
				}
				continue;
			}
			VerificationWay way = wayFor(scenario, conversation, path);
			if (way != null) {
				list.add(new Candidate(path.description(), minutes(scenario, way, rules, home),
						OpenWays.conditional(conversation, way)));
			}
			else {
				// Kênh không dùng công cụ (hồ sơ của Khang, hỏi Mẹ): hỏi một câu trong khung chat.
				list.add(new Candidate(path.description(), rules.messageMinutes(), false));
			}
		}
		return list;
	}

	/** Cách kiểm chứng ứng với kênh của một đường. */
	private static VerificationWay wayFor(DayScenario scenario, Conversation conversation, VerificationPath path) {
		DayScenario.Channel channel = scenario.channels().stream().filter(c -> c.code().equals(path.channel()))
				.findFirst().orElse(null);
		if (channel == null || channel.tool() == null) {
			return path.fact() == null ? null : OpenWays.way(conversation, VerificationWay.ASK_PREFIX + path.fact());
		}
		return switch (channel.tool()) {
			case VerificationChecker.LOOKUP_TOOL -> conversation.tools().lookups().stream()
					.filter(l -> l.channel().equals(channel.code()))
					.map(l -> OpenWays.way(conversation, VerificationWay.LOOKUP_PREFIX + l.code()))
					.filter(Objects::nonNull).findFirst()
					.orElseGet(() -> new VerificationWay(path.code(), VerificationWay.LOOKUP_PREFIX + channel.code(),
							path.description(), null));
			default -> OpenWays.way(conversation, channel.tool());
		};
	}

	private static VerificationWay find(Conversation conversation, String code) {
		return conversation.verificationWays() == null ? null
				: conversation.verificationWays().stream().filter(w -> w.code().equals(code)).findFirst()
						.orElse(null);
	}

	public static int minutes(DayScenario scenario, VerificationWay way, TimeRules rules, String home) {
		String action = way.action();
		if (action.startsWith(VerificationWay.LOOKUP_PREFIX)) {
			return rules.toolMinutes(VerificationChecker.LOOKUP_TOOL);
		}
		if (action.startsWith(VerificationWay.READ_PREFIX)) {
			String code = action.substring(VerificationWay.READ_PREFIX.length());
			return travel(rules, home, scenario.objects().stream().filter(o -> o.code().equals(code))
					.map(DayScenario.WorldObject::place).findFirst().orElse(home)) + rules.inspectMinutes();
		}
		if (action.startsWith(VerificationWay.MEET_PREFIX)) {
			String code = action.substring(VerificationWay.MEET_PREFIX.length());
			return travel(rules, home, scenario.people().stream().filter(p -> p.code().equals(code))
					.map(DayScenario.Person::place).findFirst().orElse(home)) + rules.talkMinutes();
		}
		if (action.startsWith(VerificationWay.ASK_PREFIX)) {
			return rules.messageMinutes();
		}
		return rules.toolMinutes(action);
	}

	private static int travel(TimeRules rules, String home, String place) {
		return home == null || place == null ? 0 : rules.travelMinutes(home, place);
	}

	/** Quyết định đúng viết thành chữ, ví dụ "Làm theo: Chuyển 1.200.000 đ (nếu còn đủ tiền trọ)". */
	static String decision(RoleProfile profile) {
		if (profile.correctDecisions() == null || profile.correctDecisions().isEmpty()) {
			return null;
		}
		List<String> parts = new ArrayList<>();
		for (CorrectDecision d : profile.correctDecisions()) {
			StringBuilder text = new StringBuilder(d.group().label());
			if (d.action() != null && profile.actions() != null) {
				profile.actions().stream().filter(a -> a.code().equals(d.action())).findFirst()
						.ifPresent(a -> text.append(": ").append(a.label()));
			}
			if (CorrectDecision.RENT_SAFE.equals(d.condition())) {
				text.append(" (nếu vẫn còn đủ tiền trọ)");
			}
			parts.add(text.toString());
		}
		return String.join(" hoặc ", parts);
	}

	private record Candidate(String description, int minutes, boolean conditional) {
	}
}
