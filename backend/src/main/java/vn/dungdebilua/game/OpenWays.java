package vn.dungdebilua.game;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.Lookup;
import vn.dungdebilua.scenario.DayScenario.VerificationWay;

/**
 * Cách kiểm chứng nào còn mở trong một ván. Mỗi tình huống mở 2 đến 3 cách (cộng các cách luôn mở); các cách
 * còn lại hôm đó không cho kết luận: gọi không ai bắt máy, tra không ra, bảng thông báo chưa cập nhật, người cần
 * gặp đi vắng. Việc mở hay đóng rút độc lập với bản thật hay lừa, và kết quả khi đóng giống nhau ở hai bản.
 */
public final class OpenWays {

	/** Hai kênh tra cứu chỉ có cái để tra sau khi người kia gửi số tài khoản hoặc đường link. */
	public static final String CHANNEL_ACCOUNT_HOLDER = "TRA_TEN_CHU_TK";
	public static final String CHANNEL_DOMAIN = "TRA_TEN_MIEN";

	public static final int MIN_OPEN = 2;
	public static final int MAX_OPEN = 3;

	private OpenWays() {
	}

	/**
	 * Rút các cách mở: mọi cách luôn mở, cộng thêm cho đủ 2 đến 3 cách. Luôn có ít nhất một cách không phụ thuộc thứ
	 * người kia gửi (tên chủ tài khoản, tên miền), để tình huống chắc chắn còn đường kiểm chứng.
	 */
	public static List<String> draw(Conversation conversation, Random random) {
		return draw(conversation, random, Set.of());
	}

	/** Như draw, nhưng các cách trong excluded luôn đóng. */
	public static List<String> draw(Conversation conversation, Random random, Set<String> excluded) {
		List<VerificationWay> ways = conversation.verificationWays() == null ? null
				: conversation.verificationWays().stream().filter(w -> !excluded.contains(w.code())).toList();
		if (ways == null || ways.isEmpty()) {
			return List.of();
		}
		Set<String> open = new LinkedHashSet<>();
		List<VerificationWay> closable = new ArrayList<>();
		for (VerificationWay way : ways) {
			if (way.canClose()) {
				closable.add(way);
			}
			else {
				open.add(way.code());
			}
		}
		int target = MIN_OPEN + random.nextInt(MAX_OPEN - MIN_OPEN + 1);
		if (ways.stream().filter(w -> open.contains(w.code())).noneMatch(w -> !conditional(conversation, w))) {
			List<VerificationWay> sure = closable.stream().filter(w -> !conditional(conversation, w)).toList();
			VerificationWay first = sure.get(random.nextInt(sure.size()));
			open.add(first.code());
			closable.remove(first);
		}
		while (open.size() < target && !closable.isEmpty()) {
			open.add(closable.remove(random.nextInt(closable.size())).code());
		}
		return ways.stream().map(VerificationWay::code).filter(open::contains).toList();
	}

	/** Cách này chỉ dùng được sau khi người kia gửi số tài khoản hay link. */
	public static boolean conditional(Conversation conversation, VerificationWay way) {
		if (!way.action().startsWith(VerificationWay.LOOKUP_PREFIX)) {
			return false;
		}
		Lookup lookup = lookup(conversation, way.action().substring(VerificationWay.LOOKUP_PREFIX.length()));
		return lookup != null
				&& (CHANNEL_ACCOUNT_HOLDER.equals(lookup.channel()) || CHANNEL_DOMAIN.equals(lookup.channel()));
	}

	/** Mục tra cứu không gắn với cách kiểm chứng nào thì luôn cho kết quả như bình thường. */
	public static boolean lookupOpen(Conversation conversation, Collection<String> open, String lookupCode) {
		return state(conversation, open, VerificationWay.LOOKUP_PREFIX + lookupCode, true);
	}

	public static boolean callOpen(Conversation conversation, Collection<String> open) {
		return state(conversation, open, VerificationWay.CALL, false);
	}

	public static boolean roommateOpen(Conversation conversation, Collection<String> open) {
		return state(conversation, open, VerificationWay.ROOMMATE, false);
	}

	public static boolean objectOpen(Conversation conversation, Collection<String> open, String objectCode) {
		return state(conversation, open, VerificationWay.READ_PREFIX + objectCode, false);
	}

	/** null: tình huống không có cách gặp người này, có mặt hay không theo ti_le_co_mat như cũ. */
	public static Boolean personOpen(Conversation conversation, Collection<String> open, String personCode) {
		VerificationWay way = way(conversation, VerificationWay.MEET_PREFIX + personCode);
		return way == null ? null : open.contains(way.code());
	}

	private static boolean state(Conversation conversation, Collection<String> open, String action,
			boolean whenAbsent) {
		VerificationWay way = way(conversation, action);
		return way == null ? whenAbsent : open.contains(way.code());
	}

	public static VerificationWay way(Conversation conversation, String action) {
		if (conversation.verificationWays() == null) {
			return null;
		}
		return conversation.verificationWays().stream().filter(w -> w.action().equals(action)).findFirst()
				.orElse(null);
	}

	private static Lookup lookup(Conversation conversation, String code) {
		return conversation.tools().lookups().stream().filter(l -> l.code().equals(code)).findFirst().orElse(null);
	}
}
