import type { NextConfig } from "next";

// Khi chạy ở máy, /api được chuyển sang backend Spring Boot.
// Trên VPS, nginx đã chuyển /api sang backend trước khi yêu cầu tới Next.js.
const backendUrl = process.env.BACKEND_URL ?? "http://127.0.0.1:8080";

const nextConfig: NextConfig = {
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backendUrl}/api/:path*` }];
  },
};

export default nextConfig;
