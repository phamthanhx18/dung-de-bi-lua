package vn.dungdebilua.scenario;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Nạp và kiểm tra kịch bản từ classpath. Sai dữ liệu thì dừng ngay lúc khởi động. */
public final class ScenarioLoader {

	/** Mapper riêng: từ chối trường lạ để bắt lỗi gõ nhầm trong JSON. */
	public static final JsonMapper MAPPER = JsonMapper.builder()
			.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
			.build();

	/** Mã kịch bản tự sinh cho cuộc không khai kich_ban. */
	public static final String DEFAULT_STORY = "MAC_DINH";

	/** Các khóa một kịch bản được ghi đè ở cấp cuộc; cong_cu ghi đè từng phần (goi_xac_minh, tra_cuu...). */
	private static final Set<String> STORY_FIELDS = Set.of("nguon", "nguoi_gui", "mo_ta_nguoi_gui", "avatar",
			"ghi_chu_vai", "gia_tri", "yeu_cau", "tin_mo_dau", "tin_mo_dau_bien_the", "cach_kiem_chung", "cong_cu",
			"chi_ngay", "tin_mo_dau_cham", "bang_chung_mau_thuan", "loai_lien_lac");

	private ScenarioLoader() {
	}

	/** Có file kịch bản của nhân vật này không. */
	public static boolean exists(String code) {
		return ScenarioLoader.class.getResource("/days/" + code + ".json") != null;
	}

	private static ObjectNode read(String path) {
		try (InputStream in = ScenarioLoader.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("Không tìm thấy kịch bản " + path);
			}
			return (ObjectNode) MAPPER.readTree(in);
		}
		catch (IOException e) {
			throw new IllegalStateException("Không đọc được kịch bản " + path + ": " + e.getMessage(), e);
		}
	}

	/** Phần dùng chung của mọi nhân vật nằm ở chung.json; file nhân vật chỉ giữ phần riêng và phần ghi đè. */
	public static final String SHARED = "chung";

	/** Cây JSON của nhân vật đã ghép với chung.json, chưa bung kịch bản (test sửa cây này rồi gọi fromTree). */
	public static ObjectNode composed(String code) {
		return compose(read("/days/" + SHARED + ".json"), read("/days/" + code + ".json"));
	}

	public static DayScenario load(String code) {
		String path = "/days/" + code + ".json";
		DayScenario scenario;
		try {
			scenario = fromTree(compose(read("/days/" + SHARED + ".json"), read(path)));
		}
		catch (IOException | IllegalArgumentException e) {
			throw new IllegalStateException("Không đọc được kịch bản " + path + ": " + e.getMessage(), e);
		}
		List<String> errors = ScenarioValidator.validate(scenario);
		if (!errors.isEmpty()) {
			throw new IllegalStateException(
					"Kịch bản " + path + " có " + errors.size() + " lỗi:\n- " + String.join("\n- ", errors));
		}
		return scenario;
	}

	/** Mảng dùng chung: mục của nhân vật cùng mã thì thay mục chung ngay tại chỗ, mục mới thêm vào cuối. */
	private static final List<String> MERGED_LISTS = List.of("to_chuc", "du_kien", "kenh_kiem_chung", "dia_diem",
			"nguoi_ngoai_doi", "vat_the", "dau_hieu", "cong_cu", "cho_doi", "dao_cu_canh", "hau_qua");

	/**
	 * Ghép chung.json với file nhân vật: điền tham số [[KHOA]] (nhan_vat.tham_so, cuộc có thể ghi đè bằng tham_so
	 * riêng) vào phần chung, gộp các mảng theo mã, và bung cuộc { "mau": "SHIPPER", ... } từ mau_cuoc_tro_chuyen.
	 */
	public static ObjectNode compose(ObjectNode shared, ObjectNode own) {
		ObjectNode result = own.deepCopy();
		JsonNode params = own.path("nhan_vat").path("tham_so");
		// bo_chung: mã các mục chung nhân vật này không dùng (ví dụ dữ kiện của cuộc cô Sáu khi ngày không có cô Sáu).
		java.util.Set<String> skipped = new java.util.HashSet<>();
		JsonNode skip = result.remove("bo_chung");
		if (skip != null) {
			skip.forEach(code -> skipped.add(code.asText()));
		}
		for (String key : MERGED_LISTS) {
			ArrayNode merged = MAPPER.createArrayNode();
			java.util.Map<String, JsonNode> mine = new java.util.LinkedHashMap<>();
			own.path(key).forEach(item -> mine.put(item.path("ma").asText(), item));
			for (JsonNode item : shared.path(key)) {
				if (skipped.contains(item.path("ma").asText())) {
					continue;
				}
				JsonNode replaced = mine.remove(item.path("ma").asText());
				merged.add(replaced != null ? replaced : fill(item.deepCopy(), params, null));
			}
			mine.values().forEach(merged::add);
			result.set(key, merged);
		}
		java.util.Map<String, JsonNode> templates = new java.util.HashMap<>();
		shared.path("mau_cuoc_tro_chuyen").forEach(t -> templates.put(t.path("ma").asText(), t));
		ArrayNode conversations = MAPPER.createArrayNode();
		for (JsonNode item : own.path("cuoc_tro_chuyen")) {
			if (!item.has("mau")) {
				conversations.add(item);
				continue;
			}
			JsonNode template = templates.get(item.path("mau").asText());
			if (template == null) {
				throw new IllegalArgumentException("Không có mẫu cuộc " + item.path("mau").asText() + " trong chung.json");
			}
			ObjectNode conversation = (ObjectNode) fill(template.deepCopy(), params, item.path("tham_so"));
			item.fields().forEachRemaining(e -> {
				if (!e.getKey().equals("mau") && !e.getKey().equals("tham_so")) {
					conversation.set(e.getKey(), e.getValue());
				}
			});
			conversations.add(conversation);
		}
		result.set("cuoc_tro_chuyen", conversations);
		String left = result.toString();
		java.util.regex.Matcher m = TOKEN.matcher(left);
		if (m.find()) {
			throw new IllegalArgumentException("Thiếu tham số [[" + m.group(1) + "]] trong nhan_vat.tham_so");
		}
		return result;
	}

	private static final java.util.regex.Pattern TOKEN = java.util.regex.Pattern.compile("\\[\\[([A-Z_]+)]]");

	/** Thay [[KHOA]] trong mọi chuỗi. Chuỗi chỉ gồm một khóa mà tham số là số thì thành số. */
	private static JsonNode fill(JsonNode node, JsonNode params, JsonNode local) {
		if (node.isTextual()) {
			String text = node.asText();
			if (!text.contains("[[")) {
				return node;
			}
			java.util.regex.Matcher whole = TOKEN.matcher(text);
			if (whole.matches()) {
				JsonNode value = param(params, local, whole.group(1));
				if (value != null && value.isNumber()) {
					return value;
				}
			}
			java.util.regex.Matcher m = TOKEN.matcher(text);
			StringBuilder out = new StringBuilder();
			while (m.find()) {
				JsonNode value = param(params, local, m.group(1));
				m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(value == null ? m.group() : value.asText()));
			}
			m.appendTail(out);
			return MAPPER.getNodeFactory().textNode(out.toString());
		}
		if (node instanceof ObjectNode object) {
			object.fields().forEachRemaining(e -> e.setValue(fill(e.getValue(), params, local)));
		}
		else if (node instanceof ArrayNode array) {
			for (int i = 0; i < array.size(); i++) {
				array.set(i, fill(array.get(i), params, local));
			}
		}
		return node;
	}

	private static JsonNode param(JsonNode params, JsonNode local, String key) {
		if (local != null && local.has(key)) {
			return local.get(key);
		}
		return params.has(key) ? params.get(key) : null;
	}

	/** Bung kịch bản rồi đọc thành DayScenario (chưa kiểm tra). Không sửa cây truyền vào. */
	public static DayScenario fromTree(ObjectNode root) throws IOException {
		ObjectNode copy = root.deepCopy();
		if (copy.get("hau_qua") instanceof ArrayNode consequences) {
			for (JsonNode node : consequences) {
				ObjectNode conversation = consequenceConversation(copy, (ObjectNode) node);
				expandStories(conversation);
				((ObjectNode) node).set("cuoc", conversation);
			}
		}
		for (JsonNode conversation : copy.withArray("cuoc_tro_chuyen")) {
			expandStories((ObjectNode) conversation);
		}
		return MAPPER.treeToValue(copy, DayScenario.class);
	}

	/** Trường chỉ dùng để dựng cuộc trò chuyện của hậu quả; đọc xong thì bỏ khỏi mục hau_qua. */
	private static final List<String> CONSEQUENCE_ONLY = List.of("nguoi_gui", "mo_ta_nguoi_gui", "avatar", "nguon",
			"nhip_go", "ho_so", "ghi_chu_vai", "muc_tieu");

	/**
	 * Cuộc trò chuyện của một hậu quả: người gửi luôn là người thật, giọng lấy từ hồ sơ bản thật của cuộc dua_tren
	 * (hoặc ho_so khai tại chỗ), không có yêu cầu, không chấm điểm, nói một hai câu rồi chào.
	 */
	private static ObjectNode consequenceConversation(ObjectNode root, ObjectNode node) {
		String code = node.path("ma").asText();
		ObjectNode base = null;
		if (node.hasNonNull("dua_tren")) {
			for (JsonNode c : root.path("cuoc_tro_chuyen")) {
				if (c.path("ma").asText().equals(node.get("dua_tren").asText())) {
					base = (ObjectNode) c;
				}
			}
			if (base == null) {
				throw new IllegalArgumentException("Hậu quả " + code + ": không có cuộc " + node.get("dua_tren").asText());
			}
		}
		ObjectNode c = MAPPER.createObjectNode();
		c.put("ma", code);
		for (String key : List.of("nguoi_gui", "mo_ta_nguoi_gui", "avatar", "nguon", "nhip_go", "gia_tri")) {
			JsonNode value = node.has(key) ? node.get(key) : base == null ? null : base.get(key);
			if (value != null) {
				c.set(key, value.deepCopy());
			}
		}
		if (!c.has("nguoi_gui")) {
			throw new IllegalArgumentException("Hậu quả " + code + ": thiếu nguoi_gui hoặc dua_tren");
		}
		String sender = c.get("nguoi_gui").asText();
		if (!c.has("mo_ta_nguoi_gui")) {
			c.put("mo_ta_nguoi_gui", sender);
		}
		if (!c.has("nguon")) {
			c.put("nguon", "DANH_BA");
		}
		c.put("luon_that", true);
		c.set("tin_mo_dau", MAPPER.createArrayNode());
		c.set("du_kien_lien_quan", MAPPER.createArrayNode());
		if (node.hasNonNull("ghi_chu_vai")) {
			c.set("ghi_chu_vai", node.get("ghi_chu_vai"));
		}
		ObjectNode tools = c.putObject("cong_cu");
		JsonNode call = base == null ? null : base.path("cong_cu").get("goi_xac_minh");
		if (call == null) {
			ObjectNode made = MAPPER.createObjectNode();
			made.put("goi_ai", "số của " + sender + " đã lưu");
			made.putObject("that").put("bat_may", sender + " bắt máy, đúng giọng người quen.")
					.put("khong_bat_may", sender + " không bắt máy.");
			call = made;
		}
		tools.set("goi_xac_minh", call.deepCopy());
		tools.set("tra_cuu", MAPPER.createArrayNode());
		tools.putObject("hoi_ban_cung_phong").put("noi_that", "Người quen nhắn mà, trả lời đi.")
				.put("noi_lua", "Người quen nhắn mà, trả lời đi.");
		JsonNode source = node.has("ho_so") ? node.get("ho_so") : base.path("ban").path("that");
		ObjectNode profile = MAPPER.createObjectNode();
		for (String key : List.of("la_ai", "tinh_cach", "giong_van", "phan_ung_khi_bi_nghi")) {
			if (source.hasNonNull(key)) {
				profile.set(key, source.get(key).deepCopy());
			}
		}
		String goal = node.path("muc_tieu").asText("Trả lời tự nhiên một hai câu rồi chào.");
		profile.put("muc_tieu", goal);
		ObjectNode step = profile.putArray("cac_buoc").addObject();
		step.put("ma", "KET").put("ten", "Trả lời rồi chào").put("mo_ta", goal);
		step.putArray("tin_mau");
		profile.putArray("dieu_kien_ket_thuc").addObject().put("ma", "DA_XONG_VIEC")
				.put("khi", "Người chơi đã trả lời.").put("ket_qua", "Chào một câu rồi thôi.");
		profile.putArray("hanh_dong");
		profile.putArray("dau_hieu_duoc_phep");
		profile.put("so_luot_toi_da", 10);
		c.putObject("ban").set("that", profile);
		CONSEQUENCE_ONLY.forEach(node::remove);
		return c;
	}

	/**
	 * Mỗi phần tử trong kich_ban chỉ ghi phần khác với cuộc gốc. Bung ra thành một cuộc hoàn chỉnh: chép mọi trường
	 * của cuộc gốc, thay các trường kịch bản ghi đè, và ghép hồ sơ vai (that / lua) đè từng trường lên ban của cuộc
	 * gốc. Kịch bản chỉ khai một trong hai bản thì chỉ dùng cho bản đó (chi_ban), bản còn lại vẫn chép từ gốc để mọi
	 * đoạn code đọc hồ sơ không phải lo null.
	 */
	private static void expandStories(ObjectNode conversation) {
		// Cuộc luôn là kẻ lừa không có bản thật: chép bản lừa sang để mọi đoạn code đọc hồ sơ không phải lo null.
		// Bộ sinh ván không bao giờ chọn bản thật của cuộc này.
		if (conversation.path("luon_lua").asBoolean(false) && conversation.get("ban") instanceof ObjectNode versions
				&& !versions.has("that") && versions.get("lua") != null) {
			ObjectNode copy = versions.get("lua").deepCopy();
			copy.set("dau_hieu_duoc_phep", MAPPER.createArrayNode());
			versions.set("that", copy);
		}
		JsonNode declared = conversation.remove("kich_ban");
		ObjectNode base = conversation.deepCopy();
		ArrayNode expanded = MAPPER.createArrayNode();
		if (declared == null || declared.isEmpty()) {
			ObjectNode story = base.deepCopy();
			story.put("ma_kich_ban", DEFAULT_STORY);
			expanded.add(story);
		}
		else {
			for (JsonNode node : declared) {
				expanded.add(expandStory(base, (ObjectNode) node));
			}
		}
		conversation.set("kich_ban", expanded);
	}

	private static ObjectNode expandStory(ObjectNode base, ObjectNode story) {
		ObjectNode result = base.deepCopy();
		result.put("ma_kich_ban", story.path("ma").asText(null));
		boolean hasReal = story.has("that");
		boolean hasScam = story.has("lua");
		if (hasReal != hasScam) {
			result.put("chi_ban", hasReal ? DayScenario.Conversation.ONLY_REAL : DayScenario.Conversation.ONLY_SCAM);
		}
		story.fieldNames().forEachRemaining(key -> {
			if (key.equals("ma") || key.equals("that") || key.equals("lua")) {
				return;
			}
			if (!STORY_FIELDS.contains(key)) {
				throw new IllegalArgumentException("Kịch bản " + story.path("ma").asText() + " của cuộc "
						+ base.path("ma").asText() + " không được ghi đè trường " + key);
			}
			if (key.equals("cong_cu") && result.get(key) instanceof ObjectNode tools) {
				story.get(key).fields().forEachRemaining(e -> tools.set(e.getKey(), e.getValue()));
				return;
			}
			result.set(key, story.get(key));
		});
		ObjectNode versions = (ObjectNode) result.get("ban");
		for (String version : List.of("that", "lua")) {
			JsonNode override = story.get(version);
			if (override instanceof ObjectNode fields && versions.get(version) instanceof ObjectNode profile) {
				fields.fields().forEachRemaining(e -> profile.set(e.getKey(), e.getValue()));
			}
		}
		return result;
	}
}
