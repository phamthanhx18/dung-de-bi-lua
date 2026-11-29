package vn.dungdebilua.api;

import java.util.List;
import java.util.Map;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import vn.dungdebilua.api.Dto.ActionRequest;
import vn.dungdebilua.api.Dto.DecideRequest;
import vn.dungdebilua.api.Dto.MessageRequest;
import vn.dungdebilua.api.Dto.Report;
import vn.dungdebilua.api.Dto.SessionRequest;
import vn.dungdebilua.api.Dto.StartRequest;
import vn.dungdebilua.api.Dto.ToolRequest;
import vn.dungdebilua.api.Dto.TurnResult;
import vn.dungdebilua.roleplay.ReplySink;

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

	/**
	 * Một lượt nhắn tin, trả về dạng Server-Sent Events: "preview" {bubbles} nhiều lần trong lúc AI viết (chữ hiện
	 * dần), "reset" khi bỏ bản xem trước, cuối cùng "result" (TurnResult, như /game/message) hoặc "error" {status,
	 * error, message}. Header X-Accel-Buffering: no để nginx / Cloudflare không gom luồng lại.
	 */
	@PostMapping(value = "/game/message/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public ResponseEntity<SseEmitter> messageStream(@RequestBody MessageRequest request) {
		SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
		STREAMS.submit(() -> {
			ReplySink sink = new ReplySink() {

				@Override
				public void preview(List<String> bubbles) {
					send(emitter, "preview", Map.of("bubbles", bubbles));
				}

				@Override
				public void reset() {
					send(emitter, "reset", Map.of());
				}
			};
			try {
				TurnResult result = game.sendMessageStreaming(request.sessionId(), request.conversation(),
						request.text(), sink);
				send(emitter, "result", result);
			}
			catch (ApiException e) {
				send(emitter, "error", Map.of("status", e.status().value(), "error", e.code(), "message", e.getMessage()));
			}
			catch (RuntimeException e) {
				log.error("Lượt nhắn tin (stream) lỗi", e);
				send(emitter, "error", Map.of("status", 500, "error", "INTERNAL", "message",
						"Máy chủ gặp lỗi, bạn thử lại nhé."));
			}
			emitter.complete();
		});
		return ResponseEntity.ok().header("X-Accel-Buffering", "no").header("Cache-Control", "no-cache, no-transform")
				.body(emitter);
	}

	private static final Logger log = LoggerFactory.getLogger(GameController.class);
	private static final long STREAM_TIMEOUT_MS = 180_000;
	private static final ExecutorService STREAMS = Executors.newVirtualThreadPerTaskExecutor();

	/** Gửi một sự kiện; trình duyệt đã đóng kết nối thì bỏ qua (lượt vẫn chạy xong ở máy chủ). */
	private static void send(SseEmitter emitter, String name, Object data) {
		try {
			emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
		}
		catch (IOException | IllegalStateException e) {
			// Trình duyệt đã rời đi.
		}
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

	/** Kết thúc cảnh gặp mặt: Rời đi, hoặc Từ chối nhận hàng. Người kia nói một câu kết rồi rời cảnh. */
	@PostMapping("/game/leave")
	public TurnResult leave(@RequestBody Dto.LeaveRequest request) {
		return game.leave(request.sessionId(), request.person(), request.refuse());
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
