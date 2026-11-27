package vn.dungdebilua.scenario;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Một cảnh tua giờ: từ giờ from (HH:MM) trở đi, nút Chờ mang tên việc nhân vật làm. Chỉ là lời dẫn chung, giống
 * nhau với mọi bản thật hay lừa, nên trả thẳng ra trình duyệt được.
 *
 * @param icon      tên icon trong art/export/icon/ (icon-<tên>.svg)
 * @param narration lời dẫn khi bấm
 * @param interrupt câu khi tin kế tiếp cắt ngang
 */
public record LapseScene(@JsonProperty("tu") String from, @JsonProperty("nhan_nut") String label,
		@JsonProperty("bieu_tuong") String icon, @JsonProperty("loi_dan") String narration,
		@JsonProperty("cat_ngang") String interrupt) {
}
