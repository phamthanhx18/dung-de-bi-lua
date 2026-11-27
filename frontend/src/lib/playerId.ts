// Mã người chơi ngẫu nhiên (UUID) để bảng xếp hạng gộp các ván của cùng một người. Không hiển thị ở đâu, không gắn
// với danh tính ngoài đời. Trình duyệt chặn lưu trữ thì dùng một mã tạm cho tới khi tải lại trang.

const KEY = "ddbl.player";
let fallback: string | null = null;

function randomId(): string {
  try {
    if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
      return crypto.randomUUID();
    }
  } catch {
    // Bỏ qua, dùng cách dưới.
  }
  const hex = Array.from({ length: 32 }, () => Math.floor(Math.random() * 16).toString(16));
  hex[12] = "4";
  hex[16] = ((parseInt(hex[16], 16) & 0x3) | 0x8).toString(16);
  const s = hex.join("");
  return `${s.slice(0, 8)}-${s.slice(8, 12)}-${s.slice(12, 16)}-${s.slice(16, 20)}-${s.slice(20)}`;
}

export function playerId(): string {
  try {
    const saved = window.localStorage.getItem(KEY);
    if (saved) {
      return saved;
    }
    const created = randomId();
    window.localStorage.setItem(KEY, created);
    return created;
  } catch {
    fallback ??= randomId();
    return fallback;
  }
}
