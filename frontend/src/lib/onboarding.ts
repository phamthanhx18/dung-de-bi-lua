// Hướng dẫn người chơi mới: thẻ luật chơi tự hiện ở ván đầu, và vài gợi ý một lần trong cuộc làm quen.
// Chỉ nhớ ở trình duyệt; mọi lần đọc ghi đều bọc try/catch vì localStorage có thể bị chặn.

const RULES_SEEN = "ddbl.rulesSeen";
const HINTS_OFF = "ddbl.hintsOff";
const HINTS_DONE = "ddbl.hintsDone";

/** Bốn gợi ý trong ván đầu, theo thứ tự xuất hiện. */
export type HintCode = "buzz" | "input" | "actions" | "clock";

export const HINT_TEXT: Record<HintCode, string> = {
  buzz: "Bấm để mở máy. Bạn cũng có thể để đó.",
  input: "Gõ câu hỏi tự do. Hỏi không tốn thời gian kiểm chứng.",
  actions: "Các việc sau sẽ cần bạn chốt bằng một trong các nút này.",
  clock: "Đồng hồ vẫn chạy. Bấm Tạm dừng nếu cần nghỉ.",
};

function read(key: string): string | null {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
}

function write(key: string, value: string): void {
  try {
    window.localStorage.setItem(key, value);
  } catch {
    // Trình duyệt chặn lưu trữ: lần sau hướng dẫn hiện lại, không sao.
  }
}

export function rulesSeen(): boolean {
  return read(RULES_SEEN) === "1";
}

export function markRulesSeen(): void {
  write(RULES_SEEN, "1");
}

export function hintsOff(): boolean {
  return read(HINTS_OFF) === "1";
}

export function turnHintsOff(): void {
  write(HINTS_OFF, "1");
}

export function doneHints(): HintCode[] {
  const raw = read(HINTS_DONE);
  return raw ? (raw.split(",").filter(Boolean) as HintCode[]) : [];
}

export function markHintDone(code: HintCode): HintCode[] {
  const done = doneHints();
  if (!done.includes(code)) {
    done.push(code);
    write(HINTS_DONE, done.join(","));
  }
  return done;
}
