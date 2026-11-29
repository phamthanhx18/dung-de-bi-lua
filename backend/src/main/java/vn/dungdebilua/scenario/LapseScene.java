package vn.dungdebilua.scenario;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Một hoạt động khi tua giờ (nút Chờ): nguồn duy nhất cho cả chữ (nhãn nút, lời dẫn, câu cắt ngang) lẫn cảnh 3D
 * (địa điểm, tư thế, đồ vật, tranh minh họa). Chữ chỉ được tả điều cảnh cho thấy. Giống nhau với mọi bản thật hay
 * lừa, nên trả thẳng ra trình duyệt được.
 *
 * @param from         giờ bắt đầu (HH:MM); null ở việc chờ theo địa điểm (cho_doi)
 * @param code         mã hoạt động
 * @param label        nhãn nút Chờ
 * @param icon         tên icon trong art/export/icon/ (icon-<tên>.svg)
 * @param place        nơi người chơi phải đứng để làm việc này (mã dia_diem)
 * @param pose         tư thế, một trong {@link #POSES}
 * @param props        đồ vật cảnh 3D vẽ thêm, mã trong dao_cu_canh
 * @param withRoommate bạn cùng phòng cùng làm (đứng lại gần; RA_NGOAI thì cùng đi)
 * @param art          tranh minh họa trong art/export/ (bắt buộc khi RA_NGOAI)
 * @param narration    lời dẫn khi bấm
 * @param interrupt    câu khi tin kế tiếp cắt ngang
 */
public record LapseScene(@JsonProperty("tu") String from, @JsonProperty("ma") String code,
		@JsonProperty("nhan_nut") String label, @JsonProperty("bieu_tuong") String icon,
		@JsonProperty("dia_diem") String place, @JsonProperty("tu_the") String pose,
		@JsonProperty("do_vat") List<String> props, @JsonProperty("ban_cung_phong") boolean withRoommate,
		@JsonProperty("tranh") String art, @JsonProperty("loi_dan") String narration,
		@JsonProperty("cat_ngang") String interrupt) {

	/** Đứng ở bàn học; giữa phòng (chiếu, bàn xếp); nằm trên giường; ra khỏi phòng (có tranh); đứng chờ tại chỗ. */
	public static final Set<String> POSES = Set.of("BAN", "GIUA_PHONG", "GIUONG", "RA_NGOAI", "DUNG_CHO");

	public static final String AWAY = "RA_NGOAI";

	public LapseScene {
		props = props == null ? List.of() : List.copyOf(props);
	}

	/** Đồ vật cảnh 3D vẽ được khi tua giờ. */
	public record Prop(@JsonProperty("ma") String code, @JsonProperty("ten") String name) {
	}
}
