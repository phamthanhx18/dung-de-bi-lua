package vn.dungdebilua.scenario;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;

import vn.dungdebilua.scenario.DayScenario.Action;
import vn.dungdebilua.scenario.DayScenario.Channel;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.Fact;
import vn.dungdebilua.scenario.DayScenario.FactType;
import vn.dungdebilua.scenario.DayScenario.Lookup;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.DayScenario.RoleSign;
import vn.dungdebilua.scenario.DayScenario.VerificationPath;

/** Kiểm tra tính nhất quán của kịch bản. Trả về danh sách lỗi, rỗng nghĩa là hợp lệ. */
public final class ScenarioValidator {

	/** {MA} hoặc {MA.so}. */
	public static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Z][A-Z0-9_]*)(?:\\.([a-z_]+))?}");

	private static final Set<String> ACCOUNT_ATTRIBUTES = Set.of("so", "chu", "ngan_hang");
	private static final List<String> REAL_STEPS = List.of("MO_LOI", "GIAI_THICH", "NHAC_NHE", "KET");
	private static final List<String> SCAM_STEPS = List.of("THA_MOI", "TAO_LONG_TIN", "GAY_AP_LUC", "CHOT");

	private ScenarioValidator() {
	}

	public static List<String> validate(DayScenario s) {
		List<String> errors = new ArrayList<>();

		Map<String, Fact> facts = index(s.facts(), Fact::code, "du_kien", errors);
		Map<String, Channel> channels = index(s.channels(), Channel::code, "kenh_kiem_chung", errors);
		Set<String> signs = index(s.signs(), DayScenario.Sign::code, "dau_hieu", errors).keySet();
		Set<String> tools = index(s.tools(), DayScenario.Tool::code, "cong_cu", errors).keySet();
		Set<String> banks = s.organizations().stream().filter(o -> "NGAN_HANG".equals(o.type()))
				.map(DayScenario.Organization::code).collect(Collectors.toSet());
		Map<String, Conversation> conversations = index(s.conversations(), Conversation::code, "cuoc_tro_chuyen",
				errors);

		for (Channel ch : s.channels()) {
			if (ch.tool() != null && !tools.contains(ch.tool())) {
				errors.add("Kênh " + ch.code() + " dùng công cụ không tồn tại: " + ch.tool());
			}
		}

		for (Fact f : s.facts()) {
			checkFactDefinition(f, "du_kien " + f.code(), banks, errors);
			if (f.channels() == null || f.channels().isEmpty()) {
				errors.add("Dữ kiện " + f.code() + " không có kênh kiểm chứng nào");
			}
			else {
				f.channels().stream().filter(ch -> !channels.containsKey(ch))
						.forEach(ch -> errors.add("Dữ kiện " + f.code() + " dùng kênh không tồn tại: " + ch));
			}
			checkCondition(f.existsWhen(), facts, "du_kien " + f.code() + ".ton_tai_khi", errors);
			if (f.forcedTrueWhenReal() != null && !conversations.containsKey(f.forcedTrueWhenReal())) {
				errors.add("Dữ kiện " + f.code() + " trỏ tới cuộc trò chuyện không tồn tại: "
						+ f.forcedTrueWhenReal());
			}
			if (f.whenScam() != null) {
				if (!conversations.containsKey(f.whenScam().conversation())) {
					errors.add("Dữ kiện " + f.code() + ".neu_ban_lua trỏ tới cuộc không tồn tại");
				}
				Fact source = facts.get(f.whenScam().copyFrom());
				if (source == null || source.type() != f.type()) {
					errors.add("Dữ kiện " + f.code() + ".neu_ban_lua.lay_tu phải là dữ kiện cùng kiểu");
				}
			}
		}

		// Giờ tới của từng cuộc nằm ở game.time.mode.* và được GameModes kiểm tra lúc khởi động.
		for (Conversation base : s.conversations()) {
			SituationValidator.checkStories(base, errors);
			for (Conversation c : base.stories()) {
				checkConversation(c, facts, channels, signs, banks, errors);
				SituationValidator.check(s, c, errors);
			}
		}
		SituationValidator.checkStoryFacts(s, errors);
		return errors;
	}

	private static void checkConversation(Conversation c, Map<String, Fact> facts, Map<String, Channel> channels,
			Set<String> signs, Set<String> banks, List<String> errors) {
		String label = SituationValidator.label(c);

		c.relatedFacts().stream().filter(f -> !facts.containsKey(f))
				.forEach(f -> errors.add(label + ": du_kien_lien_quan không tồn tại: " + f));

		if (c.versions() == null || c.versions().real() == null) {
			errors.add(label + ": thiếu bản thật");
			return;
		}
		if (c.alwaysReal()) {
			if (c.versions().scam() != null) {
				errors.add(label + ": luon_that nhưng lại có bản lừa");
			}
			boolean hasVariants = c.openingVariants() != null && !c.openingVariants().isEmpty();
			if (hasVariants) {
				for (var variant : c.openingVariants()) {
					checkOpeningCount(variant.messages(), label, errors);
					checkCondition(variant.when(), facts, label + ".tin_mo_dau_bien_the.khi", errors);
				}
			}
			else {
				checkOpeningCount(c.openingMessages(), label, errors);
			}
		}
		else {
			if (c.versions().scam() == null) {
				errors.add(label + ": thiếu bản lừa");
				return;
			}
			// Hai bản dùng chung một danh sách tin mở đầu nên giống hệt nhau theo cấu trúc.
			// Tin mở đầu không được chứa chỗ trống, vì kẻ lừa có thể không biết dữ kiện đó.
			checkOpeningCount(c.openingMessages(), label, errors);
			for (String message : c.openingMessages()) {
				if (PLACEHOLDER.matcher(message).find()) {
					errors.add(label + ": tin mở đầu dùng chung không được chứa chỗ trống: " + message);
				}
			}
		}

		var tools = c.tools();
		if (tools == null || tools.call() == null || tools.call().real() == null || tools.roommate() == null
				|| tools.lookups() == null) {
			errors.add(label + ": thiếu cấu hình công cụ");
			return;
		}
		if (!c.alwaysReal() && tools.call().scam() == null) {
			errors.add(label + ": thiếu kết quả gọi xác minh cho bản lừa");
		}
		for (Lookup lookup : tools.lookups()) {
			Channel ch = channels.get(lookup.channel());
			if (ch == null || !"TRA_CUU".equals(ch.tool())) {
				errors.add(label + ": tra cứu " + lookup.code() + " phải dùng một kênh thuộc công cụ TRA_CUU");
			}
		}

		// Cuộc luôn là kẻ lừa: "bản thật" chỉ là bản chép của bản lừa, không bao giờ được chọn.
		if (!c.alwaysScam()) {
			checkProfile(c, c.versions().real(), false, facts, channels, signs, banks, errors);
		}
		if (c.versions().scam() != null) {
			checkProfile(c, c.versions().scam(), true, facts, channels, signs, banks, errors);
		}
	}

	private static void checkProfile(Conversation c, RoleProfile p, boolean scam, Map<String, Fact> sharedFacts,
			Map<String, Channel> channels, Set<String> signs, Set<String> banks, List<String> errors) {
		String label = "Cuộc " + c.code() + (scam ? " bản lừa" : " bản thật");

		for (var e : Map.of("la_ai", orBlank(p.identity()), "tinh_cach", orBlank(p.personality()), "giong_van",
				orBlank(p.voice()), "muc_tieu", orBlank(p.goal()), "phan_ung_khi_bi_nghi",
				orBlank(p.reactionWhenSuspected())).entrySet()) {
			if (e.getValue().isBlank()) {
				errors.add(label + ": thiếu " + e.getKey());
			}
		}
		if (p.endConditions() == null || p.endConditions().isEmpty()) {
			errors.add(label + ": thiếu điều kiện kết thúc");
		}
		if (p.maxTurns() <= 0) {
			errors.add(label + ": so_luot_toi_da phải lớn hơn 0");
		}

		List<String> steps = p.steps() == null ? List.of() : p.steps().stream().map(DayScenario.Step::code).toList();
		List<String> expectedSteps = scam ? SCAM_STEPS : REAL_STEPS;
		if (!steps.equals(expectedSteps)) {
			errors.add(label + ": cac_buoc phải đúng thứ tự " + expectedSteps + ", đang là " + steps);
		}

		// Dữ kiện nhìn thấy trong bản này = dữ kiện chung + giá trị riêng của bản.
		Map<String, Fact> facts = new HashMap<>(sharedFacts);
		for (Fact f : orEmpty(p.ownValues())) {
			checkFactDefinition(f, label + " gia_tri_rieng " + f.code(), banks, errors);
			if (facts.put(f.code(), f) != null) {
				errors.add(label + ": gia_tri_rieng trùng mã " + f.code());
			}
		}
		checkCondition(p.requiredFacts(), sharedFacts, label + ".yeu_cau_du_kien", errors);

		Set<String> pool = new HashSet<>();
		Set<String> always = new HashSet<>();
		if (scam) {
			checkSigns(p.signPool(), signs, label + " ro_dau_hieu", errors);
			for (RoleSign sign : orEmpty(p.signPool())) {
				pool.add(sign.code());
				if (sign.isAlways()) {
					always.add(sign.code());
				}
			}
			if (pool.size() < 8 || pool.size() > 12) {
				errors.add(label + ": rổ dấu hiệu cần khoảng 10 mã (8 đến 12), đang có " + pool.size());
			}
			var draw = p.signDrawCount();
			if (draw == null || draw.min() < 3 || draw.max() > 4 || draw.min() > draw.max()) {
				errors.add(label + ": so_dau_hieu_rut phải nằm trong 3 đến 4");
			}
			else if (always.size() >= draw.min()) {
				errors.add(label + ": quá nhiều dấu hiệu luon_co, không còn chỗ rút ngẫu nhiên");
			}

			List<String> knowable = orEmpty(p.knowableFacts());
			knowable.stream().filter(f -> !c.relatedFacts().contains(f))
					.forEach(f -> errors.add(label + ": co_the_biet phải nằm trong du_kien_lien_quan: " + f));
			var known = p.knownCount();
			if (known == null || known.min() < 0 || known.min() > known.max() || known.max() > knowable.size()) {
				errors.add(label + ": so_biet không hợp lệ so với co_the_biet");
			}
			else {
				checkVerificationPaths(p, knowable, known.max(), sharedFacts, channels, label, errors);
			}
		}
		else {
			checkSigns(p.allowedSigns(), signs, label + " dau_hieu_duoc_phep", errors);
			if (p.blockConsequence() == null || p.blockConsequence().isBlank()) {
				errors.add(label + ": thiếu hau_qua_bi_chan");
			}
		}

		boolean hasGuaranteedScamAction = false;
		Set<String> actionCodes = new HashSet<>();
		for (Action a : orEmpty(p.actions())) {
			String actionLabel = label + " hành động " + a.code();
			if (!actionCodes.add(a.code())) {
				errors.add(actionLabel + ": trùng mã");
			}
			switch (a.type()) {
				case TRANSFER -> {
					if (a.amount() == null || a.amount() <= 0) {
						errors.add(actionLabel + ": thiếu so_tien");
					}
					requireType(facts, a.account(), FactType.ACCOUNT, "TAI_KHOAN", actionLabel + ".tai_khoan", errors);
				}
				case OPEN_LINK -> {
					if ((a.link() == null) == (a.fixedLink() == null)) {
						errors.add(actionLabel + ": cần đúng một trong link hoặc link_co_dinh");
					}
					if (a.link() != null) {
						requireType(facts, a.link(), FactType.CHOICE, "LUA_CHON", actionLabel + ".link", errors);
					}
				}
				case SEND_OTP -> requireType(facts, a.otp(), FactType.PATTERN, "MAU", actionLabel + ".otp", errors);
				case SHIP_GOODS -> {
					if (scam && a.moneyLost() <= 0) {
						errors.add(actionLabel + ": gửi hàng cho kẻ lừa cần so_tien_mat (giá món hàng)");
					}
				}
			}
			if (!scam && a.moneyLost() != 0) {
				errors.add(actionLabel + ": bản thật không được có so_tien_mat");
			}
			if (a.requiresSign() != null && !pool.contains(a.requiresSign())) {
				errors.add(actionLabel + ": can_dau_hieu phải nằm trong rổ của bản: " + a.requiresSign());
			}
			if (scam && !a.legit() && (a.requiresSign() == null || always.contains(a.requiresSign()))) {
				hasGuaranteedScamAction = true;
			}
		}
		if (scam && !hasGuaranteedScamAction) {
			errors.add(label + ": cần ít nhất một hành động lừa luôn dùng được (không phụ thuộc dấu hiệu rút ngẫu nhiên)");
		}

		// Chỗ trống trong hồ sơ vai và trong kết quả công cụ của đúng bản này.
		List<String> texts = new ArrayList<>();
		try {
			texts.add(ScenarioLoader.MAPPER.writeValueAsString(p));
		}
		catch (JsonProcessingException e) {
			errors.add(label + ": không tuần tự hóa được hồ sơ vai");
		}
		var tools = c.tools();
		var call = scam ? tools.call().scam() : tools.call().real();
		if (call != null) {
			texts.add(orBlank(call.answered()));
			texts.add(orBlank(call.unanswered()));
		}
		tools.lookups().forEach(lookup -> texts.add(orBlank(scam ? lookup.scam() : lookup.real())));
		texts.add(orBlank(tools.roommate().saysReal()));
		texts.add(orBlank(tools.roommate().saysScam()));
		if (c.openingVariants() != null) {
			c.openingVariants().forEach(variant -> texts.addAll(variant.messages()));
		}
		for (String text : texts) {
			Matcher m = PLACEHOLDER.matcher(text);
			while (m.find()) {
				Fact f = facts.get(m.group(1));
				if (f == null && c.storyValues() != null && c.storyValues().containsKey(m.group(1))) {
					continue;
				}
				if (f == null) {
					errors.add(label + ": chỗ trống trỏ tới dữ kiện không tồn tại: " + m.group());
				}
				else if (m.group(2) != null
						&& (f.type() != FactType.ACCOUNT || !ACCOUNT_ATTRIBUTES.contains(m.group(2)))) {
					errors.add(label + ": thuộc tính không hợp lệ trong chỗ trống: " + m.group());
				}
			}
		}
	}

	/**
	 * Ràng buộc "luôn có đường kiểm chứng", kiểm tra tĩnh trên dữ liệu:
	 * phải có một đường chắc chắn mà kẻ lừa không thể bịt, tức là
	 * (a) đường không phụ thuộc dữ kiện, hoặc phụ thuộc dữ kiện kẻ lừa không bao giờ biết; hoặc
	 * (b) số dữ kiện kiểm chứng được nhiều hơn số tối đa kẻ lừa có thể biết.
	 */
	private static void checkVerificationPaths(RoleProfile p, List<String> knowable, int maxKnown,
			Map<String, Fact> facts, Map<String, Channel> channels, String label, List<String> errors) {
		boolean alwaysOpen = false;
		Set<String> blockableFacts = new HashSet<>();
		for (VerificationPath path : orEmpty(p.verificationPaths())) {
			Channel ch = channels.get(path.channel());
			if (ch == null) {
				errors.add(label + ": đường kiểm chứng " + path.code() + " dùng kênh không tồn tại: "
						+ path.channel());
				continue;
			}
			if (path.fact() != null) {
				Fact f = facts.get(path.fact());
				if (f == null) {
					errors.add(label + ": đường kiểm chứng " + path.code() + " dùng dữ kiện không tồn tại: "
							+ path.fact());
					continue;
				}
				if (!f.channels().contains(path.channel())) {
					errors.add(label + ": đường kiểm chứng " + path.code() + " dùng kênh " + path.channel()
							+ " nhưng dữ kiện " + path.fact() + " không tra được qua kênh đó");
				}
			}
			if (!ch.reliable()) {
				continue;
			}
			if (path.fact() == null || !knowable.contains(path.fact())) {
				alwaysOpen = true;
			}
			else if (facts.get(path.fact()).existsWhen() == null) {
				blockableFacts.add(path.fact());
			}
		}
		if (!alwaysOpen && blockableFacts.size() <= maxKnown) {
			errors.add(label + ": không bảo đảm luôn còn một đường kiểm chứng chắc chắn");
		}
	}

	private static void checkFactDefinition(Fact f, String label, Set<String> banks, List<String> errors) {
		if (f.type() == null) {
			errors.add(label + ": thiếu kieu");
			return;
		}
		switch (f.type()) {
			case BOOLEAN -> {
			}
			case CHOICE -> {
				// Cần ít nhất 2 giá trị để kẻ lừa không biết còn có giá trị sai mà đoán.
				if (f.values() == null || f.values().size() < 2) {
					errors.add(label + ": LUA_CHON cần ít nhất 2 giá trị");
				}
			}
			case PATTERN -> {
				if (f.pattern() == null || !f.pattern().contains("#")) {
					errors.add(label + ": MAU cần chuỗi mau có ký tự #");
				}
			}
			case ACCOUNT -> {
				if (f.pattern() == null || !f.pattern().contains("#") || f.accountHolders() == null
						|| f.accountHolders().isEmpty() || f.banks() == null || f.banks().isEmpty()) {
					errors.add(label + ": TAI_KHOAN cần mau, chu_tk và ngan_hang");
				}
				else {
					f.banks().stream().filter(b -> !banks.contains(b))
							.forEach(b -> errors.add(label + ": ngân hàng không có trong to_chuc: " + b));
				}
			}
		}
	}

	private static void checkSigns(List<RoleSign> roleSigns, Set<String> catalog, String label, List<String> errors) {
		Set<String> seen = new HashSet<>();
		for (RoleSign sign : orEmpty(roleSigns)) {
			if (!catalog.contains(sign.code())) {
				errors.add(label + ": mã dấu hiệu không có trong danh mục: " + sign.code());
			}
			if (!seen.add(sign.code())) {
				errors.add(label + ": trùng mã dấu hiệu " + sign.code());
			}
			if (sign.portrayal() == null || sign.portrayal().isBlank()) {
				errors.add(label + ": dấu hiệu " + sign.code() + " thiếu cach_dien");
			}
		}
	}

	private static void checkCondition(Map<String, Boolean> condition, Map<String, Fact> facts, String label,
			List<String> errors) {
		if (condition == null) {
			return;
		}
		for (String code : condition.keySet()) {
			Fact f = facts.get(code);
			if (f == null || f.type() != FactType.BOOLEAN) {
				errors.add(label + ": điều kiện phải dựa trên dữ kiện BOOLEAN có thật: " + code);
			}
		}
	}

	private static void checkOpeningCount(List<String> messages, String label, List<String> errors) {
		if (messages == null || messages.size() < 2 || messages.size() > 3) {
			errors.add(label + ": cần 2 đến 3 tin mở đầu");
		}
	}

	/** typeName là tên kiểu như viết trong JSON, để thông báo lỗi khớp với dữ liệu. */
	private static void requireType(Map<String, Fact> facts, String code, FactType type, String typeName,
			String label, List<String> errors) {
		Fact f = code == null ? null : facts.get(code);
		if (f == null || f.type() != type) {
			errors.add(label + " phải trỏ tới một dữ kiện kiểu " + typeName + ", đang là " + code);
		}
	}

	private static <T> Map<String, T> index(List<T> items, Function<T, String> code, String label,
			List<String> errors) {
		Map<String, T> result = new HashMap<>();
		for (T item : orEmpty(items)) {
			if (result.put(code.apply(item), item) != null) {
				errors.add(label + ": trùng mã " + code.apply(item));
			}
		}
		return result;
	}

	private static <T> List<T> orEmpty(List<T> list) {
		return list == null ? List.of() : list;
	}

	private static String orBlank(String s) {
		return s == null ? "" : s;
	}
}
