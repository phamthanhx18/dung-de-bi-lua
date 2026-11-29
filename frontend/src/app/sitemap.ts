import type { MetadataRoute } from "next";

/** Trang web chỉ có một địa chỉ: mọi màn (trang chủ, chơi, biên bản, bảng xếp hạng) đều ở "/". */
export default function sitemap(): MetadataRoute.Sitemap {
  return [{ url: "https://dungdebilua.com/", changeFrequency: "weekly", priority: 1 }];
}
