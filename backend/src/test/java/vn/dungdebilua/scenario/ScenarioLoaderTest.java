package vn.dungdebilua.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;

class ScenarioLoaderTest {

	private final DayScenario khang = ScenarioLoader.load("khang");

	@Test
	void contextMatchesBrief() {
		assertThat(khang.context().weekday()).isEqualTo("Thứ Năm");
		assertThat(khang.context().balance()).isEqualTo(1_247_000);
		assertThat(khang.context().rent()).isEqualTo(1_200_000);
	}

	@Test
	void sixConversationsInDayOrder() {
		// Giờ tới của từng cuộc nằm ở game.time.mode.* (xem TimeRulesTest).
		assertThat(khang.conversations()).extracting(Conversation::code)
				.containsExactly("ME", "LOP_TRUONG", "CO_SAU", "SHIPPER", "TUYEN_DUNG", "TUAN", "TRA_NO", "GIA_SU",
						"HOAN_TIEN", "CO_SAU_GIA", "CAN_BO");
		assertThat(khang.conversations()).filteredOn(c -> c.onDay(1)).extracting(Conversation::code)
				.containsExactly("ME", "LOP_TRUONG", "CO_SAU", "SHIPPER", "TUYEN_DUNG", "TUAN");
	}

	@Test
	void onlyMotherIsAlwaysRealOthersHaveTwoVersions() {
		for (Conversation c : khang.conversations()) {
			if (c.code().equals("ME")) {
				assertThat(c.alwaysReal()).isTrue();
				assertThat(c.versions().scam()).isNull();
			}
			else {
				assertThat(c.alwaysReal()).isFalse();
				assertThat(c.versions().real()).isNotNull();
				assertThat(c.versions().scam()).isNotNull();
				assertThat(c.openingMessages()).hasSizeBetween(2, 3);
			}
		}
	}

	@Test
	void scamVersionsHaveAboutTenSignsAndDrawThreeToFour() {
		for (Conversation c : khang.conversations()) {
			RoleProfile scam = c.versions().scam();
			if (scam == null) {
				continue;
			}
			assertThat(scam.signPool()).as(c.code()).hasSizeBetween(8, 12);
			assertThat(scam.signDrawCount().min()).isEqualTo(3);
			assertThat(scam.signDrawCount().max()).isEqualTo(4);
			assertThat(scam.verificationPaths()).as(c.code()).isNotEmpty();
		}
	}

	@Test
	void someRealVersionsAllowSigns() {
		long realVersionsWithSigns = khang.conversations().stream()
				.filter(c -> !c.versions().real().allowedSigns().isEmpty()).count();
		assertThat(realVersionsWithSigns).isGreaterThanOrEqualTo(3);
	}

	@Test
	void attachmentsAndReportAvatarsExistInArtExport() {
		Path export = Path.of("..", "art", "export");
		Assumptions.assumeTrue(Files.isDirectory(export), "Không chạy từ thư mục backend/ của repo");
		List<String> paths = new ArrayList<>();
		for (Conversation c : khang.conversations()) {
			RoleProfile scam = c.versions().scam();
			if (scam == null) {
				continue;
			}
			paths.add(scam.reportAvatar());
			scam.signPool().stream().filter(sign -> sign.attachment() != null)
					.forEach(sign -> paths.add(sign.attachment()));
		}
		assertThat(paths).isNotEmpty().allSatisfy(p -> assertThat(export.resolve(p)).exists());
	}

	// Các bài dưới đây cố tình làm hỏng dữ liệu để chắc rằng bộ kiểm tra bắt được.

	@Test
	void detectsSignCodeMissingFromCatalog() throws Exception {
		ObjectNode root = readRoot();
		((ObjectNode) scamVersion(root, 1).get("ro_dau_hieu").get(1)).put("ma", "DH_KHONG_TON_TAI");
		assertThat(errors(root)).anyMatch(e -> e.contains("DH_KHONG_TON_TAI"));
	}

	@Test
	void detectsPlaceholderPointingToUnknownFact() throws Exception {
		ObjectNode root = readRoot();
		((ObjectNode) scamVersion(root, 2)).put("muc_tieu", "Lấy tiền qua {TK_KHONG_CO}");
		assertThat(errors(root)).anyMatch(e -> e.contains("{TK_KHONG_CO}"));
	}

	@Test
	void detectsScamVersionWithoutReliableVerificationPath() throws Exception {
		ObjectNode root = readRoot();
		ObjectNode scam = (ObjectNode) scamVersion(root, 5);
		// Chỉ để lại các đường không chắc chắn (gọi điện, hỏi bạn cùng phòng).
		ArrayNode paths = (ArrayNode) scam.get("duong_kiem_chung");
		for (int i = paths.size() - 1; i >= 0; i--) {
			String channel = paths.get(i).get("kenh").asText();
			if (!channel.equals("GOI_NGUOI_THAT") && !channel.equals("HOI_BAN_CUNG_PHONG")) {
				paths.remove(i);
			}
		}
		assertThat(errors(root)).anyMatch(e -> e.contains("đường kiểm chứng chắc chắn"));
	}

	@Test
	void detectsScammerKnowingEveryVerifiableFact() throws Exception {
		ObjectNode root = readRoot();
		ObjectNode scam = (ObjectNode) scamVersion(root, 4);
		// Bỏ đường không phụ thuộc dữ kiện, rồi cho kẻ lừa biết cả hai dữ kiện còn lại.
		ArrayNode paths = (ArrayNode) scam.get("duong_kiem_chung");
		for (int i = paths.size() - 1; i >= 0; i--) {
			if (!paths.get(i).has("du_kien")) {
				paths.remove(i);
			}
		}
		((ObjectNode) scam.get("so_biet")).put("toi_da", 2);
		assertThat(errors(root)).anyMatch(e -> e.contains("đường kiểm chứng chắc chắn"));
	}

	@Test
	void detectsBrokenSituationFrame() throws Exception {
		ObjectNode root = readRoot();
		ObjectNode thao = (ObjectNode) root.get("cuoc_tro_chuyen").get(1);
		ArrayNode ways = (ArrayNode) thao.get("cach_kiem_chung");
		ways.remove(4);
		ways.remove(3);
		ways.remove(2);
		((ObjectNode) ways.get(0)).put("hanh_dong", "TRA_CUU:KHONG_CO");
		((ObjectNode) thao.get("ban").get("lua")).remove("quyet_dinh_dung");
		((ObjectNode) thao.get("ban").get("that").get("quyet_dinh_dung").get(0)).put("hanh_dong", "CK_KHONG_CO");
		((ObjectNode) root.get("cuoc_tro_chuyen").get(0)).putObject("yeu_cau").put("loai", "CHUYEN_TIEN").put("mo_ta", "x");
		assertThat(errors(root)).anyMatch(e -> e.contains("cach_kiem_chung cần 3 đến 5"))
				.anyMatch(e -> e.contains("KHONG_CO"))
				.anyMatch(e -> e.contains("bản lừa: thiếu quyet_dinh_dung"))
				.anyMatch(e -> e.contains("CK_KHONG_CO"))
				.anyMatch(e -> e.contains("cuộc làm quen"));
	}

	@Test
	void everySituationHasAFrameExceptTheWarmUp() {
		for (var c : khang.conversations()) {
			assertThat(c.scored()).as(c.code()).isEqualTo(!c.alwaysReal());
		}
	}

	@Test
	void rejectsUnknownJsonField() throws Exception {
		ObjectNode root = readRoot();
		root.put("truong_go_nham", 1);
		assertThatThrownBy(() -> ScenarioLoader.fromTree(root))
				.hasMessageContaining("truong_go_nham");
	}

	private static ObjectNode readRoot() throws Exception {
		return vn.dungdebilua.scenario.ScenarioLoader.composed("khang");
	}

	private static JsonNode scamVersion(ObjectNode root, int conversationIndex) {
		return root.get("cuoc_tro_chuyen").get(conversationIndex).get("ban").get("lua");
	}

	private static List<String> errors(ObjectNode root) throws Exception {
		return ScenarioValidator.validate(ScenarioLoader.fromTree(root));
	}
}
