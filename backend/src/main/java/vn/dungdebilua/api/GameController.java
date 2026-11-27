package vn.dungdebilua.api;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.dungdebilua.api.Dto.ActionRequest;
import vn.dungdebilua.api.Dto.DecideRequest;
import vn.dungdebilua.api.Dto.MessageRequest;
import vn.dungdebilua.api.Dto.Report;
import vn.dungdebilua.api.Dto.SessionRequest;
import vn.dungdebilua.api.Dto.StartRequest;
import vn.dungdebilua.api.Dto.ToolRequest;
import vn.dungdebilua.api.Dto.TurnResult;

@RestController
@RequestMapping("/api")
public class GameController {

	private final GameService game;

	public GameController(GameService game) {
		this.game = game;
	}

	@GetMapping("/health")
	public Map<String, String> health() {
		return Map.of("status", "ok");
	}

	/** Các chế độ chơi cho trang chủ. */
	@GetMapping("/game/characters")
	public List<Dto.CharacterView> characters() {
		return game.characters();
	}

	@GetMapping("/game/modes")
	public List<Dto.ModeView> modes() {
		return game.modes();
	}

	@PostMapping("/game/start")
	public TurnResult start(@RequestBody(required = false) StartRequest request) {
		return request == null ? game.start(null, null, false, null, null, null)
				: game.start(request.seed(), request.mode(), Boolean.TRUE.equals(request.boss()), request.nickname(),
						request.day(), request.character(), request.playerId());
	}

	/** Dựng lại màn chơi khi tải lại trang: đủ trạng thái hiển thị, không có dữ kiện ẩn. */
	@GetMapping("/game/state")
	public TurnResult currentState(@org.springframework.web.bind.annotation.RequestParam String sessionId) {
		return game.state(sessionId);
	}

	/** Hủy ván đang dở: không ghi điểm, không lên bảng xếp hạng; mọi lượt sau đó trả 404. */
	@PostMapping("/game/abandon")
	public Map<String, Boolean> abandon(@RequestBody SessionRequest request) {
		game.abandon(request.sessionId());
		return Map.of("abandoned", true);
	}

	/** Đồng bộ đồng hồ; giao diện gọi khoảng 3 giây một lần. */
	@PostMapping("/game/state")
	public TurnResult state(@RequestBody SessionRequest request) {
		return game.state(request.sessionId());
	}

	/** Tạm dừng (menu, hướng dẫn, chuyển sang tab khác). */
	@PostMapping("/game/pause")
	public TurnResult pause(@RequestBody SessionRequest request) {
		return game.pause(request.sessionId());
	}

	@PostMapping("/game/resume")
	public TurnResult resume(@RequestBody SessionRequest request) {
		return game.resume(request.sessionId());
	}

	@PostMapping("/game/message")
	public TurnResult message(@RequestBody MessageRequest request) {
		return game.sendMessage(request.sessionId(), request.conversation(), request.text());
	}

	@PostMapping("/game/tool")
	public TurnResult tool(@RequestBody ToolRequest request) {
		return game.useTool(request.sessionId(), request.conversation(), request.tool(), request.lookup());
	}

	/** Nút quyết định: LAM_THEO, HEN_LAI, TU_CHOI, CHAN_BAO_CAO. */
	@PostMapping("/game/decide")
	public TurnResult decide(@RequestBody DecideRequest request) {
		return game.decide(request.sessionId(), request.conversation(), request.decision());
	}

	@PostMapping("/game/action")
	public TurnResult action(@RequestBody ActionRequest request) {
		return game.performAction(request.sessionId(), request.conversation(), request.action(),
				"QUAY".equals(request.channel()));
	}

	/** Cuộc gọi đến: nghe máy hoặc từ chối. */
	@PostMapping("/game/answer")
	public TurnResult answer(@RequestBody Dto.CallRequest request) {
		return game.answerCall(request.sessionId(), request.conversation(), request.accept());
	}

	/** Tua tới cuộc trò chuyện tiếp theo trong ngày. */
	@PostMapping("/game/wait")
	public TurnResult waitForNext(@RequestBody SessionRequest request) {
		return game.waitForNext(request.sessionId());
	}

	/** Đi tới một địa điểm khác trong xóm trọ. */
	@PostMapping("/game/move")
	public TurnResult move(@RequestBody Dto.MoveRequest request) {
		return game.move(request.sessionId(), request.place());
	}

	/** Nói chuyện trực tiếp với một người ngoài đời. */
	@PostMapping("/game/talk")
	public TurnResult talk(@RequestBody Dto.TalkRequest request) {
		return game.talk(request.sessionId(), request.person(), request.text());
	}

	/** Nhận hàng tận tay từ người đang đứng chờ (shipper ở cổng). */
	@PostMapping("/game/receive")
	public TurnResult receive(@RequestBody Dto.ReceiveRequest request) {
		return game.receive(request.sessionId(), request.person());
	}

	/** Đọc một vật thể ngoài đời (bảng thông báo, áp phích). */
	@PostMapping("/game/inspect")
	public TurnResult inspect(@RequestBody Dto.InspectRequest request) {
		return game.inspect(request.sessionId(), request.object());
	}

	/** Hết ngày, đã thua, hoặc đi ngủ sớm sau khi đóng tiền trọ. Ngày chưa hết mà chưa đóng trọ thì 409. */
	@PostMapping("/game/end")
	public Report end(@RequestBody SessionRequest request) {
		return game.end(request.sessionId());
	}

	/** "Sang ngày mới": mở ván của ngày kế tiếp (chỉ Ngày đầy đủ, sau khi đã có biên bản). */
	@PostMapping("/game/next")
	public TurnResult next(@RequestBody SessionRequest request) {
		return game.next(request.sessionId());
	}
}
