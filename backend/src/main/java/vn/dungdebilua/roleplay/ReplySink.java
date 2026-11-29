package vn.dungdebilua.roleplay;

import java.util.List;

/**
 * Nơi nhận lời đáp đang được AI viết dở, để trình duyệt hiện chữ dần. Chỉ là bản xem trước: kết quả của lượt (đã qua
 * mọi bộ lọc) vẫn đến sau và thay hẳn bản này.
 */
public interface ReplySink {

	ReplySink NONE = new ReplySink() {

		@Override
		public void preview(List<String> bubbles) {
		}

		@Override
		public void reset() {
		}
	};

	/** Các bong bóng tính tới lúc này (bong bóng cuối có thể còn đang viết). */
	void preview(List<String> bubbles);

	/** Bỏ bản xem trước đã gửi (AI viết lại, hoặc lời đáp bị loại). */
	void reset();
}
