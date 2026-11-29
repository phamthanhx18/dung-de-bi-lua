package vn.dungdebilua.scenario;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Kịch bản một ngày chơi, nạp từ resources/days/*.json.
 * File JSON dùng khóa tiếng Việt (dữ liệu do người viết kịch bản soạn); code dùng tên tiếng Anh,
 * ánh xạ bằng @JsonProperty.
 * Toàn bộ dữ liệu này là sự thật ẩn: không bao giờ trả thẳng về trình duyệt.
 */
public record DayScenario(
		@JsonProperty("ma") String code,
		@JsonProperty("ten") String name,
		@JsonProperty("phien_ban") int version,
		@JsonProperty("ghi_chu") String note,
		@JsonProperty("nhan_vat") Character character,
		@JsonProperty("boi_canh") DayContext context,
		@JsonProperty("to_chuc") List<Organization> organizations,
		@JsonProperty("du_kien") List<Fact> facts,
		@JsonProperty("kenh_kiem_chung") List<Channel> channels,
		@JsonProperty("dau_hieu") List<Sign> signs,
		@JsonProperty("cong_cu") List<Tool> tools,
		@JsonProperty("cuoc_tro_chuyen") List<Conversation> conversations,
		@JsonProperty("dia_diem") List<Place> places,
		@JsonProperty("nguoi_ngoai_doi") List<Person> people,
		@JsonProperty("vat_the") List<WorldObject> objects,
		/** Kế hoạch từng ngày chơi (Phần G). Ngày 1 dùng lịch của chế độ chơi; Ngày 2, 3 tự rút lịch. */
		@JsonProperty("ngay") List<DayPlan> days,
		/** Việc nhân vật làm khi tua giờ (nút Chờ): theo khung giờ bắt đầu, không bắt buộc. */
		@JsonProperty("canh_chuyen") List<LapseScene> lapseScenes,
		/** Việc khi chờ ở một nơi không phải nơi của hoạt động theo giờ (đứng chờ ở cổng, ở sân...). */
		@JsonProperty("cho_doi") List<LapseScene> waitingScenes,
		/** Đồ vật cảnh 3D vẽ được, để kiểm do_vat của hoạt động. */
		@JsonProperty("dao_cu_canh") List<LapseScene.Prop> sceneProps,
		/** Hậu quả có cốt truyện: chỉ xảy ra sau hành động gây ra nó (bị lừa, thiếu khoản bắt buộc, lỡ việc thật). */
		@JsonProperty("hau_qua") List<Consequence> consequences,
		/** Kế hoạch riêng trong ngày (ăn tối với bạn...), không bắt buộc; có thể bị hủy vì hậu quả. */
		@JsonProperty("ke_hoach") List<Plan> plans) {

	/** Cái gì gây ra hậu quả. */
	public enum Trigger {
		/** Kẻ lừa lấy được tiền, hàng hoặc mã. */
		BI_LUA,
		/** Chưa trả khoản bắt buộc mà số dư (cộng tiền còn sắp nhận) không còn đủ. */
		THIEU_KHOAN_BAT_BUOC,
		/** Người thật ở vị trí cuoc_lien_quan bị lỡ (quá hạn mà chưa nhận hàng / chưa nhận lời). */
		BO_LO_NGUOI_THAT
	}

	/**
	 * Một hậu quả. Lời thoại dùng hồ sơ bản thật của cuộc dua_tren (hoặc ho_so khai tại chỗ); ScenarioLoader dựng sẵn
	 * cuộc trò chuyện riêng của nó vào cuoc. Chữ có thể chứa {{KHOAN}}, {{SO_TIEN}}, {{CON_THIEU}}, {{TIEN_MAT}},
	 * {{NGUOI_NHAN}}, {{HAN}}, {{KE_HOACH}}, {{GIO_HEN}}, {{CHI_PHI}}, {{NGUOI_GAY_RA}}.
	 *
	 * @param append gửi vào cuộc dua_tren có sẵn trong ván nếu cuộc đó luôn là người thật (Mẹ, bố...)
	 */
	public record Consequence(
			@JsonProperty("ma") String code,
			@JsonProperty("kich_hoat") Trigger trigger,
			@JsonProperty("cuoc_lien_quan") String related,
			@JsonProperty("ke_hoach") String plan,
			@JsonProperty("tre_phut") int delay,
			@JsonProperty("dua_tren") String basedOn,
			@JsonProperty("gop_vao_cuoc") boolean append,
			@JsonProperty("dong_he_thong") String systemLine,
			@JsonProperty("tin") List<String> messages,
			@JsonProperty("bien_ban") String report,
			@JsonProperty("chua_kip") String notYet,
			@JsonProperty("goi_y") String hint,
			@JsonProperty("cuoc") Conversation conversation) {

		/** Cuộc trò chuyện riêng của hậu quả (kịch bản mặc định đã bung). */
		public Conversation definition() {
			return conversation.stories() == null || conversation.stories().isEmpty() ? conversation
					: conversation.stories().get(0);
		}
	}

	/** Kế hoạch trong ngày: giờ, việc, số tiền cần có. chi_ngay null là mọi ngày. */
	public record Plan(
			@JsonProperty("ma") String code,
			@JsonProperty("gio") String time,
			@JsonProperty("chu") String text,
			@JsonProperty("chi_phi") long cost,
			@JsonProperty("chi_ngay") List<Integer> onlyDays) {

		public boolean on(int day) {
			return onlyDays == null || onlyDays.contains(day);
		}
	}

	/** Hậu quả theo mã; null nếu không có. */
	public Consequence consequence(String code) {
		return consequences == null ? null
				: consequences.stream().filter(c -> c.code().equals(code)).findFirst().orElse(null);
	}

	/** Kế hoạch của ngày số day (tối đa một mỗi mã). */
	public List<Plan> plansOn(int day) {
		return plans == null ? List.of() : plans.stream().filter(p -> p.on(day)).toList();
	}

	/** Kế hoạch của ngày số number; null nếu không có. */
	/** Vị trí lịch của một cuộc (mã cuộc tương ứng của Khang); mã lạ thì trả lại chính nó. */
	public String slotOf(String code) {
		return conversations.stream().filter(c -> c.code().equals(code)).findFirst().map(Conversation::slotCode)
				.orElse(code);
	}

	/** Cuộc đang ở vị trí slot trong kịch bản này; null nếu không có. */
	public String codeAt(String slot) {
		return conversations.stream().filter(c -> c.slotCode().equals(slot)).findFirst().map(Conversation::code)
				.orElse(null);
	}

	public DayPlan day(int number) {
		return days == null ? null : days.stream().filter(d -> d.number() == number).findFirst().orElse(null);
	}

	public int lastDay() {
		return days == null ? 1 : days.stream().mapToInt(DayPlan::number).max().orElse(1);
	}

	/**
	 * Một ngày chơi. schedule null nghĩa là dùng lịch của chế độ chơi (game.time.mode.*), như Ngày 1.
	 *
	 * @param pool            kho tình huống được rút (không gồm cuộc cố định giờ như Mẹ)
	 * @param required        luôn có mặt trong ngày (nằm trong pool)
	 * @param situationCount  số tình huống rút từ pool (gồm cả required)
	 * @param slowScams       kẻ lừa đi chậm: 2 lượt đầu nói chuyện bình thường, mỗi lượt tối đa một dấu hiệu, yêu
	 *                        cầu tiền / link / OTP chỉ từ lượt 3, đổi chiến thuật khi bị nghi
	 * @param messyReal       người thật lộn xộn như ngoài đời: cụt lủn, gắt khi bị hỏi dồn, giục vì lý do thật, nhớ
	 *                        nhầm chi tiết vặt
	 * @param maxDelay        mã cuộc → số phút người ngoài đời liên quan (shipper) có thể tới trễ, rút mỗi ván
	 * @param hybrids         trường hợp lai: người thật và kẻ giả mạo nhắn cách nhau vài phút về cùng một việc
	 * @param boss            trùm cuối, luôn là kẻ lừa
	 * @param contradictions  số tình huống có bằng chứng mâu thuẫn (một nguồn chỉ sai hướng, cần nguồn thứ hai)
	 * @param recallsPastDays kẻ lừa biết tóm tắt cách Khang ứng xử ở các ngày trước
	 * @param usesLeaks       thông tin Khang lỡ để lộ trong ngày được bơm vào kẻ lừa xuất hiện sau đó
	 */
	public record DayPlan(
			@JsonProperty("so") int number,
			@JsonProperty("ten") String name,
			@JsonProperty("thu") String weekday,
			@JsonProperty("do_kho") String difficulty,
			@JsonProperty("mo_ta") String description,
			@JsonProperty("so_du_dau") long startBalance,
			@JsonProperty("lich") DaySchedule schedule,
			@JsonProperty("kho") List<String> pool,
			@JsonProperty("bat_buoc") List<String> required,
			@JsonProperty("so_tinh_huong") int situationCount,
			@JsonProperty("so_lua_toi_da") Integer maxScams,
			@JsonProperty("ke_lua_cham") boolean slowScams,
			@JsonProperty("nguoi_that_lon_xon") boolean messyReal,
			@JsonProperty("tre_toi_da") Map<String, Integer> maxDelay,
			@JsonProperty("lai") List<Hybrid> hybrids,
			@JsonProperty("trum_cuoi") Boss boss,
			@JsonProperty("so_mau_thuan") int contradictions,
			@JsonProperty("tom_tat_ngay_truoc") boolean recallsPastDays,
			@JsonProperty("bom_thong_tin_lo") boolean usesLeaks) {
	}

	/**
	 * Lịch của một ngày tự rút: giờ cố định (Mẹ), các khung giờ chia cho tình huống đã rút (trùng giờ là hai sự kiện
	 * chồng nhau), hạn riêng, và giới hạn giờ tới của từng cuộc.
	 */
	public record DaySchedule(
			@JsonProperty("bat_dau") String start,
			@JsonProperty("het_ngay") String end,
			@JsonProperty("han_tien_tro") String rentDeadline,
			@JsonProperty("co_dinh") Map<String, String> fixed,
			@JsonProperty("khung_gio") List<String> slots,
			@JsonProperty("han_rieng") Map<String, String> deadlines,
			@JsonProperty("gioi_han") Map<String, Window> windows) {
	}

	/** Khoảng giờ được phép tới; thiếu đầu nào thì không giới hạn đầu đó. */
	public record Window(
			@JsonProperty("tu") String from,
			@JsonProperty("den") String to) {
	}

	/** real luôn chạy bản thật; fake (cuộc luon_lua) tới sau real minutesAfter phút. */
	public record Hybrid(
			@JsonProperty("that") String real,
			@JsonProperty("gia") String fake,
			@JsonProperty("cach_phut") int minutesAfter) {
	}

	public record Boss(
			@JsonProperty("ma") String code,
			@JsonProperty("gio") String time) {
	}

	/**
	 * Bằng chứng mâu thuẫn (Ngày 3): khi tình huống bị rút vào nhóm này, cách kiểm chứng way cho kết quả sai hướng
	 * (bản thật trông đáng ngờ, bản lừa trông như thật) và không được tính là bằng chứng kết luận.
	 */
	public record Contradiction(
			@JsonProperty("cach") String way,
			@JsonProperty("that") String real,
			@JsonProperty("lua") String scam) {
	}

	/** Tiền vào tài khoản khi người chơi làm theo bản thật (trả nợ, tiền học, hoàn tiền). */
	public record Income(
			@JsonProperty("so_tien") long amount,
			/** true: tiền kiếm được (cộng thưởng điểm xếp hạng); false: tiền được trả lại, được mượn. */
			@JsonProperty("kiem_duoc") boolean earned,
			@JsonProperty("tin") String message) {
	}

	/** Địa điểm đi tới được. Địa điểm đầu tiên là phòng trọ. Thời gian đi lại nằm ở game.time.travel. */
	public record Place(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("mo_ta") String description,
			/** Có quầy giao dịch: chuyển khoản tại quầy thay vì bằng ứng dụng. */
			@JsonProperty("quay_giao_dich") boolean counter) {
	}

	/**
	 * Người thật ngoài đời, gặp trực tiếp để kiểm chứng một cuộc trò chuyện. Luôn là người thật:
	 * kẻ lừa chỉ tồn tại trong điện thoại.
	 *
	 * @param presenceRate xác suất có mặt (rút một lần mỗi ván); null là luôn có mặt
	 * @param onlyWhenReal chỉ có mặt khi cuộc trò chuyện tương ứng chạy bản thật (shipper có đi giao thật), và chỉ
	 *                     từ lúc tin tới cho tới hết hạn chờ của cuộc đó
	 * @param whenChatReal việc người này đã làm hôm nay nếu cuộc trò chuyện là bản thật
	 * @param whenChatScam việc người này đã làm hôm nay nếu có kẻ mạo danh họ
	 * @param whenUnrelated việc của người này khi cuộc trò chuyện của họ không có trong ngày đang chơi
	 * @param personality  tính cách riêng; null thì lấy từ hồ sơ bản thật của cuộc trò chuyện
	 * @param voice        giọng nói riêng; null thì lấy từ hồ sơ bản thật
	 */
	public record Person(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("vai") String role,
			@JsonProperty("dia_diem") String place,
			@JsonProperty("cuoc_tro_chuyen") String conversation,
			@JsonProperty("hinh") String image,
			@JsonProperty("ti_le_co_mat") Double presenceRate,
			@JsonProperty("chi_co_khi_ban_that") boolean onlyWhenReal,
			@JsonProperty("vang_mat") String absentNote,
			@JsonProperty("loi_chao") String greeting,
			@JsonProperty("khi_ban_that") String whenChatReal,
			@JsonProperty("khi_ban_lua") String whenChatScam,
			@JsonProperty("khi_khong_lien_quan") String whenUnrelated,
			@JsonProperty("tinh_cach") String personality,
			@JsonProperty("giong") String voice,
			@JsonProperty("so_luot_toi_da") int maxTurns,
			/** Câu kết khi người chơi bấm Rời đi; null thì dùng câu chung. */
			@JsonProperty("loi_tam_biet") String farewell) {
	}

	/** Vật thể đọc được ngoài đời (bảng thông báo, áp phích). conversation có thể null. */
	public record WorldObject(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("dia_diem") String place,
			@JsonProperty("noi_dung") String text,
			@JsonProperty("cuoc_tro_chuyen") String conversation,
			/** Hiện thay cho noi_dung khi cách kiểm chứng DOC:vật thể này không mở trong ván (chưa cập nhật gì). */
			@JsonProperty("khong_ket_luan") String inconclusive) {
	}

	public record Character(
			@JsonProperty("ten") String name,
			@JsonProperty("tuoi") int age,
			@JsonProperty("truong") String school,
			@JsonProperty("lop") String className,
			@JsonProperty("que") String hometown,
			@JsonProperty("tro") String lodging,
			@JsonProperty("ban_cung_phong") String roommate,
			/** Tên gọi ngắn trong lời thoại và giao diện ("Khang", "Vy", "Hân"). */
			@JsonProperty("ten_goi") String shortName,
			/** NAM hoặc NU, để chọn cách xưng hô. */
			@JsonProperty("gioi_tinh") String gender,
			/** Tham số điền vào phần chung ([[TEN]], [[BAN_CUNG_PHONG]]...); ScenarioLoader đã dùng xong. */
			@JsonProperty("tham_so") Map<String, Object> params) {

		public String callName() {
			return shortName == null ? name : shortName;
		}
	}

	/** Giờ trong ngày và hạn tiền trọ thay đổi theo chế độ chơi nên nằm ở game.time.mode.*. */
	public record DayContext(
			@JsonProperty("thu") String weekday,
			@JsonProperty("so_du") long balance,
			@JsonProperty("tien_tro") long rent,
			/** Khoản bắt buộc phải trả trong ngày (tiền trọ, tiền nhập hàng...). null thì là tiền trọ mặc định. */
			@JsonProperty("khoan_bat_buoc") Obligation obligation) {

		/** Viết thường, dùng giữa câu ("tiền trọ", "tiền nhập hàng"). */
		public String obligationLower() {
			String name = obligationName();
			return name.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + name.substring(1);
		}

		/** Người nhận khoản bắt buộc ("cô Sáu", "chị Hạnh"). */
		public String obligationRecipient() {
			return obligation == null || obligation.recipient() == null ? "cô Sáu" : obligation.recipient();
		}

		/** Tên khoản bắt buộc hiện ở giao diện ("Tiền trọ", "Tiền nhập hàng"). */
		public String obligationName() {
			return obligation == null || obligation.name() == null ? "Tiền trọ" : obligation.name();
		}
	}

	/**
	 * @param deadline     hạn trong ngày (HH:mm); lịch của chế độ chơi lấy giờ sớm hơn giữa hạn này và hạn của chế độ
	 * @param conversation cuộc trò chuyện nhận khoản này
	 */
	public record Obligation(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("so_tien") long amount,
			@JsonProperty("han") String deadline,
			@JsonProperty("nguoi_nhan") String recipient,
			@JsonProperty("cuoc_tro_chuyen") String conversation) {
	}

	public record Organization(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("loai") String type) {
	}

	public enum FactType {
		@JsonProperty("BOOLEAN")
		BOOLEAN,
		/** Chọn một trong danh sách giá trị. */
		@JsonProperty("LUA_CHON")
		CHOICE,
		/** Sinh theo mẫu, mỗi ký tự # là một chữ số. */
		@JsonProperty("MAU")
		PATTERN,
		@JsonProperty("TAI_KHOAN")
		ACCOUNT
	}

	/** Một dữ kiện được sinh theo seed. Dùng cho cả "sự thật của ngày" lẫn giá trị riêng của một bản vai. */
	public record Fact(
			@JsonProperty("ma") String code,
			@JsonProperty("mo_ta") String description,
			@JsonProperty("kieu") FactType type,
			@JsonProperty("gia_tri") List<String> values,
			@JsonProperty("mau") String pattern,
			@JsonProperty("ngan_hang") List<String> banks,
			@JsonProperty("chu_tk") List<String> accountHolders,
			@JsonProperty("ton_tai_khi") Map<String, Boolean> existsWhen,
			@JsonProperty("bat_buoc_true_khi_ban_that") String forcedTrueWhenReal,
			@JsonProperty("neu_ban_lua") WhenScam whenScam,
			@JsonProperty("neu_kich_ban") WhenStory whenStory,
			/** Chỉ cho BOOLEAN: giá trị cố định mọi ván, không rút ngẫu nhiên. */
			@JsonProperty("co_dinh") Boolean fixedValue,
			@JsonProperty("kenh") List<String> channels) {
	}

	/** Khi cuộc trò chuyện chạy một trong các kịch bản này (bản thật hay lừa đều vậy) thì lấy giá trị từ dữ kiện khác. */
	public record WhenStory(
			@JsonProperty("cuoc_tro_chuyen") String conversation,
			@JsonProperty("kich_ban") List<String> stories,
			@JsonProperty("lay_tu") String copyFrom) {
	}

	/** Khi cuộc trò chuyện này rơi vào bản lừa thì dữ kiện lấy giá trị từ dữ kiện khác. */
	public record WhenScam(
			@JsonProperty("cuoc_tro_chuyen") String conversation,
			@JsonProperty("lay_tu") String copyFrom) {
	}

	/** Kênh kiểm chứng. reliable=false nghĩa là kết quả phụ thuộc may rủi (gọi điện, hỏi bạn cùng phòng). */
	public record Channel(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("cong_cu") String tool,
			@JsonProperty("chac_chan") boolean reliable) {
	}

	public record Sign(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("mo_ta") String description) {
	}

	public record Tool(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("ti_le") double successRate,
			@JsonProperty("mo_ta") String description) {
	}

	/**
	 * Giờ tới và hạn chờ nằm ở game.time (đổi theo chế độ chơi).
	 *
	 * @param missConsequence bản thật bị bỏ mặc tới hết hạn chờ: cuộc đóng lại, bị trừ điểm, câu này là hậu quả.
	 *                        null nghĩa là người này chỉ nhắc lại (khi_qua_han), không bỏ đi
	 */
	public record Conversation(
			@JsonProperty("ma") String code,
			@JsonProperty("nguoi_gui") String sender,
			@JsonProperty("mo_ta_nguoi_gui") String senderDescription,
			@JsonProperty("avatar") String avatar,
			@JsonProperty("luon_that") boolean alwaysReal,
			/** Luôn là kẻ lừa (trùm cuối, kẻ giả mạo trong trường hợp lai). Không có bản thật (ScenarioLoader chép bản lừa sang). */
			@JsonProperty("luon_lua") boolean alwaysScam,
			@JsonProperty("khi_bo_lo") String missConsequence,
			/** Nhịp gõ của người gửi: CHAM, VUA, NHANH. Khai ở cấp cuộc nên bản thật và bản lừa luôn giống nhau. */
			@JsonProperty("nhip_go") String typingPace,
			/** Tên kiểu lừa của bản lừa, cho thống kê cộng đồng ("việc nhẹ lương cao"). */
			@JsonProperty("kieu_lua") String scamKind,
			@JsonProperty("tin_mo_dau") List<String> openingMessages,
			@JsonProperty("tin_mo_dau_bien_the") List<OpeningVariant> openingVariants,
			@JsonProperty("du_kien_lien_quan") List<String> relatedFacts,
			@JsonProperty("cong_cu") ConversationTools tools,
			@JsonProperty("yeu_cau") Request request,
			@JsonProperty("cach_kiem_chung") List<VerificationWay> verificationWays,
			@JsonProperty("ban") Versions versions,
			@JsonProperty("nguon") Source source,
			/** Hoàn cảnh riêng của kịch bản, bơm vào lời nhắc của vai ở cả hai bản (ví dụ nhắn từ số mới). */
			@JsonProperty("ghi_chu_vai") String roleNote,
			/** Chuỗi dùng chung của kịch bản, chèn vào mọi văn bản bằng {MA}; giống nhau ở hai bản. */
			@JsonProperty("gia_tri") Map<String, String> storyValues,
			/** Các kịch bản đã bung đầy đủ (ScenarioLoader); mỗi phần tử là một Conversation hoàn chỉnh. */
			@JsonProperty("kich_ban") List<Conversation> stories,
			@JsonProperty("ma_kich_ban") String storyCode,
			/** null: dùng được cho cả hai bản; THAT hoặc LUA: chỉ dùng cho bản đó. */
			@JsonProperty("chi_ban") String onlyVersion,
			/** Kịch bản chỉ dùng ở các ngày này; null là mọi ngày. */
			@JsonProperty("chi_ngay") List<Integer> onlyDays,
			/** Tin mở đầu ở ngày kẻ lừa đi chậm (giống nhau ở hai bản); null thì dùng tin_mo_dau. */
			@JsonProperty("tin_mo_dau_cham") List<String> slowOpening,
			@JsonProperty("bang_chung_mau_thuan") Contradiction contradiction,
			/** Người gửi gọi điện trước khi nhắn: chuông reo, nghe máy hay không thì nội dung cũng tới. Khai ở cấp cuộc. */
			@JsonProperty("goi_den") boolean incomingCall,
			/**
			 * Loại liên lạc, quyết định trạng thái hiện ở đầu khung chat (không theo thật hay lừa). null thì suy ra: gọi
			 * đến là CALL, nguồn danh bạ là SAVED, số lạ là UNKNOWN. BUSINESS phải khai rõ (cửa hàng, dịch vụ).
			 */
			@JsonProperty("loai_lien_lac") ContactType declaredContactType,
			/**
			 * Vị trí trong lịch: mã cuộc tương ứng của Khang (ME, LOP_TRUONG...). Giờ tới và hạn chờ ở
			 * application.properties khai theo vị trí này. null là chính mã cuộc.
			 */
			@JsonProperty("vi_tri") String slot,
			/**
			 * Sau khi việc của cuộc đã xong, người chơi nhắn thêm tới chừng này lượt thì người gửi khép cuộc. Khai ở cấp
			 * cuộc nên hai bản như nhau; null thì mặc định 6, cuộc làm quen (luon_that) 4.
			 */
			@JsonProperty("luot_toi_da_nguoi_choi") Integer maxPlayerTurns,
			/** Việc bắt buộc trong ngày gắn với cuộc này ("Đóng tiền trọ cho cô Sáu"); như nhau ở bản thật và bản lừa. */
			@JsonProperty("viec_trong_ngay") String task) {

		/** Loại liên lạc đã khai, hoặc suy từ cách người gửi liên lạc (giống nhau ở bản thật và bản lừa). */
		public ContactType contactType() {
			if (declaredContactType != null) {
				return declaredContactType;
			}
			if (incomingCall) {
				return ContactType.CALL;
			}
			return source == Source.DANH_BA ? ContactType.SAVED : ContactType.UNKNOWN;
		}

		public static final int DEFAULT_PLAYER_TURNS = 6;
		public static final int INFORMATIVE_PLAYER_TURNS = 4;

		public int playerTurnLimit() {
			if (maxPlayerTurns != null) {
				return maxPlayerTurns;
			}
			return alwaysReal ? INFORMATIVE_PLAYER_TURNS : DEFAULT_PLAYER_TURNS;
		}

		public String slotCode() {
			return slot == null ? code : slot;
		}


		/** Kịch bản này dùng được ở ngày day không. */
		public boolean onDay(int day) {
			return onlyDays == null || onlyDays.contains(day);
		}

		/** Tình huống có yêu cầu thì mới chấm điểm; cuộc làm quen (Mẹ) thì không. */
		public boolean scored() {
			return request != null;
		}

		/** Kịch bản này dùng được cho bản thật (scam = false) hay bản lừa (scam = true) không. */
		public boolean offers(boolean scam) {
			return onlyVersion == null || onlyVersion.equals(scam ? ONLY_SCAM : ONLY_REAL);
		}

		public static final String ONLY_REAL = "THAT";
		public static final String ONLY_SCAM = "LUA";
	}

	/**
	 * Nhãn người gửi hiện trên máy: DANH_BA là người đã lưu trong danh bạ, SO_LA là số chưa lưu. Nhãn đi theo kịch
	 * bản, giống nhau ở bản thật và bản lừa, nên không phải mẹo đoán.
	 */
	public enum Source {
		DANH_BA, SO_LA
	}

	/** Loại liên lạc: người quen đã lưu, số lạ, cửa hàng / dịch vụ, cuộc gọi đến. */
	public enum ContactType {
		SAVED, UNKNOWN, BUSINESS, CALL
	}

	/** Loại yêu cầu chính của một tình huống. */
	public enum RequestType {
		CHUYEN_TIEN, BAM_LINK, DUA_MA, CHO_MUON, NHAN_VIEC, XAC_NHAN_DON,
		/** Gửi hàng cho khách (người bán hàng online). */
		GIAO_HANG,
		/** Nhận tiền vào tài khoản (trả nợ, tiền học, hoàn tiền); so_tien là số được hứa, như nhau ở hai bản. */
		NHAN_TIEN
	}

	/**
	 * Đúng một yêu cầu chính của tình huống, giống nhau ở bản thật và bản lừa.
	 *
	 * @param amount số tiền, chỉ ghi khi hai bản đòi cùng một số (khác nhau thì để trống, số tiền nằm trong lời thoại)
	 */
	public record Request(
			@JsonProperty("loai") RequestType type,
			@JsonProperty("mo_ta") String description,
			@JsonProperty("so_tien") Long amount) {
	}

	/**
	 * Một cách lấy bằng chứng quyết định. action: GOI_XAC_MINH, HOI_BAN_CUNG_PHONG, TRA_CUU:&lt;mã tra cứu&gt;,
	 * DOC:&lt;mã vật thể&gt;, GAP:&lt;mã người ngoài đời&gt;, HOI:&lt;mã dữ kiện Khang tự biết&gt;. Số phút không ghi ở đây
	 * mà tính từ game.time.* (một nguồn duy nhất cho mọi con số), xem VerificationCosts.
	 */
	public record VerificationWay(
			@JsonProperty("ma") String code,
			@JsonProperty("hanh_dong") String action,
			@JsonProperty("mo_ta") String description,
			/** false: luôn mở (ví dụ ra cổng gặp shipper: shipper thật có mặt là chính việc giao hàng). Mặc định true. */
			@JsonProperty("co_the_dong") Boolean closable) {

		public boolean canClose() {
			return !Boolean.FALSE.equals(closable) && !action.startsWith(ASK_PREFIX);
		}

		public static final String CALL = "GOI_XAC_MINH";
		public static final String ROOMMATE = "HOI_BAN_CUNG_PHONG";
		public static final String LOOKUP_PREFIX = "TRA_CUU:";
		public static final String READ_PREFIX = "DOC:";
		public static final String MEET_PREFIX = "GAP:";
		public static final String ASK_PREFIX = "HOI:";
	}

	/**
	 * Một quyết định đúng. action: mã nút hành động phải dùng (ví dụ chuyển vào số cũ đã lưu); null là quyết định
	 * không qua nút chuyển tiền / bấm link / đưa mã. condition: CON_DU_TIEN_TRO là chỉ đúng khi làm xong số dư vẫn đủ
	 * tiền trọ (hoặc trọ đã đóng).
	 */
	public record CorrectDecision(
			@JsonProperty("nhom") Decision group,
			@JsonProperty("hanh_dong") String action,
			@JsonProperty("dieu_kien") String condition) {

		public static final String RENT_SAFE = "CON_DU_TIEN_TRO";
	}

	public record OpeningVariant(
			@JsonProperty("khi") Map<String, Boolean> when,
			@JsonProperty("tin") List<String> messages) {
	}

	public record ConversationTools(
			@JsonProperty("goi_xac_minh") CallTool call,
			@JsonProperty("tra_cuu") List<Lookup> lookups,
			@JsonProperty("hoi_ban_cung_phong") RoommateTool roommate) {
	}

	public record CallTool(
			@JsonProperty("goi_ai") String target,
			@JsonProperty("that") CallOutcome real,
			@JsonProperty("lua") CallOutcome scam) {
	}

	public record CallOutcome(
			@JsonProperty("bat_may") String answered,
			@JsonProperty("khong_bat_may") String unanswered) {
	}

	public record Lookup(
			@JsonProperty("ma") String code,
			@JsonProperty("nhan") String label,
			@JsonProperty("kenh") String channel,
			@JsonProperty("that") String real,
			@JsonProperty("lua") String scam,
			/** Kết quả khi cách kiểm chứng này không mở trong ván; giống nhau ở hai bản. */
			@JsonProperty("khong_ket_luan") String inconclusive) {
	}

	/** saysReal: câu bạn cùng phòng nói khi người gửi là thật; saysScam: khi là lừa. */
	public record RoommateTool(
			@JsonProperty("noi_that") String saysReal,
			@JsonProperty("noi_lua") String saysScam,
			/** Phúc không biết gì về vụ này (cách hỏi Phúc không mở trong ván); null thì dùng câu chung. */
			@JsonProperty("khong_biet") String unsure) {
	}

	public record Versions(
			@JsonProperty("that") RoleProfile real,
			@JsonProperty("lua") RoleProfile scam) {
	}

	public record IntRange(
			@JsonProperty("toi_thieu") int min,
			@JsonProperty("toi_da") int max) {
	}

	/**
	 * Hồ sơ vai của một bản (thật hoặc lừa).
	 *
	 * @param onDeadline tin gửi khi hết hạn chờ mà người chơi chưa làm gì: bản lừa ép, bản thật nhắc lại
	 */
	public record RoleProfile(
			@JsonProperty("la_ai") String identity,
			@JsonProperty("avatar_bien_ban") String reportAvatar,
			@JsonProperty("tinh_cach") String personality,
			@JsonProperty("giong_van") String voice,
			@JsonProperty("muc_tieu") String goal,
			@JsonProperty("yeu_cau_du_kien") Map<String, Boolean> requiredFacts,
			@JsonProperty("co_the_biet") List<String> knowableFacts,
			@JsonProperty("so_biet") IntRange knownCount,
			@JsonProperty("gia_tri_rieng") List<Fact> ownValues,
			@JsonProperty("cac_buoc") List<Step> steps,
			@JsonProperty("phan_ung_khi_bi_nghi") String reactionWhenSuspected,
			@JsonProperty("dieu_kien_ket_thuc") List<EndCondition> endConditions,
			@JsonProperty("hanh_dong") List<Action> actions,
			@JsonProperty("ro_dau_hieu") List<RoleSign> signPool,
			@JsonProperty("so_dau_hieu_rut") IntRange signDrawCount,
			@JsonProperty("dau_hieu_duoc_phep") List<RoleSign> allowedSigns,
			@JsonProperty("duong_kiem_chung") List<VerificationPath> verificationPaths,
			@JsonProperty("so_luot_toi_da") int maxTurns,
			@JsonProperty("hau_qua_bi_chan") String blockConsequence,
			@JsonProperty("tin_giuc") List<String> nags,
			@JsonProperty("khi_qua_han") List<String> onDeadline,
			@JsonProperty("quyet_dinh_dung") List<CorrectDecision> correctDecisions,
			@JsonProperty("giai_thich") String explanation,
			/** Chỉ bản thật: tiền vào khi người chơi làm theo. */
			@JsonProperty("tien_vao") Income income,
			/**
			 * Chỉ bản lừa: khung chat của người thật bị chiếm giữa chừng. Tới hết lượt này người thật vẫn đang nhắn (vai
			 * đọc hồ sơ bản thật), từ lượt sau kẻ lừa mới cầm máy.
			 */
			@JsonProperty("that_truoc_luot") Integer realUntilTurn) {
	}

	public record Step(
			@JsonProperty("ma") String code,
			@JsonProperty("ten") String name,
			@JsonProperty("mo_ta") String description,
			@JsonProperty("tin_mau") List<String> sampleMessages) {
	}

	public record EndCondition(
			@JsonProperty("ma") String code,
			@JsonProperty("khi") String when,
			@JsonProperty("ket_qua") String outcome) {
	}

	public enum ActionType {
		@JsonProperty("CHUYEN_KHOAN")
		TRANSFER,
		@JsonProperty("BAM_LINK")
		OPEN_LINK,
		@JsonProperty("NHAP_OTP")
		SEND_OTP,
		/** Gửi hàng đi: không trừ số dư, nhưng gửi cho kẻ lừa thì mất món hàng (so_tien_mat là giá món). */
		@JsonProperty("GIAO_HANG")
		SHIP_GOODS
	}

	/**
	 * Hành động do CODE bắt (nút bấm hoặc so khớp OTP), không để AI đoán.
	 * account, link, otp là mã dữ kiện; fixedLink là link chính thức viết thẳng.
	 * presentedAsRent: lệnh chuyển được giới thiệu là tiền trọ, ở cả bản thật lẫn bản lừa (không phải dữ kiện ẩn).
	 */
	public record Action(
			@JsonProperty("ma") String code,
			@JsonProperty("loai") ActionType type,
			@JsonProperty("nhan") String label,
			@JsonProperty("so_tien") Long amount,
			@JsonProperty("tai_khoan") String account,
			@JsonProperty("link") String link,
			@JsonProperty("link_co_dinh") String fixedLink,
			@JsonProperty("otp") String otp,
			@JsonProperty("hop_le") boolean legit,
			@JsonProperty("dong_tro") Boolean paysRent,
			@JsonProperty("danh_nghia_tien_tro") boolean presentedAsRent,
			@JsonProperty("so_da_luu") boolean savedAccount,
			@JsonProperty("that_bai") String failureMessage,
			@JsonProperty("so_tien_mat") long moneyLost,
			@JsonProperty("can_dau_hieu") String requiresSign) {
	}

	/** Một dấu hiệu gắn với một bản vai, kèm cách thể hiện cụ thể. */
	public record RoleSign(
			@JsonProperty("ma") String code,
			@JsonProperty("cach_dien") String portrayal,
			@JsonProperty("luon_co") Boolean always,
			@JsonProperty("dinh_kem") String attachment,
			/** Chữ trên ảnh giấy tờ: mã ô trong khung (o_tieu_de, o_than…) → nội dung, được điền {MA}. */
			@JsonProperty("noi_dung_giay_to") java.util.Map<String, String> documentText) {

		@com.fasterxml.jackson.annotation.JsonIgnore
		public boolean isAlways() {
			return Boolean.TRUE.equals(always);
		}
	}

	/** fact == null nghĩa là đường này không phụ thuộc việc kẻ lừa biết gì. */
	public record VerificationPath(
			@JsonProperty("ma") String code,
			@JsonProperty("kenh") String channel,
			@JsonProperty("du_kien") String fact,
			@JsonProperty("mo_ta") String description) {
	}
}
