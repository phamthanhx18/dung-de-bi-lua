package vn.dungdebilua.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Action;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.DayScenario.RoleSign;
import vn.dungdebilua.scenario.DayScenario.VerificationPath;
import vn.dungdebilua.scenario.ScenarioLoader;
import vn.dungdebilua.scenario.ScenarioValidator;

class GameGeneratorTest {

	private static final int SEED_COUNT = 100;

	private final DayScenario scenario = ScenarioLoader.load("khang");
	private final List<GameSetup> games = LongStream.range(0, SEED_COUNT)
			.mapToObj(seed -> GameGenerator.generate(scenario, seed)).toList();

	@Test
	void sameSeedGivesSameGame() {
		for (long seed : new long[] { 0, 7, 42, -1, Long.MAX_VALUE }) {
			assertThat(GameGenerator.generate(scenario, seed)).isEqualTo(GameGenerator.generate(scenario, seed));
		}
		assertThat(new HashSet<>(games)).hasSizeGreaterThan(SEED_COUNT * 9 / 10);
	}

	@Test
	void everyGameHasZeroToThreeScamsAndMotherIsAlwaysReal() {
		// Cuộc của các hậu quả nằm sau cùng, luôn là người thật.
		List<String> order = java.util.stream.Stream.concat(scenario.conversations().stream().map(Conversation::code),
				scenario.consequences().stream().map(c -> c.definition().code())).toList();
		for (GameSetup game : games) {
			assertThat(game.scamCount()).as("seed %d", game.seed()).isBetween(0L, 3L);
			assertThat(game.conversations().keySet()).containsExactlyElementsOf(order);
			assertThat(game.conversation("ME").scam()).isFalse();
			scenario.consequences().forEach(c -> assertThat(game.conversation(c.code()).scam()).isFalse());
		}
	}

	@Test
	void hundredSeedsAreVaried() {
		assertThat(games).extracting(GameSetup::scamCount).contains(1L, 2L, 3L).doesNotContain(0L);
		// Mẹ luôn gửi gói đồ (co_dinh): tin mở đầu của Mẹ không được báo trước chuyện shipper thật hay giả.
		assertThat(games).extracting(g -> g.truth().get("GUI_DO")).containsOnly(new FactValue.Bool(true));
		for (Conversation c : scenario.conversations()) {
			if (!c.alwaysReal() && c.onDay(1)) {
				assertThat(games).as(c.code()).extracting(g -> g.conversation(c.code()).scam())
						.contains(true, false);
			}
		}
	}

	@Test
	void scamDrawsThreeToFourSignsAndKnowsOnlyPartOfTheTruth() {
		for (GameSetup game : games) {
			for (ConversationSetup setup : game.conversations().values()) {
				RoleProfile real = game.definition(setup.code()).versions().real();
				if (!setup.scam()) {
					assertThat(setup.knownFacts()).isEmpty();
					assertThat(setup.wrongGuesses()).isEmpty();
					assertThat(setup.signs())
							.containsExactlyElementsOf(real.allowedSigns().stream().map(RoleSign::code).toList());
					assertThat(setup.actions())
							.containsExactlyElementsOf(real.actions().stream().map(Action::code).toList());
					continue;
				}
				String label = "seed " + game.seed() + " cuộc " + setup.code();
				RoleProfile scam = game.definition(setup.code()).versions().scam();
				List<String> pool = scam.signPool().stream().map(RoleSign::code).toList();
				List<String> always = scam.signPool().stream().filter(RoleSign::isAlways).map(RoleSign::code)
						.toList();
				assertThat(setup.signs()).as(label).hasSizeBetween(3, 4).doesNotHaveDuplicates().isSubsetOf(pool)
						.containsAll(always);

				assertThat(setup.knownFacts()).as(label).isSubsetOf(scam.knowableFacts())
						.isSubsetOf(game.truth().keySet());
				assertThat(setup.knownFacts().size()).as(label).isLessThanOrEqualTo(scam.knownCount().max());

				// Điều không biết thì có sẵn một giá trị sai để nói, và nó phải sai thật.
				for (String code : scam.knowableFacts()) {
					if (game.truth().containsKey(code) && !setup.knownFacts().contains(code)) {
						assertThat(setup.wrongGuesses().get(code)).as(label + " " + code).isNotNull()
								.isNotEqualTo(game.truth().get(code));
					}
					else {
						assertThat(setup.wrongGuesses()).as(label).doesNotContainKey(code);
					}
				}

				// Hành động chỉ dùng được khi dấu hiệu đi kèm đã được rút, và luôn còn một cách để mất tiền.
				Map<String, Action> actions = new HashMap<>();
				scam.actions().forEach(a -> actions.put(a.code(), a));
				assertThat(setup.actions()).as(label).allSatisfy(code -> {
					String required = actions.get(code).requiresSign();
					assertThat(required == null || setup.signs().contains(required)).isTrue();
				}).anyMatch(code -> !actions.get(code).legit());
			}
		}
	}

	@Test
	void everyScamAlwaysHasAVerificationPath() {
		int scamTotal = 0;
		for (GameSetup game : games) {
			assertThat(game.attempt()).as("kịch bản gốc không bao giờ phải sinh lại").isZero();
			for (ConversationSetup setup : game.conversations().values()) {
				if (!setup.scam()) {
					assertThat(setup.openPaths()).isEmpty();
					continue;
				}
				scamTotal++;
				String label = "seed " + game.seed() + " cuộc " + setup.code();
				assertThat(setup.openPaths()).as(label).isNotEmpty();
				// Tự kiểm lại từng đường, không dựa vào VerificationChecker.
				Conversation c = setup.definition();
				for (String pathCode : setup.openPaths()) {
					// Cách ngoài đời (đọc bảng, gặp tận mặt) đang mở thì luôn vạch được kẻ lừa.
					boolean isPath = c.versions().scam().verificationPaths().stream()
							.anyMatch(p -> p.code().equals(pathCode));
					if (!isPath) {
						var world = c.verificationWays().stream().filter(w -> w.code().equals(pathCode))
								.findFirst().orElseThrow();
						assertThat(VerificationChecker.worldWay(world)).as(label + " " + pathCode).isTrue();
						assertThat(setup.openWays()).as(label + " " + pathCode).contains(pathCode);
						continue;
					}
					VerificationPath path = c.versions().scam().verificationPaths().stream()
							.filter(p -> p.code().equals(pathCode)).findFirst().orElseThrow();
					var channel = scenario.channels().stream().filter(ch -> ch.code().equals(path.channel()))
							.findFirst().orElseThrow();
					// Gọi điện, hỏi Phúc chỉ chắc chắn khi cách đó mở trong ván; tra cứu thì mục đó không bị đóng.
					switch (String.valueOf(channel.tool())) {
						case "TRA_CUU" -> assertThat(c.tools().lookups()).as(label + " " + pathCode)
								.anyMatch(l -> l.channel().equals(path.channel())
										&& OpenWays.lookupOpen(c, setup.openWays(), l.code()));
						case "GOI_XAC_MINH" -> assertThat(OpenWays.callOpen(c, setup.openWays())).as(label + " " + pathCode).isTrue();
						case "HOI_BAN_CUNG_PHONG" -> assertThat(OpenWays.roommateOpen(c, setup.openWays())).as(label + " " + pathCode).isTrue();
						default -> assertThat(channel.reliable()).as(label + " " + pathCode).isTrue();
					}
					if (path.fact() != null) {
						assertThat(game.truth()).as(label + " " + pathCode).containsKey(path.fact());
						assertThat(setup.knownFacts()).as(label + " " + pathCode).doesNotContain(path.fact());
					}
				}
			}
		}
		assertThat(scamTotal).isGreaterThan(SEED_COUNT);
	}

	@Test
	void truthOfTheDayIsConsistent() {
		for (GameSetup game : games) {
			String label = "seed " + game.seed();
			boolean motherSent = ((FactValue.Bool) game.truth().get("GUI_DO")).value();
			if (motherSent) {
				assertThat(game.truth()).as(label).containsKeys("MA_DON", "MON_DO");
				assertThat(game.absentFacts()).as(label).isEmpty();
				assertThat(((FactValue.Text) game.truth().get("MA_DON")).value()).matches("EB\\d{8}");
			}
			else {
				// Mẹ không gửi thì không có mã đơn, và shipper chắc chắn là lừa.
				assertThat(game.truth()).as(label).doesNotContainKeys("MA_DON", "MON_DO");
				assertThat(game.absentFacts()).as(label).containsExactlyInAnyOrder("MA_DON", "MON_DO");
				assertThat(game.conversation("SHIPPER").scam()).as(label).isTrue();
			}

			// Cô Sáu thật đổi tài khoản chỉ trong kịch bản DOI_TK; cô Sáu giả, hoặc cô chỉ gửi lại số, thì tài khoản
			// thật vẫn là số cũ.
			FactValue oldAccount = game.truth().get("TK_CU_CO_SAU");
			FactValue realAccount = game.truth().get("TK_THAT_CO_SAU");
			if (game.conversation("CO_SAU").scam() || !game.conversation("CO_SAU").story().equals("DOI_TK")) {
				assertThat(realAccount).as(label).isEqualTo(oldAccount);
			}
			else {
				assertThat(((FactValue.Account) realAccount).number()).as(label)
						.isNotEqualTo(((FactValue.Account) oldAccount).number());
			}
			assertThat(game.truth()).as(label).containsKeys("NGAY_DONG_LAN_TRUOC", "TUAN_O_DAU");

			// Tài khoản của kẻ lừa không bao giờ trùng số với một tài khoản thật.
			Set<String> realNumbers = new HashSet<>();
			game.truth().values().forEach(v -> {
				if (v instanceof FactValue.Account account) {
					realNumbers.add(account.number());
				}
			});
			for (ConversationSetup setup : game.conversations().values()) {
				if (setup.scam()) {
					FactValue.Account scamAccount = (FactValue.Account) setup.ownValues().get("TK_LUA");
					assertThat(scamAccount.number()).as(label).matches("\\d{10}").isNotIn(realNumbers);
					assertThat(scamAccount.bank()).isEqualTo("Ngân hàng Hải Âu");
				}
			}
		}
	}

	@Test
	void allPlaceholdersFillWithoutLeakingTruthToScammer() throws Exception {
		for (GameSetup game : games) {
			for (ConversationSetup setup : game.conversations().values()) {
				Conversation c = game.definition(setup.code());
				String label = "seed " + game.seed() + " cuộc " + setup.code();

				// Hồ sơ vai điền bằng view của vai: kẻ lừa mà nhắc tới điều mình không biết thì fill ném lỗi.
				List<String> roleTexts = new ArrayList<>();
				roleTexts.add(ScenarioLoader.MAPPER
						.writeValueAsString(setup.scam() ? c.versions().scam() : c.versions().real()));
				if (c.openingVariants() != null) {
					c.openingVariants().stream().filter(v -> game.matches(v.when()))
							.forEach(v -> roleTexts.addAll(v.messages()));
				}
				for (String text : roleTexts) {
					String filled = TemplateFiller.fill(text, game.roleView(setup.code()));
					assertThat(ScenarioValidator.PLACEHOLDER.matcher(filled).find()).as(label).isFalse();
				}

				// Kết quả công cụ điền bằng view của trò chơi.
				var tools = c.tools();
				var call = setup.scam() ? tools.call().scam() : tools.call().real();
				List<String> toolTexts = new ArrayList<>(List.of(call.answered(), call.unanswered(),
						tools.roommate().saysReal(), tools.roommate().saysScam()));
				tools.lookups().forEach(l -> toolTexts.add(setup.scam() ? l.scam() : l.real()));
				for (String text : toolTexts) {
					String filled = TemplateFiller.fill(text, game.toolView(setup.code()));
					assertThat(ScenarioValidator.PLACEHOLDER.matcher(filled).find()).as(label).isFalse();
					assertThat(filled).as(label).doesNotContain(TemplateFiller.ABSENT_TEXT);
				}

				if (setup.scam()) {
					Set<String> visible = game.roleView(setup.code()).values().keySet();
					Set<String> allowed = new HashSet<>(setup.ownValues().keySet());
					allowed.addAll(setup.knownFacts());
					assertThat(visible).as(label).isEqualTo(allowed);
				}
			}
		}
	}

	@Test
	void templateFillerFillsAndRejectsHiddenFacts() {
		FactView view = new FactView(
				Map.of("TK", new FactValue.Account("0123456789", "LE ANH TUAN", "Ngân hàng Bến Sông"), "NOI",
						new FactValue.Text("ở thư viện")),
				Set.of("MA_DON"));
		assertThat(TemplateFiller.fill("Tớ {NOI}, số {TK.so} tại {TK.ngan_hang} tên {TK.chu}. Mã {MA_DON}.", view))
				.isEqualTo("Tớ ở thư viện, số 0123456789 tại Ngân hàng Bến Sông tên LE ANH TUAN. Mã (không có).");
		assertThat(TemplateFiller.fill("{TK}", view))
				.isEqualTo("0123456789, Ngân hàng Bến Sông, chủ tài khoản LE ANH TUAN");
		assertThat(TemplateFiller.references("{NOI} {TK.so} {TK}")).containsExactly("NOI", "TK");
		assertThatThrownBy(() -> TemplateFiller.fill("{BI_MAT}", view)).hasMessageContaining("{BI_MAT}");
		assertThatThrownBy(() -> TemplateFiller.fill("{NOI.so}", view)).hasMessageContaining("{NOI.so}");
	}

	/**
	 * Làm hỏng kịch bản để ràng buộc có thể bị vi phạm: bản lừa của Tuấn chỉ còn hai đường kiểm chứng
	 * dựa trên dữ kiện, và kẻ lừa có thể biết cả hai. Bộ sinh phải loại các ván đó và sinh lại.
	 */
	@Test
	void regeneratesWhenAScamHasNoVerificationPathLeft() throws Exception {
		ObjectNode root;
		root = vn.dungdebilua.scenario.ScenarioLoader.composed("khang");
		ObjectNode scam = (ObjectNode) root.get("cuoc_tro_chuyen").get(5).get("ban").get("lua");
		ArrayNode paths = (ArrayNode) scam.get("duong_kiem_chung");
		for (int i = paths.size() - 1; i >= 0; i--) {
			if (!paths.get(i).has("du_kien")) {
				paths.remove(i);
			}
		}
		((ObjectNode) scam.get("so_biet")).put("toi_thieu", 0).put("toi_da", 2);
		// Gặp Tuấn ngoài đời cũng là một đường không cần dữ kiện: bỏ luôn.
		ObjectNode tuanNode = (ObjectNode) root.get("cuoc_tro_chuyen").get(5);
		java.util.List<ArrayNode> wayLists = new java.util.ArrayList<>();
		wayLists.add((ArrayNode) tuanNode.get("cach_kiem_chung"));
		tuanNode.get("kich_ban").forEach(k -> {
			if (k.has("cach_kiem_chung")) {
				wayLists.add((ArrayNode) k.get("cach_kiem_chung"));
			}
		});
		for (ArrayNode list : wayLists) {
			for (int i = list.size() - 1; i >= 0; i--) {
				if (list.get(i).get("hanh_dong").asText().startsWith("GAP:")) {
					list.remove(i);
				}
			}
		}
		DayScenario broken = ScenarioLoader.fromTree(root);

		int retries = 0;
		for (long seed = 0; seed < SEED_COUNT; seed++) {
			GameSetup game = GameGenerator.generate(broken, seed);
			retries += game.attempt();
			ConversationSetup tuan = game.conversation("TUAN");
			if (tuan.scam()) {
				assertThat(tuan.openPaths()).as("seed %d", seed).isNotEmpty();
				assertThat(tuan.knownFacts()).as("seed %d", seed).hasSizeLessThan(2);
			}
		}
		assertThat(retries).as("phải có seed rơi vào trường hợp bị loại").isPositive();
	}
}
