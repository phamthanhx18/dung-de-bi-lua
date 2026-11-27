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

export const metadata: Metadata = {
  title: "Đừng Để Bị Lừa",
  description: "Sống một ngày của sinh viên Minh Khang và tự mình nhận ra tin nhắn nào là lừa đảo.",
  icons: { icon: "/art/nhan-dien/favicon-32.png", apple: "/art/nhan-dien/favicon-512.png" },
  openGraph: { images: ["/art/nhan-dien/anh-chia-se.png"] },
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
