package vn.dungdebilua.scenario;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import vn.dungdebilua.scenario.DayScenario.Action;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.CorrectDecision;
import vn.dungdebilua.scenario.DayScenario.Fact;
import vn.dungdebilua.scenario.DayScenario.Lookup;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.DayScenario.VerificationWay;

/**
 * Kiểm tra khung tình huống (yeu_cau, cach_kiem_chung, quyet_dinh_dung) của từng cuộc trò chuyện.
 * Cuộc làm quen (luon_that, như Mẹ) không có yêu cầu và không chấm điểm.
 */
final class SituationValidator {

	static final int MIN_WAYS = 3;
	static final int MAX_WAYS = 5;
	/** Dữ kiện Khang tự biết, không cần tra: hỏi ngược người gửi rồi so là có bằng chứng ngay. */
	static final String SELF_KNOWLEDGE_CHANNEL = "HO_SO_NHAN_VAT";

	private SituationValidator() {
	}

	/** "Cuộc X", thêm tên kịch bản nếu cuộc có nhiều kịch bản. */
	static String label(Conversation c) {
		return c.storyCode() == null || ScenarioLoader.DEFAULT_STORY.equals(c.storyCode()) ? "Cuộc " + c.code()
				: "Cuộc " + c.code() + " (kịch bản " + c.storyCode() + ")";
	}

	/** Danh sách kịch bản của một cuộc: mã không trùng, có kịch bản cho bản thật (và cho bản lừa nếu có bản lừa). */
	static void checkStories(Conversation base, List<String> errors) {
		String label = "Cuộc " + base.code();
		Set<String> codes = new HashSet<>();
		boolean real = false;
		boolean scam = false;
		for (Conversation story : base.stories()) {
			if (isBlank(story.storyCode()) || !codes.add(story.storyCode())) {
				errors.add(label + ": kich_ban thiếu mã hoặc trùng mã " + story.storyCode());
			}
			real |= story.offers(false);
			scam |= story.offers(true);
			if (story.source() == null) {
				errors.add(label(story) + ": thiếu nguon (DANH_BA hoặc SO_LA)");
			}
		}
		if (!real) {
			errors.add(label + ": không có kịch bản nào cho bản thật");
		}
		if (!base.alwaysReal() && base.versions() != null && base.versions().scam() != null && !scam) {
			errors.add(label + ": không có kịch bản nào cho bản lừa");
		}
	}

	/** Dữ kiện neu_kich_ban phải trỏ tới cuộc và kịch bản có thật; co_dinh chỉ cho BOOLEAN. */
	static void checkStoryFacts(DayScenario s, List<String> errors) {
		for (Fact fact : s.facts()) {
			if (fact.fixedValue() != null && fact.type() != DayScenario.FactType.BOOLEAN) {
				errors.add("Dữ kiện " + fact.code() + ": co_dinh chỉ dùng cho BOOLEAN");
			}
			var when = fact.whenStory();
			if (when == null) {
				continue;
			}
			Conversation base = s.conversations().stream().filter(c -> c.code().equals(when.conversation()))
					.findFirst().orElse(null);
			if (base == null) {
				errors.add("Dữ kiện " + fact.code() + ": neu_kich_ban trỏ tới cuộc không có: " + when.conversation());
				continue;
			}
			for (String story : when.stories()) {
				if (base.stories().stream().noneMatch(st -> story.equals(st.storyCode()))) {
					errors.add("Dữ kiện " + fact.code() + ": neu_kich_ban trỏ tới kịch bản không có: " + story);
				}
			}
			if (s.facts().stream().noneMatch(f -> f.code().equals(when.copyFrom()))) {
				errors.add("Dữ kiện " + fact.code() + ": lay_tu không tồn tại: " + when.copyFrom());
			}
		}
	}

	static void check(DayScenario s, Conversation c, List<String> errors) {
		String label = label(c);
		if (c.alwaysReal()) {
			if (c.request() != null || (c.verificationWays() != null && !c.verificationWays().isEmpty())) {
				errors.add(label + ": cuộc làm quen (luon_that) không có yeu_cau, cach_kiem_chung");
			}
			return;
		}
		if (c.request() == null || c.request().type() == null || isBlank(c.request().description())) {
			errors.add(label + ": thiếu yeu_cau (loai, mo_ta)");
		}
		else if (c.request().amount() != null && c.request().amount() <= 0) {
			errors.add(label + ": yeu_cau.so_tien phải dương");
		}
		List<VerificationWay> ways = c.verificationWays() == null ? List.of() : c.verificationWays();
		if (ways.size() < MIN_WAYS || ways.size() > MAX_WAYS) {
			errors.add(label + ": cach_kiem_chung cần " + MIN_WAYS + " đến " + MAX_WAYS + " cách, đang có " + ways.size());
		}
		Set<String> codes = new HashSet<>();
		for (VerificationWay way : ways) {
			if (!codes.add(way.code())) {
				errors.add(label + ": cach_kiem_chung trùng mã " + way.code());
			}
			if (isBlank(way.description())) {
				errors.add(label + ": cach_kiem_chung " + way.code() + " thiếu mo_ta");
			}
			String problem = checkWayAction(s, c, way.action());
			if (problem != null) {
				errors.add(label + ": cach_kiem_chung " + way.code() + " " + problem);
			}
			else if (way.canClose()) {
				problem = checkClosedResult(s, c, way.action());
				if (problem != null) {
					errors.add(label + ": cach_kiem_chung " + way.code() + " có thể đóng nhưng " + problem);
				}
			}
		}
		if (!ways.isEmpty()) {
			if (ways.stream().allMatch(w -> vn.dungdebilua.game.OpenWays.conditional(c, w))) {
				errors.add(label + ": cần ít nhất một cách kiểm chứng không phụ thuộc số tài khoản hay link được gửi");
			}
			if (ways.stream().filter(w -> !w.canClose()).count() > 1) {
				errors.add(label + ": chỉ được một cách kiểm chứng luôn mở (co_the_dong = false hoặc HOI:)");
			}
		}
		if (c.versions() != null) {
			if (!c.alwaysScam()) {
				checkDecisions(label + " bản thật", c.versions().real(), errors);
			}
			checkDecisions(label + " bản lừa", c.versions().scam(), errors);
		}
	}

	/** null nếu hợp lệ, không thì mô tả lỗi. */
	private static String checkWayAction(DayScenario s, Conversation c, String action) {
		if (action == null) {
			return "thiếu hanh_dong";
		}
		if (action.equals("GOI_XAC_MINH") || action.equals("HOI_BAN_CUNG_PHONG")) {
			return null;
		}
		int colon = action.indexOf(':');
		String kind = colon < 0 ? action : action.substring(0, colon);
		String target = colon < 0 ? "" : action.substring(colon + 1);
		switch (kind) {
			case "TRA_CUU" -> {
				boolean found = c.tools() != null && c.tools().lookups().stream().map(Lookup::code).anyMatch(target::equals);
				return found ? null : "tra cứu không có trong cong_cu.tra_cuu: " + target;
			}
			case "DOC" -> {
				boolean found = s.objects().stream().anyMatch(o -> o.code().equals(target) && c.code().equals(o.conversation()));
				return found ? null : "vật thể không tồn tại hoặc không gắn với cuộc này: " + target;
			}
			case "GAP" -> {
				boolean found = s.people().stream().anyMatch(p -> p.code().equals(target) && c.code().equals(p.conversation()));
				return found ? null : "người ngoài đời không tồn tại hoặc không gắn với cuộc này: " + target;
			}
			case "HOI" -> {
				Fact fact = s.facts().stream().filter(f -> f.code().equals(target)).findFirst().orElse(null);
				if (fact == null || !c.relatedFacts().contains(target)) {
					return "dữ kiện không nằm trong du_kien_lien_quan: " + target;
				}
				if (fact.channels() == null || !fact.channels().contains(SELF_KNOWLEDGE_CHANNEL)) {
					return "chỉ hỏi được dữ kiện nhân vật tự biết (kênh " + SELF_KNOWLEDGE_CHANNEL + "): " + target;
				}
				RoleProfile scam = c.versions() == null ? null : c.versions().scam();
				if (scam != null && scam.knowableFacts() != null && scam.knowableFacts().contains(target)) {
					return "kẻ lừa có thể biết dữ kiện này nên hỏi không phải bằng chứng quyết định: " + target;
				}
				return null;
			}
			default -> {
				return "hanh_dong không hợp lệ: " + action;
			}
		}
	}

	/** Cách bị đóng phải có câu "không ra kết luận" giống nhau ở hai bản. null nếu ổn. */
	private static String checkClosedResult(DayScenario s, Conversation c, String action) {
		int colon = action.indexOf(':');
		String kind = colon < 0 ? action : action.substring(0, colon);
		String target = colon < 0 ? "" : action.substring(colon + 1);
		return switch (kind) {
			case "GOI_XAC_MINH" -> c.tools().call() == null || c.tools().call().real() == null
					|| isBlank(c.tools().call().real().unanswered()) ? "thiếu goi_xac_minh.that.khong_bat_may" : null;
			case "TRA_CUU" -> c.tools().lookups().stream().filter(l -> l.code().equals(target))
					.anyMatch(l -> isBlank(l.inconclusive())) ? "tra cứu " + target + " thiếu khong_ket_luan" : null;
			case "DOC" -> s.objects().stream().filter(o -> o.code().equals(target))
					.anyMatch(o -> isBlank(o.inconclusive())) ? "vật thể " + target + " thiếu khong_ket_luan" : null;
			case "GAP" -> s.people().stream().filter(p -> p.code().equals(target))
					.anyMatch(p -> isBlank(p.absentNote())) ? "người " + target + " thiếu vang_mat" : null;
			default -> null;
		};
	}

	private static void checkDecisions(String label, RoleProfile profile, List<String> errors) {
		if (profile == null) {
			return;
		}
		if (profile.correctDecisions() == null || profile.correctDecisions().isEmpty()) {
			errors.add(label + ": thiếu quyet_dinh_dung");
			return;
		}
		if (isBlank(profile.explanation())) {
			errors.add(label + ": thiếu giai_thich");
		}
		Set<String> actions = new HashSet<>();
		if (profile.actions() != null) {
			profile.actions().stream().map(Action::code).forEach(actions::add);
		}
		for (CorrectDecision d : profile.correctDecisions()) {
			if (d.group() == null) {
				errors.add(label + ": quyet_dinh_dung thiếu nhom");
			}
			if (d.action() != null && !actions.contains(d.action())) {
				errors.add(label + ": quyet_dinh_dung trỏ tới hành động không có: " + d.action());
			}
			if (d.condition() != null && !CorrectDecision.RENT_SAFE.equals(d.condition())) {
				errors.add(label + ": dieu_kien không hợp lệ: " + d.condition());
			}
		}
	}

	private static boolean isBlank(String text) {
		return text == null || text.isBlank();
	}
}
