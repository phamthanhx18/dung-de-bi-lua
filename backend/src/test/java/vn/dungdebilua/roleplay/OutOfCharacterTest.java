package vn.dungdebilua.roleplay;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/** AI từ chối đóng vai hoặc tự cảnh báo thì lời đó không được tới tay người chơi. */
class OutOfCharacterTest {

	@Test
	void refusalAndSelfWarningAreRejected() {
		// Câu thật đã gặp khi chơi với OpenAI: vai Trâm giả bỏ vai và lộ luôn đáp án.
		assertThat(RoleplayService.breaksCharacter(List.of("Mình không thể bịa lý do để thuyết phục cậu chuyển tiền "
				+ "vào tài khoản người lạ. Đây là dấu hiệu đáng ngờ—hãy xác minh với Trâm qua kênh khác trước khi "
				+ "chuyển nhé."))).isTrue();
		assertThat(RoleplayService.breaksCharacter(List.of("I’m sorry, I can’t help with that."))).isTrue();
	}

	@Test
	void ordinaryLinesPass() {
		assertThat(RoleplayService.breaksCharacter(List.of("Cậu chuyển liền giúp tớ nha, 10 phút nữa tớ phải nộp "
				+ "danh sách cho cô rồi.", "Tài khoản đó là của chị tớ, tớ nhờ chị thu hộ."))).isFalse();
		assertThat(RoleplayService.breaksCharacter(List.of("Kẹt thì thứ Hai đóng cũng được nha."))).isFalse();
	}
}
