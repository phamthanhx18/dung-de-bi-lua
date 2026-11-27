// Chạy trước `dev` và `build`:
// 1. Đọc design/palette.json và sinh biến CSS vào src/styles/palette.generated.css.
// 2. Chép art/export/ sang public/art/ để Next.js phục vụ như file tĩnh.
// Cả hai đích đều là file sinh ra, không commit vào git.

import { cpSync, mkdirSync, readFileSync, rmSync, writeFileSync, readdirSync, existsSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const frontendDir = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const repoDir = resolve(frontendDir, "..");

const toCssName = (key) => key.replaceAll("_", "-");

function buildPaletteCss() {
  const palette = JSON.parse(readFileSync(resolve(repoDir, "design/palette.json"), "utf8"));
  const lines = [];

  for (const [group, shades] of Object.entries(palette.nhom)) {
    for (const [shade, color] of Object.entries(shades)) {
      lines.push(`  --${toCssName(group)}-${toCssName(shade)}: ${color};`);
    }
  }
  for (const [role, color] of Object.entries(palette.vai_tro)) {
    lines.push(`  --vai-tro-${toCssName(role)}: ${color};`);
  }
  lines.push(`  --vien-chuan-mau: ${palette.vien_chuan.mau};`);
  lines.push(`  --vien-chuan-do-day: ${palette.vien_chuan.do_day_px}px;`);

  return `/* File sinh tự động từ design/palette.json. Đừng sửa tay; chạy "npm run sync". */\n:root {\n${lines.join("\n")}\n}\n`;
}

const cssPath = resolve(frontendDir, "src/styles/palette.generated.css");
mkdirSync(dirname(cssPath), { recursive: true });
writeFileSync(cssPath, buildPaletteCss());

// Cảnh 3D cần mã màu dạng chuỗi (three.js không đọc được biến CSS), nên sinh thêm một bản TypeScript.
function buildPaletteTs() {
  const palette = JSON.parse(readFileSync(resolve(repoDir, "design/palette.json"), "utf8"));
  const toCamel = (key) => key.replace(/_(\w)/g, (_, letter) => letter.toUpperCase());
  const lines = [];
  for (const [group, shades] of Object.entries(palette.nhom)) {
    for (const [shade, color] of Object.entries(shades)) {
      lines.push(`  ${toCamel(`${group}_${shade}`)}: "${color}",`);
    }
  }
  return `// File sinh tự động từ design/palette.json. Đừng sửa tay; chạy "npm run sync".\nexport const palette = {\n${lines.join("\n")}\n} as const;\n`;
}
writeFileSync(resolve(frontendDir, "src/styles/palette.generated.ts"), buildPaletteTs());

const artTarget =resolve(frontendDir, "public/art");
rmSync(artTarget, { recursive: true, force: true });
cpSync(resolve(repoDir, "art/export"), artTarget, { recursive: true });

// 3. Danh sách hình đang có, để giao diện không tải hình chưa vẽ (thiếu thì hiện chữ cái đầu hoặc bỏ qua).
function listArt(dir, prefix = "") {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) =>
    entry.isDirectory()
      ? listArt(resolve(dir, entry.name), prefix + entry.name + "/")
      : [prefix + entry.name],
  );
}
const artFiles = listArt(resolve(repoDir, "art/export")).sort();
writeFileSync(
  resolve(frontendDir, "src/lib/art-manifest.generated.ts"),
  `// File sinh tự động từ art/export/. Đừng sửa tay; chạy "npm run sync".
export const ART_FILES: ReadonlySet<string> = new Set(${JSON.stringify(artFiles, null, 2)});
`,
);

// 4. Danh sách file âm thanh đang có trong public/audio/, để không gọi file chưa có (tránh loạt lỗi 404).
const audioDir = resolve(frontendDir, "public/audio");
const audioFiles = existsSync(audioDir)
  ? readdirSync(audioDir).filter((name) => name.endsWith(".mp3")).map((name) => name.slice(0, -4)).sort()
  : [];
writeFileSync(
  resolve(frontendDir, "src/lib/sound/audio-manifest.generated.ts"),
  `// File sinh tự động từ public/audio/. Đừng sửa tay; chạy "npm run sync" sau khi thêm file mp3.
export const AUDIO_FILES: ReadonlySet<string> = new Set(${JSON.stringify(audioFiles)});
`,
);

console.log("Đã đồng bộ bảng màu và hình từ design/ và art/export/.");
