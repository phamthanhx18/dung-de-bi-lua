<p align="center">
  <img src="art/export/nhan-dien/anh-chia-se.png" alt="Đừng Để Bị Lừa: game nhập vai chống lừa đảo trực tuyến" width="720">
</p>

# Đừng Để Bị Lừa

**Chơi thử:** <https://dungdebilua.com> (trên trình duyệt máy tính hoặc điện thoại, không cần tài khoản)

Game web nhập vai chống lừa đảo trực tuyến. Bạn sống một ngày của một sinh viên trong xóm trọ 3D. Điện thoại liên
tục có người nhắn tới: có người thật, có kẻ lừa, và mỗi ván một khác. Bạn tự gõ câu trả lời như ngoài đời, tự đi
kiểm chứng (gọi lại số đã lưu, tra trên laptop, hỏi bạn cùng phòng, ra tận nơi hỏi), rồi quyết định: làm theo, hẹn
lại, từ chối, hay chặn và báo cáo.

Kiểm chứng nào cũng tốn thời gian trong ngày, mà tiền trọ thì vẫn phải đóng đúng hạn. Hết ngày, biên bản cho bạn biết
mình đã làm gì, cách nhanh nhất lẽ ra là gì, và kẻ lừa đã định giăng bẫy ra sao.

## Điểm chính

- **Người gửi do AI đóng vai.** Cùng một người gửi (lớp trưởng, chủ trọ, shipper, nhà tuyển dụng, bạn học) có thể là
  người thật hoặc kẻ giả danh. Hai bản nói chuyện giống nhau đến mức chỉ kiểm chứng mới phân biệt được.
- **Kiểm chứng có giá.** Đồng hồ trong ván chạy theo thời gian thật. Mỗi cuộc gọi, mỗi lần tra cứu, mỗi chuyến đi
  đều ngốn phút. Có nguồn cho kết quả không kết luận, có ngày còn có nguồn cho kết quả sai lệch.
- **Thế giới ngoài điện thoại.** Phòng trọ, sân, cổng, hiệu sách, điểm giao dịch ngân hàng, trường đại học: đi tới
  nơi, hỏi người thật, đọc bảng thông báo, chuyển tiền tại quầy.
- **Ba nhân vật, ba ngày khó dần.** Minh Khang, Thảo Vy, Ngọc Hân. Mỗi người có hoàn cảnh và khoản phải trả riêng.
- **Không lộ đáp án.** Trình duyệt chỉ giữ mã phiên. Ai là kẻ lừa, sự thật của ngày, điểm số đều nằm ở máy chủ và
  chỉ hiện ở biên bản cuối ngày.
- **Biên bản và bảng xếp hạng.** Điểm và nhãn, việc trong ngày, chuyện đã xảy ra, dấu hiệu đã nhận ra, gợi ý lần sau,
  dòng thời gian (chỗ nên xem lại xếp đầu, bấm để mở lại đoạn tin), xem lại từ phía kẻ lừa, thẻ chia sẻ, bảng xếp hạng
  theo ngày, tuần, tháng.

## Công nghệ

| Phần | Công nghệ |
|---|---|
| Backend | Java 21, Spring Boot 3, Gradle, JPA + Flyway, H2 (chạy thử) hoặc MySQL 8 |
| AI | OpenAI hoặc Gemini; có chế độ AI giả (`fake`) để chạy không cần khóa |
| Frontend | Next.js (App Router), React 19, TypeScript, CSS Modules |
| Cảnh 3D | React Three Fiber, drei, three.js |
| Hình ảnh | Vẽ bằng Adobe Illustrator, xuất ở `art/export/` |

Toàn bộ luật chơi, lời nhắc cho AI, trọng tài và chấm điểm nằm ở backend. Frontend chỉ hiển thị.

## Chạy thử trên máy

Cần **JDK 21** và **Node.js 20 trở lên**.

### 1. Backend (cổng 8080)

```bash
cd backend
./gradlew build            # Windows: gradlew.bat build
LLM_PROVIDER=fake java -jar build/libs/dung-de-bi-lua-backend.jar
```

`LLM_PROVIDER=fake` dùng AI giả: người gửi trả lời bằng câu mẫu, đủ để chơi trọn một ngày mà không cần khóa API.
Cơ sở dữ liệu mặc định là file H2 trong `./data/`, tự tạo khi chạy.

Trên Windows PowerShell:

```powershell
cd backend
.\gradlew.bat build
$env:LLM_PROVIDER = "fake"; java -jar build\libs\dung-de-bi-lua-backend.jar
```

Muốn chơi với AI thật:

```bash
LLM_PROVIDER=openai OPENAI_API_KEY=<khóa của bạn> java -jar build/libs/dung-de-bi-lua-backend.jar
```

Các biến môi trường khác (mô hình, MySQL…) có mẫu ở [`.env.example`](.env.example).

### 2. Frontend (cổng 3000)

```bash
cd frontend
npm install
npm run dev
```

Mở <http://localhost:3000>. Frontend chuyển mọi yêu cầu `/api/*` sang backend ở `http://127.0.0.1:8080`
(đổi bằng biến `BACKEND_URL`, đặt trước khi build).

Bản chạy như thật: `npm run build && npm start`.

> `npm run dev` và `npm run build` tự chạy `npm run sync` trước: sinh bảng màu từ `design/palette.json` và chép hình
> từ `art/export/` sang `frontend/public/art/`.

### 3. Kiểm thử backend

```bash
cd backend
./gradlew test
```

Bộ test JUnit chạy với AI giả, gồm luồng API trọn một ngày, quét kịch bản (cân xứng giữa bản thật và bản lừa, tên
miền hư cấu), luật chấm điểm, và kiểm tra không lộ dữ kiện ẩn ra trình duyệt.

## Cách chơi nhanh

1. Nhập biệt danh, chọn chế độ (**Ngày đầy đủ** khoảng 10 phút mỗi ngày, hoặc **Ngày rút gọn** khoảng 5 phút), chọn
   nhân vật.
2. Bấm **Vào phòng**: đồng hồ bắt đầu chạy, tin đầu tiên tới.
3. Đọc tin, hỏi lại điều chỉ người thật mới biết, bấm **Kiểm chứng** để gọi, tra cứu, hỏi bạn cùng phòng hoặc ra tận
   nơi.
4. Quyết định trước hạn chờ. Nhớ giữ đủ tiền trọ.
5. Hết ngày (hoặc đi ngủ sớm khi đã xong mọi việc), xem biên bản và hạng của mình.

## Cấu trúc thư mục

| Thư mục | Nội dung |
|---|---|
| `backend/` | Máy chủ game. Kịch bản ở `src/main/resources/days/` (`chung.json` dùng chung, `khang.json`, `vy.json`, `han.json`), cấu hình thời gian và điểm ở `application.properties`. |
| `frontend/` | Giao diện Next.js. Màn chơi ở `src/components/Game.tsx`, cảnh 3D ở `src/components/scene/`, gọi API ở `src/lib/api.ts`. |
| `design/palette.json` | Bảng màu, nguồn duy nhất của mọi màu trong giao diện. |
| `art/export/` | Hình đã xuất: nhân vật, người gửi, bìa đứng cho cảnh 3D, icon, con dấu danh hiệu, giấy tờ, nhận diện. |

## Lưu ý

Mọi tổ chức, ngân hàng, cửa hàng, cơ quan và tên miền trong game đều hư cấu (tên miền đều có đuôi `.example`). Game
được làm để luyện thói quen kiểm chứng trước khi chuyển tiền, gửi mã hay bấm link, không nhằm mô phỏng bất kỳ đơn vị
có thật nào.

Nếu bạn đã bị lừa ngoài đời: đó không phải lỗi của bạn. Hãy gọi ngay cho ngân hàng để khóa giao dịch và trình báo
công an nơi gần nhất.
