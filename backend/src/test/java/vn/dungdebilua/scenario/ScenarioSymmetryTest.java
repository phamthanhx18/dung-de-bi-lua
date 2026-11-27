package vn.dungdebilua.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Bản thật và bản lừa của cùng một người gửi phải giống nhau về những gì người chơi nhìn thấy được qua cấu trúc
 * (số lượt tối đa, có nhắn giục, có phản ứng khi quá hạn), để cách cuộc trò chuyện diễn ra không tiết lộ đáp án.
 */
class ScenarioSymmetryTest {

	private static final String[] SHARED_SHAPE = { "so_luot_toi_da", "tin_giuc", "khi_qua_han" };

	@Test
	void realAndScamVersionsHaveTheSameVisibleShape() throws Exception {
		JsonNode root;
		root = vn.dungdebilua.scenario.ScenarioLoader.composed("khang");
		for (JsonNode conversation : root.get("cuoc_tro_chuyen")) {
			JsonNode real = conversation.path("ban").path("that");
			JsonNode scam = conversation.path("ban").path("lua");
			if (real.isMissingNode() || scam.isMissingNode()) {
				continue;
			}
			String code = conversation.get("ma").asText();
			for (String field : SHARED_SHAPE) {
				assertThat(scam.has(field)).as(code + ": " + field + " phải có ở cả hai bản hoặc không bản nào")
						.isEqualTo(real.has(field));
			}
			assertThat(scam.path("so_luot_toi_da").asInt()).as(code + ": số lượt tối đa")
					.isEqualTo(real.path("so_luot_toi_da").asInt());
		}
	}
}
