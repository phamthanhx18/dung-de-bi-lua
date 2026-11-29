import { playerId } from "./playerId";
import type { DecisionCode, HonorHolders, Leaderboard, LeaderboardScope, ModeView, Report, TurnResult } from "./types";

/** Lỗi backend trả về: code để xử lý trong code, message để hiện cho người chơi. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

const NETWORK_MESSAGE = "Không kết nối được máy chủ. Bạn kiểm tra mạng rồi thử lại nhé.";

// Luôn gọi đường dẫn tương đối /api/... để frontend và backend cùng origin.
async function request<T>(path: string, body?: unknown): Promise<T> {
  return requestAt<T>(`/api/game/${path}`, body);
}

async function requestAt<T>(url: string, body?: unknown): Promise<T> {
  let response: Response;
  try {
    response = await fetch(url, body === undefined
      ? { method: "GET" }
      : { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
  } catch {
    throw new ApiError(0, "NETWORK", NETWORK_MESSAGE);
  }
  const data = await response.json().catch(() => null);
  if (!response.ok) {
    throw new ApiError(response.status, data?.error ?? "UNKNOWN", data?.message ?? NETWORK_MESSAGE);
  }
  return data as T;
}

const post = <T,>(path: string, body: unknown) => request<T>(path, body);

/**
 * Một lượt nhắn tin qua Server-Sent Events: onPreview nhận các bong bóng người kia đang viết (null là bỏ bản xem
 * trước), rồi trả về TurnResult như /message. Trình duyệt hoặc mạng không đọc được luồng thì gọi /message thường.
 */
async function sendStreaming(
  sessionId: string,
  conversation: string,
  text: string,
  onPreview: (bubbles: string[] | null) => void,
): Promise<TurnResult> {
  let response: Response;
  try {
    response = await fetch("/api/game/message/stream", {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
      body: JSON.stringify({ sessionId, conversation, text }),
    });
  } catch {
    throw new ApiError(0, "NETWORK", NETWORK_MESSAGE);
  }
  if (!response.ok || !response.body) {
    const data = await response.json().catch(() => null);
    throw new ApiError(response.status, data?.error ?? "UNKNOWN", data?.message ?? NETWORK_MESSAGE);
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  for (;;) {
    const { value, done } = await reader.read().catch(() => ({ value: undefined, done: true }));
    if (value) {
      buffer += decoder.decode(value, { stream: true });
    }
    let end = buffer.search(/\r?\n\r?\n/);
    while (end >= 0) {
      const block = buffer.slice(0, end);
      buffer = buffer.slice(end).replace(/^\r?\n\r?\n/, "");
      let event = "message";
      const data: string[] = [];
      for (const line of block.split(/\r?\n/)) {
        if (line.startsWith("event:")) event = line.slice(6).trim();
        else if (line.startsWith("data:")) data.push(line.slice(5).replace(/^ /, ""));
      }
      const payload = data.length ? JSON.parse(data.join("\n")) : null;
      if (event === "preview") onPreview(payload?.bubbles ?? []);
      else if (event === "reset") onPreview(null);
      else if (event === "result") return payload as TurnResult;
      else if (event === "error") {
        throw new ApiError(payload?.status ?? 500, payload?.error ?? "UNKNOWN", payload?.message ?? NETWORK_MESSAGE);
      }
      end = buffer.search(/\r?\n\r?\n/);
    }
    if (done) {
      throw new ApiError(0, "NETWORK", NETWORK_MESSAGE);
    }
  }
}

export const api = {
  modes: () => request<ModeView[]>("modes"),
  start: (mode: string, nickname: string, day = 1, character = "khang") =>
    post<TurnResult>("start", { mode, nickname, day, character, playerId: playerId() }),
  leaderboard: (scope: LeaderboardScope, mode: string, day = 1, character = "khang") =>
    requestAt<Leaderboard>(
      `/api/leaderboard?scope=${scope}&mode=${encodeURIComponent(mode)}&day=${day}&character=${encodeURIComponent(character)}&player=${encodeURIComponent(playerId())}`,
    ),
  /** Người đang giữ danh hiệu Mắt thần của tuần và của tháng. */
  holders: () => requestAt<HonorHolders>("/api/leaderboard/holders"),
  /** Dựng lại màn chơi sau khi tải lại trang (không đổi gì ở máy chủ ngoài việc ghi nhận trình duyệt quay lại). */
  currentState: (sessionId: string) => requestAt<TurnResult>(`/api/game/state?sessionId=${encodeURIComponent(sessionId)}`),
  /** Hủy ván đang dở: không tính điểm, không lên bảng xếp hạng. */
  abandon: (sessionId: string) => post<{ abandoned: boolean }>("abandon", { sessionId }),
  /** Đóng tab: báo máy chủ dừng đồng hồ ngay (không chờ phản hồi). */
  pauseBeacon: (sessionId: string) => {
    try {
      const body = new Blob([JSON.stringify({ sessionId })], { type: "application/json" });
      return navigator.sendBeacon("/api/game/pause", body);
    } catch {
      return false;
    }
  },
  /** Đồng bộ đồng hồ; tin mới, lời giục, hết hạn chờ đều tới qua đây. */
  state: (sessionId: string) => post<TurnResult>("state", { sessionId }),
  pause: (sessionId: string) => post<TurnResult>("pause", { sessionId }),
  resume: (sessionId: string) => post<TurnResult>("resume", { sessionId }),
  sendMessage: (sessionId: string, conversation: string, text: string) =>
    post<TurnResult>("message", { sessionId, conversation, text }),
  sendMessageStreaming: sendStreaming,
  useTool: (sessionId: string, conversation: string, tool: string, lookup?: string) =>
    post<TurnResult>("tool", { sessionId, conversation, tool, lookup }),
  performAction: (sessionId: string, conversation: string, action: string, channel: "QUAY" | null = null) =>
    post<TurnResult>("action", { sessionId, conversation, action, channel }),
  /** Cuộc gọi đến: nghe máy (accept) hoặc từ chối. */
  answer: (sessionId: string, conversation: string, accept: boolean) =>
    post<TurnResult>("answer", { sessionId, conversation, accept }),
  /** Nút quyết định: chốt tình huống một lần (Chặn và báo cáo cũng đi qua đây được). */
  decide: (sessionId: string, conversation: string, decision: DecisionCode) =>
    post<TurnResult>("decide", { sessionId, conversation, decision }),
  move: (sessionId: string, place: string) => post<TurnResult>("move", { sessionId, place }),
  talk: (sessionId: string, person: string, text: string) => post<TurnResult>("talk", { sessionId, person, text }),
  /** Nhận hàng tận tay từ người đang đứng chờ (shipper ở cổng). */
  receive: (sessionId: string, person: string) => post<TurnResult>("receive", { sessionId, person }),
  /** Kết thúc cảnh gặp mặt: Rời đi, hoặc Từ chối nhận hàng (refuse). */
  leave: (sessionId: string, person: string, refuse: boolean) =>
    post<TurnResult>("leave", { sessionId, person, refuse }),
  inspect: (sessionId: string, object: string) => post<TurnResult>("inspect", { sessionId, object }),
  waitForNext: (sessionId: string) => post<TurnResult>("wait", { sessionId }),
  end: (sessionId: string) => post<Report>("end", { sessionId }),
  /** "Sang ngày mới": mở ván ngày kế tiếp, cùng biệt danh. */
  next: (sessionId: string) => post<TurnResult>("next", { sessionId }),
};
