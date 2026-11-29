package vn.dungdebilua.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.DayScenario.RoleSign;

/** Ảnh giấy tờ gửi kèm phải có chữ, và mỗi ô chữ phải có trong khung hình ở art/export (khung chỉ là viền trống). */
class DocumentTextTest {

	private static final Pattern BOX = Pattern.compile("<rect id=\"(o_[a-z0-9_]+)\"");

	@Test
	void everyAttachedDocumentHasTextThatFitsItsFrame() throws IOException {
		int checked = 0;
		for (String character : List.of("khang", "vy", "han")) {
			for (Conversation conversation : ScenarioLoader.load(character).conversations()) {
				List<Conversation> stories = conversation.stories() == null || conversation.stories().isEmpty()
						? List.of(conversation) : conversation.stories();
				for (Conversation story : stories) {
					if (story.versions() == null) {
						continue;
					}
					for (RoleProfile profile : java.util.Arrays.asList(story.versions().real(), story.versions().scam())) {
						if (profile == null || profile.signPool() == null) {
							continue;
						}
						for (RoleSign sign : profile.signPool()) {
							if (sign.attachment() == null) {
								continue;
							}
							String where = character + " " + story.code() + "/" + story.storyCode() + " " + sign.code();
							assertThat(sign.documentText()).as(where).isNotNull().isNotEmpty();
							assertThat(boxes(sign.attachment())).as(where).containsAll(sign.documentText().keySet());
							assertThat(String.join(" ", sign.documentText().values())).as(where).doesNotContain("[[");
							checked++;
						}
					}
				}
			}
		}
		assertThat(checked).isGreaterThan(0);
	}

	private static Set<String> boxes(String attachment) throws IOException {
		Path file = Path.of("..", "art", "export", attachment);
		Matcher m = BOX.matcher(Files.readString(file));
		Set<String> ids = new HashSet<>();
		while (m.find()) {
			ids.add(m.group(1));
		}
		return ids;
	}
}
