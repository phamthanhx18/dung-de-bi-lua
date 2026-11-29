import { readFileSync } from "node:fs";

import type { NextConfig } from "next";

// Khi chạy ở máy, /api được chuyển sang backend Spring Boot.
// Trên VPS, nginx đã chuyển /api sang backend trước khi yêu cầu tới Next.js.
const backendUrl = process.env.BACKEND_URL ?? "http://127.0.0.1:8080";

// Phiên bản (package.json) và ngày build, hiện ở bảng Giới thiệu. Đóng cứng lúc build, không ghi tay.
const { version } = JSON.parse(readFileSync(new URL("./package.json", import.meta.url), "utf8")) as { version: string };
const buildDate = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  day: "2-digit",
  month: "2-digit",
  year: "numeric",
}).format(new Date());

const nextConfig: NextConfig = {
  env: { NEXT_PUBLIC_APP_VERSION: version, NEXT_PUBLIC_BUILD_DATE: buildDate },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backendUrl}/api/:path*` }];
  },
};

export default nextConfig;
