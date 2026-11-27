package vn.dungdebilua.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Mọi tên miền trong dữ liệu kịch bản phải dùng đuôi dành riêng .example (RFC 2606), kể cả tên miền "chính thức"
 * của các tổ chức hư cấu, để không trỏ nhầm tới một trang có thật mà ai cũng đăng ký được.
 */
class ScenarioDomainTest {

	/** Chuỗi trông như tên miền: các nhãn chữ thường, số, gạch ngang nối bằng dấu chấm, nhãn cuối là chữ. */
	private static final Pattern DOMAIN = Pattern
			.compile("(?<![\\p{L}\\p{N}_./-])((?:[a-z0-9-]+\\.)+[a-z]{2,})(?![\\p{L}\\p{N}_-])");

	@Test
	void everyDomainInScenarioEndsWithExample() throws Exception {
		JsonNode root;
		root = vn.dungdebilua.scenario.ScenarioLoader.composed("khang");
		List<String> domains = new ArrayList<>();
		collect(root, domains);
		assertThat(domains).as("kịch bản phải có link để test này có ý nghĩa").isNotEmpty();
		assertThat(domains).allSatisfy(domain -> assertThat(domain).endsWith(".example"));
	}

	@Test
	void patternCatchesRealLookingDomains() {
		List<String> found = new ArrayList<>();
		collect(new com.fasterxml.jackson.databind.node.TextNode(
				"Mở enbac.vn/tra-cuu hoặc giaolai-don.top, số 1.200.000 đ, {TK_CU.so}, ke-lua-dao/lua_hr.png, anh.png"), found);
		assertThat(found).containsExactly("enbac.vn", "giaolai-don.top");
	}

	private static void collect(JsonNode node, List<String> out) {
		if (node.isTextual()) {
			Matcher m = DOMAIN.matcher(node.asText());
			while (m.find()) {
				if (!m.group(1).matches(".*\\.(png|svg|jpg|jpeg|webp|gif)")) {
					out.add(m.group(1));
				}
			}
		}
		node.forEach(child -> collect(child, out));
	}
}
