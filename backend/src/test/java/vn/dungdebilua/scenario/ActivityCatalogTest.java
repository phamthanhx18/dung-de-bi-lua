package vn.dungdebilua.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Hoạt động khi tua giờ là nguồn duy nhất cho chữ và cảnh: mọi hoạt động phải có địa điểm thật, tư thế mà cảnh 3D
 * dựng được, đồ vật có trong danh mục (và có vẽ ở frontend), tranh minh họa có thật khi nhân vật ra khỏi phòng.
 */
class ActivityCatalogTest {

	private static final Path ART = Path.of("..", "art", "export");
	private static final Path PROPS_SOURCE = Path.of("..", "frontend", "src", "components", "scene", "ActivityProps.tsx");

	@Test
	void everyActivityMatchesWhatTheSceneCanShow() throws Exception {
		List<String> errors = new ArrayList<>();
		List<String> substitutes = new ArrayList<>();
		String frontend = Files.exists(PROPS_SOURCE) ? Files.readString(PROPS_SOURCE) : null;
		for (String character : List.of("khang", "vy", "han")) {
			DayScenario scenario = ScenarioLoader.fromTree(ScenarioLoader.composed(character));
			Set<String> places = scenario.places().stream().map(DayScenario.Place::code).collect(Collectors.toSet());
			String home = scenario.places().get(0).code();
			Set<String> props = scenario.sceneProps().stream().map(LapseScene.Prop::code).collect(Collectors.toSet());
			List<LapseScene> all = Stream.concat(scenario.lapseScenes().stream(), scenario.waitingScenes().stream()).toList();
			for (LapseScene scene : all) {
				String where = character + "/" + scene.code();
				if (!places.contains(scene.place())) {
					errors.add(where + ": địa điểm lạ " + scene.place());
				}
				if (!LapseScene.POSES.contains(scene.pose())) {
					errors.add(where + ": tư thế lạ " + scene.pose());
				}
				if (!home.equals(scene.place()) && !"DUNG_CHO".equals(scene.pose())) {
					errors.add(where + ": ngoài phòng chỉ đứng chờ được (" + scene.pose() + ")");
				}
				if (scene.withRoommate() && !home.equals(scene.place())) {
					errors.add(where + ": bạn cùng phòng chỉ ở trong phòng");
				}
				for (String prop : scene.props()) {
					if (!props.contains(prop)) {
						errors.add(where + ": đồ vật " + prop + " không có trong dao_cu_canh");
					}
				}
				if (LapseScene.AWAY.equals(scene.pose()) && scene.art() == null) {
					errors.add(where + ": ra khỏi phòng phải có tranh minh họa");
				}
				if (scene.art() != null) {
					if (!Files.exists(ART.resolve(scene.art()))) {
						errors.add(where + ": thiếu tranh art/export/" + scene.art());
					}
					substitutes.add(where + " (" + scene.pose() + ") dùng tranh " + scene.art());
				}
				if (scene.narration() == null || scene.narration().isBlank() || scene.label() == null) {
					errors.add(where + ": thiếu nhãn hoặc lời dẫn");
				}
			}
			for (String place : places) {
				if (scenario.waitingScenes().stream().noneMatch(s -> s.place().equals(place))) {
					errors.add(character + ": không có việc đứng chờ ở " + place);
				}
			}
			if (frontend != null) {
				for (String prop : props) {
					if (!frontend.contains(prop + ":")) {
						errors.add("ActivityProps.tsx chưa vẽ đồ vật " + prop);
					}
				}
				for (String pose : LapseScene.POSES) {
					if (!frontend.contains(pose + ":")) {
						errors.add("ActivityProps.tsx chưa có chỗ đứng cho tư thế " + pose);
					}
				}
			}
		}
		System.out.println("Hoạt động dùng tranh minh họa thay cho cảnh 3D:\n- " + String.join("\n- ", substitutes));
		assertThat(errors).as(String.join("\n", errors)).isEmpty();
	}
}
