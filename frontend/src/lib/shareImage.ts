import { palette } from "@/styles/palette.generated";

import { artUrl } from "./format";

/** Nội dung thẻ chia sẻ: con dấu danh hiệu, biệt danh, điểm xếp hạng, câu trêu. */
export interface ShareContent {
  stamp: string;
  titleLabel: string;
  victim: boolean;
  nickname: string;
  points: number;
  tease: string | null;
  /** Danh hiệu thời hạn đang giữ ("Mắt thần của tuần"); frame: khung avatar 1, 2, 3; portrait: ảnh nhân vật. */
  honor?: string | null;
  frame?: number | null;
  portrait?: string;
}

const WIDTH = 1080;
const HEIGHT = 1350;
const PAD = 72;
const BORDER = 12;
const STAMP_SIZE = 460;

/** Chữ hiện khi chia sẻ bằng văn bản, hoặc chép vào bộ nhớ tạm. */
export function shareText(content: ShareContent): string {
  const lines = [
    `Đừng Để Bị Lừa: ${content.nickname}${content.honor ? ` (${content.honor})` : ""} được danh hiệu "${content.titleLabel}", ${formatPoints(content.points)} điểm.`,
  ];
  if (content.tease) {
    lines.push(content.tease);
  }
  return lines.join("\n");
}

/**
 * Vẽ thẻ chia sẻ ra ảnh PNG. Phông chữ lấy theo phông đang dùng trên trang (đọc từ phần tử mẫu), màu lấy từ
 * bảng màu chuẩn. Con dấu vẽ bằng currentColor nên được tô lại màu mực.
 */
export async function renderShareImage(
  content: ShareContent,
  fonts: { heading: string; body: string },
): Promise<Blob> {
  const canvas = document.createElement("canvas");
  canvas.width = WIDTH;
  canvas.height = HEIGHT;
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    throw new Error("Trình duyệt không vẽ được ảnh.");
  }
  await document.fonts?.ready;

  // Nền và khung viền dày, bóng khối lệch, không mờ.
  ctx.fillStyle = palette.ngaChuan;
  ctx.fillRect(0, 0, WIDTH, HEIGHT);
  const card = { x: PAD, y: PAD, w: WIDTH - PAD * 2 - 16, h: HEIGHT - PAD * 2 - 16 };
  ctx.fillStyle = palette.denChiDam;
  roundRect(ctx, card.x + 16, card.y + 16, card.w, card.h, 48);
  ctx.fill();
  ctx.fillStyle = palette.ngaSang;
  roundRect(ctx, card.x, card.y, card.w, card.h, 48);
  ctx.fill();
  ctx.lineWidth = BORDER;
  ctx.strokeStyle = palette.denChiDam;
  ctx.stroke();

  const center = card.x + card.w / 2;
  ctx.textAlign = "center";
  ctx.textBaseline = "alphabetic";

  ctx.fillStyle = palette.denChiChuan;
  ctx.font = `600 36px ${fonts.body}`;
  ctx.fillText("Đừng Để Bị Lừa · Danh hiệu hôm nay", center, card.y + 104);

  const stamp = await tintedStamp(content.stamp, content.victim ? palette.doChuan : palette.xanhMucChuan);
  if (stamp) {
    ctx.drawImage(stamp, center - STAMP_SIZE / 2, card.y + 140, STAMP_SIZE, STAMP_SIZE);
  }
  else {
    ctx.fillStyle = content.victim ? palette.doChuan : palette.xanhMucChuan;
    ctx.font = `700 96px ${fonts.heading}`;
    ctx.fillText(content.titleLabel, center, card.y + 400);
  }

  let y = card.y + 140 + STAMP_SIZE + 96;
  ctx.fillStyle = palette.denChiDam;
  ctx.font = `700 72px ${fonts.heading}`;
  ctx.fillText(content.nickname, center, y);
  if (content.honor) {
    y += 64;
    ctx.fillStyle = palette.denChiChuan;
    ctx.font = `600 40px ${fonts.body}`;
    ctx.fillText(content.honor, center, y);
    y -= 24;
  }

  y += 120;
  ctx.fillStyle = palette.xanhMucChuan;
  ctx.font = `700 96px ${fonts.heading}`;
  ctx.fillText(`${formatPoints(content.points)} điểm`, center, y);

  if (content.tease) {
    y += 88;
    ctx.fillStyle = palette.denChiChuan;
    ctx.font = `400 40px ${fonts.body}`;
    for (const line of wrap(ctx, content.tease, card.w - 120).slice(0, 4)) {
      ctx.fillText(line, center, y);
      y += 58;
    }
  }

  return new Promise((resolve, reject) =>
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("Không tạo được ảnh."))), "image/png"),
  );
}

function formatPoints(points: number): string {
  return points.toLocaleString("vi-VN");
}

async function tintedStamp(path: string, ink: string): Promise<HTMLCanvasElement | null> {
  try {
    const image = new Image();
    image.decoding = "async";
    image.src = artUrl(path);
    await image.decode();
    const layer = document.createElement("canvas");
    layer.width = STAMP_SIZE;
    layer.height = STAMP_SIZE;
    const ctx = layer.getContext("2d");
    if (!ctx) {
      return null;
    }
    ctx.drawImage(image, 0, 0, STAMP_SIZE, STAMP_SIZE);
    ctx.globalCompositeOperation = "source-in";
    ctx.fillStyle = ink;
    ctx.fillRect(0, 0, STAMP_SIZE, STAMP_SIZE);
    return layer;
  }
  catch {
    return null;
  }
}

function wrap(ctx: CanvasRenderingContext2D, text: string, maxWidth: number): string[] {
  const lines: string[] = [];
  let line = "";
  for (const word of text.split(/\s+/)) {
    const next = line ? `${line} ${word}` : word;
    if (ctx.measureText(next).width > maxWidth && line) {
      lines.push(line);
      line = word;
    }
    else {
      line = next;
    }
  }
  if (line) {
    lines.push(line);
  }
  return lines;
}

function roundRect(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number) {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.arcTo(x + w, y, x + w, y + h, r);
  ctx.arcTo(x + w, y + h, x, y + h, r);
  ctx.arcTo(x, y + h, x, y, r);
  ctx.arcTo(x, y, x + w, y, r);
  ctx.closePath();
}
