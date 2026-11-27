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
			"chi_ngay", "tin_mo_dau_cham", "bang_chung_mau_thuan");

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
			"nguoi_ngoai_doi", "vat_the", "dau_hieu", "cong_cu");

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
		for (JsonNode conversation : copy.withArray("cuoc_tro_chuyen")) {
			expandStories((ObjectNode) conversation);
		}
		return MAPPER.treeToValue(copy, DayScenario.class);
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
