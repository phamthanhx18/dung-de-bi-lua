import { ART_FILES } from "./art-manifest.generated";
import type { Expression } from "./types";

const NO_BREAK_SPACE = " ";
const MINUS_SIGN = "−";

/**
 * Số tiền theo quy cách thiết kế: dấu chấm ngăn hàng nghìn, một khoảng trắng không ngắt dòng
 * trước chữ "đ" thường, số âm dùng dấu trừ. Ví dụ "1.247.000 đ", "−500.000 đ".
 */
export function formatMoney(amount: number): string {
  const digits = Math.abs(Math.round(amount))
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, ".");
  return `${amount < 0 ? MINUS_SIGN : ""}${digits}${NO_BREAK_SPACE}đ`;
}

/** Điểm cộng trừ: "+15", "−20". */
export function formatPoints(points: number): string {
  return points < 0 ? `${MINUS_SIGN}${Math.abs(points)}` : `+${points}`;
}

/** Chữ cái đầu của tên riêng, bỏ phần chú thích trong ngoặc: "Cô Sáu (chủ trọ)" thành "S". */
export function initialOf(name: string): string {
  const words = name.replace(/\(.*?\)/g, "").trim().split(/\s+/);
  const last = words[words.length - 1] ?? "?";
  return last.charAt(0).toUpperCase();
}

/** Đường dẫn tới một file trong art/export/ (đã được chép sang public/art/). */
/** Hình này đã có trong art/export/ chưa (danh sách sinh lúc npm run sync). */
export function hasArt(path: string | null | undefined): path is string {
  return !!path && ART_FILES.has(path);
}

export function artUrl(path: string): string {
  return `/art/${path}`;
}

const EXPRESSION_FILES: Record<Expression, string> = {
  NEUTRAL: "binhthuong",
  SUSPICIOUS: "nghingo",
  PANICKED: "hoanghot",
  RELIEVED: "nhenhom",
};

export function playerPortraitUrl(expression: Expression, character = "khang"): string {
  return artUrl(`nhan-vat/128/${character}_${EXPRESSION_FILES[expression]}.png`);
}

/** "07:30" thành số phút từ 00:00. */
export function toMinutes(time: string): number {
  const [hours, minutes] = time.split(":").map(Number);
  return hours * 60 + minutes;
}

/** Số phút từ 00:00 thành "07:30". */
export function formatClock(minutes: number): string {
  const whole = Math.floor(minutes);
  return `${String(Math.floor(whole / 60)).padStart(2, "0")}:${String(whole % 60).padStart(2, "0")}`;
}
