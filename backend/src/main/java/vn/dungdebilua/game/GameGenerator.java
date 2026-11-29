package vn.dungdebilua.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Action;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.Fact;
import vn.dungdebilua.scenario.DayScenario.FactType;
import vn.dungdebilua.scenario.DayScenario.IntRange;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.DayScenario.RoleSign;

/** Sinh một ván chơi từ kịch bản và seed. Cùng kịch bản, cùng seed thì luôn ra cùng một ván. */
public final class GameGenerator {

	/** Số cuộc tối đa chuyển sang bản lừa trong một ngày. */
	public static final int MAX_SCAMS = 3;

	private static final int MAX_ATTEMPTS = 50;

	private GameGenerator() {
	}

	/**
	 * Luật riêng của ngày chơi.
	 *
	 * @param day            số ngày, để lọc kịch bản chi_ngay
	 * @param forceReal      các cuộc luôn chạy bản thật hôm nay (người thật trong trường hợp lai)
	 * @param minScams       số cuộc tối thiểu chuyển sang bản lừa (không tính cuộc luon_lua): ngày không có vụ lừa
	 *                       nào thì hụt hẫng
	 * @param maxScams       số cuộc tối đa chuyển sang bản lừa, không tính cuộc luon_lua
	 * @param contradictions số tình huống có bằng chứng mâu thuẫn
	 */
	public record Options(int day, Set<String> forceReal, int minScams, int maxScams, int contradictions) {

		public static final Options DAY_ONE = new Options(1, Set.of(), 1, MAX_SCAMS, 0);
	}

	/** Ván có đủ mọi cuộc trò chuyện của Ngày 1 (Ngày đầy đủ). */
	public static GameSetup generate(DayScenario scenario, long seed) {
		return generate(scenario, seed, scenario.conversations().stream().filter(c -> c.onDay(1))
				.map(Conversation::code).collect(java.util.stream.Collectors.toSet()));
	}

	/**
	 * @param included các cuộc có mặt trong chế độ chơi này; chỉ chúng mới có thể rơi vào bản lừa.
	 *                 Với đủ mọi cuộc thì kết quả trùng với generate(scenario, seed).
	 */
	public static GameSetup generate(DayScenario scenario, long seed, Set<String> included) {
		return generate(scenario, seed, included, Options.DAY_ONE);
	}

	public static GameSetup generate(DayScenario scenario, long seed, Set<String> included, Options options) {
		for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
			GameSetup setup = tryGenerate(scenario, seed, attempt, included, options);
			if (setup != null) {
				return setup;
			}
		}
		throw new IllegalStateException("Không sinh được ván hợp lệ từ seed " + seed + " sau " + MAX_ATTEMPTS
				+ " lần thử; kiểm tra lại kịch bản " + scenario.code());
	}

	/** Trả về null nếu ván vừa sinh vi phạm ràng buộc, để người gọi thử lại với seed dẫn xuất. */
	private static GameSetup tryGenerate(DayScenario scenario, long seed, int attempt, Set<String> included,
			Options options) {
		Random random = new Random(mix(seed + attempt * 0x9E3779B97F4A7C15L));
		ValueFactory factory = new ValueFactory(scenario, random);

		// 1. Chọn minScams đến maxScams cuộc chuyển sang bản lừa.
		List<String> candidates = new ArrayList<>(scenario.conversations().stream()
				.filter(c -> included.contains(c.code()) && !c.alwaysReal() && !c.alwaysScam()
						&& !options.forceReal().contains(c.code()) && c.versions().scam() != null
						&& c.stories().stream().anyMatch(story -> story.offers(true) && story.onDay(options.day())))
				.map(Conversation::code).toList());
		int most = Math.min(options.maxScams(), candidates.size());
		int least = Math.min(options.minScams(), most);
		int scamCount = least + random.nextInt(most - least + 1);
		Collections.shuffle(candidates, random);
		Set<String> scams = new HashSet<>(candidates.subList(0, scamCount));
		// Kẻ lừa trà trộn vào ít nhất một việc bắt buộc trong ngày (viec_trong_ngay): đổi một cuộc lừa sang việc đó,
		// giữ nguyên số cuộc lừa.
		List<String> taskCandidates = candidates.stream()
				.filter(code -> scenario.conversations().stream()
						.anyMatch(c -> c.code().equals(code) && c.task() != null)).toList();
		if (scamCount > 0 && !taskCandidates.isEmpty() && scams.stream().noneMatch(taskCandidates::contains)) {
			List<String> current = new ArrayList<>(scams);
			Collections.sort(current);
			scams.remove(current.get(random.nextInt(current.size())));
			scams.add(taskCandidates.get(random.nextInt(taskCandidates.size())));
		}
		// Trùm cuối và kẻ giả mạo trong trường hợp lai luôn là kẻ lừa.
		scenario.conversations().stream().filter(c -> c.alwaysScam() && included.contains(c.code()))
				.forEach(c -> scams.add(c.code()));

		// 2. Chọn kịch bản cho từng cuộc, trong các kịch bản dùng được cho bản đã rút.
		Map<String, Conversation> stories = new LinkedHashMap<>();
		for (Conversation conversation : scenario.conversations()) {
			boolean scam = scams.contains(conversation.code());
			// Cuộc không có mặt hôm nay thì không lọc theo ngày: nó chỉ cần một kịch bản bất kỳ để có hồ sơ.
			int day = included.contains(conversation.code()) ? options.day() : -1;
			List<Conversation> choices = conversation.stories().stream()
					.filter(st -> st.offers(scam) && (day < 0 || st.onDay(day))).toList();
			if (choices.isEmpty()) {
				throw new IllegalStateException("Cuộc " + conversation.code() + " không có kịch bản cho bản "
						+ (scam ? "lừa" : "thật") + " ở ngày " + options.day());
			}
			// Chỉ một lựa chọn thì không rút, để ván sinh từ kịch bản cũ không đổi theo seed.
			stories.put(conversation.code(), choices.size() == 1 ? choices.get(0)
					: choices.get(random.nextInt(choices.size())));
		}

		// 3. Sự thật của ngày. Dữ kiện BOOLEAN trước, vì các dữ kiện khác có thể tồn tại tùy theo chúng.
		Map<String, FactValue> truth = new LinkedHashMap<>();
		Set<String> absent = new LinkedHashSet<>();
		for (boolean booleanPass : new boolean[] { true, false }) {
			for (Fact fact : scenario.facts()) {
				if ((fact.type() == FactType.BOOLEAN) != booleanPass) {
					continue;
				}
				if (!GameSetup.matches(fact.existsWhen(), truth)) {
					absent.add(fact.code());
				}
				else if (fact.fixedValue() != null) {
					truth.put(fact.code(), new FactValue.Bool(fact.fixedValue()));
				}
				else if (fact.forcedTrueWhenReal() != null && !scams.contains(fact.forcedTrueWhenReal())) {
					truth.put(fact.code(), new FactValue.Bool(true));
				}
				else {
					truth.put(fact.code(), factory.create(fact));
				}
			}
		}
		for (Fact fact : scenario.facts()) {
			var whenScam = fact.whenScam();
			if (whenScam != null && scams.contains(whenScam.conversation()) && truth.containsKey(fact.code())
					&& truth.containsKey(whenScam.copyFrom())) {
				truth.put(fact.code(), truth.get(whenScam.copyFrom()));
			}
			var whenStory = fact.whenStory();
			if (whenStory != null && stories.containsKey(whenStory.conversation())
					&& whenStory.stories().contains(stories.get(whenStory.conversation()).storyCode())
					&& truth.containsKey(fact.code()) && truth.containsKey(whenStory.copyFrom())) {
				truth.put(fact.code(), truth.get(whenStory.copyFrom()));
			}
		}

		// 4. Bằng chứng mâu thuẫn (Ngày 3): rút vài tình huống có khai bang_chung_mau_thuan. Ngày không có thì không
		// rút gì thêm, để ván sinh từ seed cũ không đổi.
		Set<String> contradicted = new HashSet<>();
		if (options.contradictions() > 0) {
			List<String> eligible = new ArrayList<>(stories.values().stream()
					.filter(c -> included.contains(c.code()) && c.scored() && c.contradiction() != null
							&& c.verificationWays() != null && c.verificationWays().stream()
									.anyMatch(w -> w.code().equals(c.contradiction().way())))
					.map(Conversation::code).toList());
			// Bộ sinh riêng, trộn seed kỹ: dãy chung đến bước này gần như trùng nhau giữa các seed liền kề.
			Collections.shuffle(eligible, new Random(new java.util.SplittableRandom(seed ^ 0x2545F4914F6CDD1DL).nextLong()));
			contradicted.addAll(eligible.subList(0, Math.min(options.contradictions(), eligible.size())));
		}

		// 5. Từng cuộc trò chuyện, theo kịch bản đã chọn.
		Map<String, ConversationSetup> conversations = new LinkedHashMap<>();
		for (Conversation base : scenario.conversations()) {
			Conversation conversation = stories.get(base.code());
			boolean scam = scams.contains(conversation.code());
			RoleProfile profile = scam ? conversation.versions().scam() : conversation.versions().real();
			if (!scam && !GameSetup.matches(profile.requiredFacts(), truth)) {
				return null;
			}
			// Cách cho kết quả sai hướng không nằm trong các cách mở: nó không bao giờ là đường kết luận.
			String misleading = contradicted.contains(conversation.code()) ? conversation.contradiction().way() : null;
			List<String> openWays = misleading == null ? OpenWays.draw(conversation, random)
					: OpenWays.draw(conversation, random, Set.of(misleading));
			Map<String, FactValue> ownValues = new LinkedHashMap<>();
			// Chuỗi chung của kịch bản (giống nhau ở hai bản) dùng được trong mọi văn bản.
			if (conversation.storyValues() != null) {
				conversation.storyValues().forEach((k, v) -> ownValues.put(k, new FactValue.Text(v)));
			}
			for (Fact fact : orEmpty(profile.ownValues())) {
				ownValues.put(fact.code(), factory.create(fact));
			}
			List<String> allActions = orEmpty(profile.actions()).stream().map(Action::code).toList();

			if (!scam) {
				conversations.put(conversation.code(),
						new ConversationSetup(conversation.code(), false, readOnly(ownValues), Set.of(), Map.of(),
								orEmpty(profile.allowedSigns()).stream().map(RoleSign::code).toList(), allActions,
								List.of(), conversation, openWays, misleading));
				continue;
			}

			// Kẻ lừa chỉ biết một phần ngẫu nhiên, và không thể biết dữ kiện không tồn tại.
			List<String> knowable = orEmpty(profile.knowableFacts()).stream().filter(truth::containsKey).toList();
			Set<String> known = draw(knowable, List.of(), pick(profile.knownCount(), random), random);
			Map<String, FactValue> wrongGuesses = new LinkedHashMap<>();
			for (String code : knowable) {
				if (!known.contains(code)) {
					wrongGuesses.put(code, factory.createDifferent(factDefinition(scenario, code), truth.get(code)));
				}
			}

			List<String> pool = orEmpty(profile.signPool()).stream().map(RoleSign::code).toList();
			List<String> always = orEmpty(profile.signPool()).stream().filter(RoleSign::isAlways)
					.map(RoleSign::code).toList();
			Set<String> signs = draw(pool, always, pick(profile.signDrawCount(), random), random);

			List<String> actions = orEmpty(profile.actions()).stream()
					.filter(a -> a.requiresSign() == null || signs.contains(a.requiresSign())).map(Action::code)
					.toList();

			List<String> openPaths = VerificationChecker.openPaths(scenario, conversation, known, truth, openWays);
			if (openPaths.isEmpty()) {
				return null;
			}
			conversations.put(conversation.code(),
					new ConversationSetup(conversation.code(), true, readOnly(ownValues),
							Collections.unmodifiableSet(known), readOnly(wrongGuesses), List.copyOf(signs), actions,
							List.copyOf(openPaths), conversation, openWays, misleading));
		}
		// 6. Cuộc của các hậu quả: người thật, nằm im tới khi hậu quả xảy ra (không có trong lịch, không chấm điểm).
		for (var consequence : orEmpty(scenario.consequences())) {
			Conversation definition = consequence.definition();
			Map<String, FactValue> ownValues = new LinkedHashMap<>();
			if (definition.storyValues() != null) {
				definition.storyValues().forEach((k, v) -> ownValues.put(k, new FactValue.Text(v)));
			}
			conversations.put(definition.code(), new ConversationSetup(definition.code(), false, readOnly(ownValues),
					Set.of(), Map.of(), List.of(), List.of(), List.of(), definition, List.of(), null));
		}
		return new GameSetup(seed, attempt, readOnly(truth), Collections.unmodifiableSet(absent),
				readOnly(conversations));
	}

	/** Rút count phần tử từ source (luôn gồm required), kết quả giữ thứ tự của source. */
	private static Set<String> draw(List<String> source, List<String> required, int count, Random random) {
		Set<String> chosen = new HashSet<>(required);
		List<String> rest = new ArrayList<>(source);
		rest.removeAll(required);
		Collections.shuffle(rest, random);
		for (String code : rest) {
			if (chosen.size() >= count) {
				break;
			}
			chosen.add(code);
		}
		Set<String> ordered = new LinkedHashSet<>(source);
		ordered.retainAll(chosen);
		return ordered;
	}

	private static int pick(IntRange range, Random random) {
		return range.min() + random.nextInt(range.max() - range.min() + 1);
	}

	private static Fact factDefinition(DayScenario scenario, String code) {
		return scenario.facts().stream().filter(f -> f.code().equals(code)).findFirst().orElseThrow();
	}

	private static <T> List<T> orEmpty(List<T> list) {
		return list == null ? List.of() : list;
	}

	private static <K, V> Map<K, V> readOnly(Map<K, V> map) {
		return Collections.unmodifiableMap(map);
	}

	/** Trộn bit (bước cuối của SplitMix64) để các seed liền nhau không cho ra chuỗi ngẫu nhiên na ná nhau. */
	private static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** Sinh giá trị cho dữ kiện. Mọi chuỗi sinh theo mẫu (số tài khoản, mã đơn, OTP) đều khác nhau trong một ván. */
	private static final class ValueFactory {

		private final DayScenario scenario;
		private final Random random;
		private final Set<String> usedPatterns = new HashSet<>();

		ValueFactory(DayScenario scenario, Random random) {
			this.scenario = scenario;
			this.random = random;
		}

		FactValue create(Fact fact) {
			return switch (fact.type()) {
				case BOOLEAN -> new FactValue.Bool(random.nextBoolean());
				case CHOICE -> new FactValue.Text(choose(fact.values()));
				case PATTERN -> new FactValue.Text(fromPattern(fact.pattern()));
				case ACCOUNT -> new FactValue.Account(fromPattern(fact.pattern()), choose(fact.accountHolders()),
						bankName(choose(fact.banks())));
			};
		}

		/** Một giá trị cùng kiểu nhưng chắc chắn khác giá trị thật. */
		FactValue createDifferent(Fact fact, FactValue actual) {
			if (fact.type() == FactType.BOOLEAN) {
				return new FactValue.Bool(!((FactValue.Bool) actual).value());
			}
			if (fact.type() == FactType.CHOICE) {
				List<String> others = fact.values().stream().filter(v -> !new FactValue.Text(v).equals(actual))
						.toList();
				return new FactValue.Text(choose(others));
			}
			// PATTERN và ACCOUNT: chuỗi sinh theo mẫu không bao giờ trùng chuỗi đã dùng.
			return create(fact);
		}

		private String choose(List<String> options) {
			return options.get(random.nextInt(options.size()));
		}

		private String fromPattern(String pattern) {
			while (true) {
				StringBuilder sb = new StringBuilder();
				for (char ch : pattern.toCharArray()) {
					sb.append(ch == '#' ? (char) ('0' + random.nextInt(10)) : ch);
				}
				if (usedPatterns.add(sb.toString())) {
					return sb.toString();
				}
			}
		}

		private String bankName(String code) {
			return scenario.organizations().stream().filter(o -> o.code().equals(code))
					.map(DayScenario.Organization::name).findFirst().orElseThrow(
							() -> new IllegalStateException("Không có ngân hàng " + code + " trong to_chuc"));
		}
	}
}
