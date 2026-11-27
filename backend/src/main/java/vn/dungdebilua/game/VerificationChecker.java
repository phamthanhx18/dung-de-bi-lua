package vn.dungdebilua.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Channel;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.VerificationPath;

/** Ràng buộc "mỗi vụ lừa luôn còn ít nhất một đường kiểm chứng ra sự thật", xét trên một ván cụ thể. */
public final class VerificationChecker {

	/** Mã công cụ tra cứu trong dữ liệu kịch bản. */
	public static final String LOOKUP_TOOL = "TRA_CUU";

	private VerificationChecker() {
	}

	/**
	 * Các đường kiểm chứng còn mở của bản lừa trong một cuộc trò chuyện. Một đường được tính là mở khi:
	 * kênh của nó cho kết quả chắc chắn trong ván này: tra cứu thì cuộc phải có mục tra cứu đó và mục đó không bị
	 * đóng; gọi điện, hỏi bạn cùng phòng thì cách kiểm chứng tương ứng phải đang mở (xem OpenWays); kênh không
	 * dùng công cụ (hồ sơ của Khang, hỏi Mẹ) thì phải chắc chắn;
	 * và nếu đường dựa trên một dữ kiện thì dữ kiện phải tồn tại và kẻ lừa không biết nó.
	 * Ngoài ra, cách kiểm chứng ngoài đời đang mở (đọc bảng thông báo, gặp tận mặt) luôn vạch được kẻ lừa: mã của
	 * cách đó cũng được tính là một đường mở.
	 */
	public static List<String> openPaths(DayScenario scenario, Conversation conversation, Set<String> knownFacts,
			Map<String, FactValue> truth, List<String> openWays) {
		List<String> open = new ArrayList<>();
		if (conversation.versions().scam() == null || conversation.versions().scam().verificationPaths() == null) {
			return open;
		}
		for (VerificationPath path : conversation.versions().scam().verificationPaths()) {
			Channel channel = scenario.channels().stream().filter(c -> c.code().equals(path.channel())).findFirst()
					.orElse(null);
			if (channel == null || !certain(conversation, channel, openWays)) {
				continue;
			}
			if (path.fact() != null && (!truth.containsKey(path.fact()) || knownFacts.contains(path.fact()))) {
				continue;
			}
			open.add(path.code());
		}
		if (conversation.verificationWays() != null) {
			for (DayScenario.VerificationWay way : conversation.verificationWays()) {
				if (openWays.contains(way.code()) && worldWay(way)) {
					open.add(way.code());
				}
			}
		}
		return open;
	}

	/** Cách kiểm chứng làm ở ngoài đời: đọc vật thể hoặc gặp người. */
	public static boolean worldWay(DayScenario.VerificationWay way) {
		return way.action().startsWith(DayScenario.VerificationWay.READ_PREFIX)
				|| way.action().startsWith(DayScenario.VerificationWay.MEET_PREFIX);
	}

	private static boolean certain(Conversation conversation, Channel channel, List<String> openWays) {
		if (channel.tool() == null) {
			return channel.reliable();
		}
		return switch (channel.tool()) {
			case LOOKUP_TOOL -> conversation.tools().lookups().stream()
					.anyMatch(l -> l.channel().equals(channel.code())
							&& OpenWays.lookupOpen(conversation, openWays, l.code()));
			case DayScenario.VerificationWay.CALL -> OpenWays.callOpen(conversation, openWays);
			case DayScenario.VerificationWay.ROOMMATE -> OpenWays.roommateOpen(conversation, openWays);
			default -> channel.reliable();
		};
	}
}
