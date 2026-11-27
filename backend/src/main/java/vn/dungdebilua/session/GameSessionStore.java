package vn.dungdebilua.session;

import java.util.Optional;

/** Nơi lưu ván chơi theo sessionId. Hiện là bộ nhớ trong; sau này có thể thay bằng Redis. */
public interface GameSessionStore {

	/** Lưu ván mới hoặc ghi lại ván vừa thay đổi. Gọi sau mỗi lần thay đổi trạng thái. */
	void save(GameSession session);

	/** Rỗng nếu không có hoặc đã hết hạn sống. */
	Optional<GameSession> find(String id);

	void remove(String id);

	/** Mọi ván còn sống (để tự tạm dừng ván mất kết nối). */
	java.util.Collection<GameSession> all();
}
