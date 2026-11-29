import type { Metadata, Viewport } from "next";
import { Baloo_2, Be_Vietnam_Pro } from "next/font/google";
import type { ReactNode } from "react";

import "./globals.css";

const bodyFont = Be_Vietnam_Pro({
  subsets: ["latin", "vietnamese"],
  weight: ["400", "600"],
  variable: "--font-be-vietnam-pro",
});

const headingFont = Baloo_2({
  subsets: ["latin", "vietnamese"],
  weight: ["700"],
  variable: "--font-baloo-2",
});

const SITE_NAME = "Đừng Để Bị Lừa";
const TITLE = "Đừng Để Bị Lừa: game nhập vai chống lừa đảo trực tuyến";
const DESCRIPTION =
  "Sống một ngày của sinh viên trong xóm trọ 3D. Tin nhắn tới liên tục, có người thật, có kẻ lừa do AI đóng vai. " +
  "Tự hỏi lại, tự kiểm chứng rồi quyết định. Chơi miễn phí trên trình duyệt, không cần tài khoản.";
const SHARE_IMAGE = {
  url: "/art/nhan-dien/anh-chia-se.png",
  width: 1200,
  height: 630,
  alt: "Đừng Để Bị Lừa: game nhập vai chống lừa đảo trực tuyến",
};

export const metadata: Metadata = {
  // Để ảnh xem trước khi chia sẻ link có địa chỉ đầy đủ (không có thì Next ghép thành localhost).
  metadataBase: new URL("https://dungdebilua.com"),
  title: TITLE,
  description: DESCRIPTION,
  applicationName: SITE_NAME,
  keywords: ["chống lừa đảo", "lừa đảo trực tuyến", "game giáo dục", "an toàn mạng", "sinh viên", "nhận diện lừa đảo"],
  alternates: { canonical: "/" },
  icons: { icon: "/art/nhan-dien/favicon-32.png", apple: "/art/nhan-dien/favicon-512.png" },
  openGraph: {
    type: "website",
    url: "/",
    siteName: SITE_NAME,
    locale: "vi_VN",
    title: TITLE,
    description: DESCRIPTION,
    images: [SHARE_IMAGE],
  },
  twitter: { card: "summary_large_image", title: TITLE, description: DESCRIPTION, images: [SHARE_IMAGE.url] },
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="vi" className={`${bodyFont.variable} ${headingFont.variable}`}>
      <body>{children}</body>
    </html>
  );
}
