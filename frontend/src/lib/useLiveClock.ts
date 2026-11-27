import { useEffect, useState } from "react";

import { toMinutes } from "./format";
import type { GameView } from "./types";

/** Kiểm tra đồng hồ mấy lần mỗi giây; 1 giây thật là 1,5 phút trong game. Chỉ vẽ lại khi số phút đổi. */
const TICK_MILLISECONDS = 200;

function minuteAt(game: GameView, syncedAt: number, running: boolean, now: number): number {
  const elapsed = running ? Math.max(0, now - syncedAt) / 1000 : 0;
  return Math.floor(Math.min(toMinutes(game.endTime), game.clock + elapsed * game.gameMinutesPerSecond));
}

/**
 * Giờ trong game đang hiển thị, tính bằng phút từ 00:00.
 * Backend là nguồn giờ duy nhất: giữa hai lần đồng bộ, giao diện chỉ cộng thêm phần giờ thật đã trôi,
 * và đứng yên khi máy chủ báo đồng hồ đang dừng hoặc khi đang chờ máy chủ trả lời một lượt (frozen).
 *
 * @param syncedAt performance.now() lúc nhận được `game`
 */
export function useLiveClock(game: GameView | null, syncedAt: number, frozen: boolean): number | null {
  const running = game !== null && game.clockRunning && !frozen;
  const [ticked, setTicked] = useState<number | null>(null);

  // Có dữ liệu mới từ máy chủ thì lấy giờ của máy chủ làm gốc. Lúc đang chờ một lượt (frozen) thì giữ nguyên
  // số đang hiện, để đồng hồ không nhảy lùi về giờ của lần đồng bộ trước.
  useEffect(() => {
    setTicked(null);
  }, [game, syncedAt]);

  useEffect(() => {
    if (!game || !running) {
      return;
    }
    const timer = setInterval(() => {
      const minute = minuteAt(game, syncedAt, true, performance.now());
      setTicked((current) => (current === minute ? current : minute));
    }, TICK_MILLISECONDS);
    return () => clearInterval(timer);
  }, [game, syncedAt, running]);

  if (!game) {
    return null;
  }
  return ticked ?? minuteAt(game, syncedAt, false, 0);
}
